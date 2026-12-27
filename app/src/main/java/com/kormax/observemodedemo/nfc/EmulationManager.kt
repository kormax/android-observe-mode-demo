package com.kormax.observemodedemo.nfc

import android.app.Activity
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.NfcAdapter.FLAG_LISTEN_KEEP
import android.nfc.NfcAdapter.FLAG_READER_DISABLE
import android.nfc.NfcAdapter.FLAG_READER_NFC_BARCODE
import android.nfc.cardemulation.CardEmulation
import android.nfc.cardemulation.CardEmulation.CATEGORY_PAYMENT
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.kormax.observemodedemo.ObserveModeHostApduService
import com.kormax.observemodedemo.PollingLoopEvent
import com.kormax.observemodedemo.R
import com.kormax.observemodedemo.nfc.CardEmulationEvent.Type
import com.kormax.observemodedemo.scan.ScanCollector
import com.kormax.observemodedemo.settings.ExitTimeout
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "EmulationManager"

/** Configures card emulation while the app is in the foreground and in the background. */
class EmulationManager private constructor(private val context: Context) {
    private val scanCollector = ScanCollector.getInstance(context)
    private val settings = scanCollector.settings
    private val component = ComponentName(context, ObserveModeHostApduService::class.java)
    private val preferences = context.getSharedPreferences("emulation", Context.MODE_PRIVATE)
    private val wakeLock =
        context
            .getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$TAG:background")
            .apply { setReferenceCounted(false) }
    private val scope = MainScope()
    private val configurationMutex = Mutex()

    /** Null while the app is in the background. */
    private var activity: Activity? = null
    private var isObserveModeDesired = true
    private var appliedDiscoveryTechnologies: DiscoveryTechnologies? = null
    private var unregisterEventCallback: (() -> Unit)? = null

    private var pauseJob: Job? = null
    private var lastDelivery = TimeSource.Monotonic.markNow()
    private val isFieldOn = MutableStateFlow(false)
    private val isProfileMatched = MutableStateFlow(false)
    private var profileMatcher: PollingProfileMatcher? = null

    /** Emits when the field has been off for [READER_LOSS_DELAY]. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val readerLosses = isFieldOn.transformLatest { isOn ->
        if (!isOn) {
            delay(READER_LOSS_DELAY)
            emit(Unit)
        }
    }

    var errors by mutableStateOf(listOf<String>())
        private set

    var isObserveModeEnabled by mutableStateOf(false)
        private set

    var isObserveModeSwitching by mutableStateOf(false)
        private set

    private data class DiscoveryTechnologies(val poll: Int, val listen: Int)

    /** Has to be called when the activity is created. */
    fun onCreate() {
        isObserveModeDesired = settings.observeModeOnStart
        // Android keeps the discovery technology separately for each activity.
        appliedDiscoveryTechnologies = null
    }

    suspend fun onResume(activity: Activity) {
        this.activity = activity
        pauseJob?.cancelAndJoin()
        setPaused(false)
        configure(reason = "activity resume", reportErrors = true)
    }

    suspend fun onPause() {
        activity = null
        withContext(NonCancellable + Dispatchers.IO) {
            configurationMutex.withLock { unregisterEventCallback() }
        }
    }

    /** Has to be called when Android starts the NFC service of the app. */
    fun onServiceCreated() {
        if (activity != null || !isDefaultWallet()) return
        if (preferences.getBoolean(IS_PAUSED, false)) {
            // The process was stopped before Observe Mode could be turned on.
            startPauseJob { resumeObserveMode(it) }
        }
    }

    suspend fun onAdapterStateChange() {
        // Android clears the discovery technology when NFC is turned off.
        configurationMutex.withLock { appliedDiscoveryTechnologies = null }
        configure(reason = "adapter state change", reportErrors = true)
    }

    suspend fun onSettingsChange() {
        configure(reason = "settings change", reportErrors = true)
    }

    /** Returns whether Observe Mode was set to the opposite state. */
    suspend fun toggleObserveMode(): Boolean {
        val isDesired = !isObserveModeEnabled
        isObserveModeDesired = isDesired
        return configure(reason = "user toggle", reportErrors = false) &&
            isObserveModeEnabled == isDesired
    }

    fun onFramesReceived(delivery: List<PollingLoopEvent>) {
        val last = delivery.lastOrNull() ?: return
        errors = emptyList()
        isFieldOn.value = last.type != PollingLoopEvent.OFF
        lastDelivery = TimeSource.Monotonic.markNow()
        if (scanCollector.isAppVisible || !settings.saveInBackground) return
        wakeLock.acquire(WAKE_LOCK_TIMEOUT_MILLIS)
        if (pauseJob?.isActive != true) {
            val hasExitCondition =
                settings.exitProfiles.isNotEmpty() || settings.exitTimeout != ExitTimeout.NEVER
            if (!hasExitCondition || !isDefaultWallet()) return
            profileMatcher = PollingProfileMatcher(settings.exitProfiles)
            isProfileMatched.value = false
            startPauseJob(::pauseOnExit)
        }
        if (profileMatcher?.add(delivery) == true) isProfileMatched.value = true
    }

    private suspend fun pauseOnExit(nfcAdapter: NfcAdapter) {
        val isExitNeeded =
            withTimeoutOrNull(settings.exitTimeout.duration) {
                merge(isProfileMatched.filter { it }, readerLosses.map { false }).first()
            }
        profileMatcher = null
        // Timeout may pass right after the reader is gone.
        val isReaderNear = lastDelivery.elapsedNow() < 1.seconds
        if (isExitNeeded == false || !isReaderNear) return
        if (!setObserveModeEnabled(nfcAdapter, false)) return
        setPaused(true)
        scanCollector.finishScan()
        openExitApp()
        resumeObserveMode(nfcAdapter)
    }

    private fun openExitApp() {
        val packageName = settings.exitApp.packageName ?: return
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Unable to open $packageName", e)
        }
    }

    private fun startPauseJob(block: suspend (NfcAdapter) -> Unit) {
        val nfcAdapter = NfcAdapter.getDefaultAdapter(context) ?: return
        pauseJob = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    configurationMutex.withLock {
                        registerEventCallback(CardEmulation.getInstance(nfcAdapter))
                    }
                }
                block(nfcAdapter)
            } finally {
                withContext(NonCancellable + Dispatchers.IO) {
                    configurationMutex.withLock { unregisterEventCallback() }
                }
            }
        }
    }

    /** Turns Observe Mode on once the reader is gone. */
    private suspend fun resumeObserveMode(nfcAdapter: NfcAdapter) {
        scanCollector.isPaused = true
        try {
            readerLosses.first()
        } finally {
            scanCollector.isPaused = false
        }
        for (attempt in 1..MAX_RESUME_ATTEMPTS) {
            if (!isDefaultWallet() || setObserveModeEnabled(nfcAdapter, true)) break
            delay(1.seconds)
        }
        setPaused(false)
    }

    private fun setPaused(isPaused: Boolean) = preferences.edit { putBoolean(IS_PAUSED, isPaused) }

    private suspend fun setObserveModeEnabled(nfcAdapter: NfcAdapter, isEnabled: Boolean) =
        withContext(Dispatchers.IO) {
            try {
                nfcAdapter.setObserveModeEnabled(isEnabled).also {
                    Log.i(TAG, "Observe Mode set to $isEnabled in background: $it")
                }
            } catch (e: Exception) {
                // NfcAdapter methods throw while the NFC service is restarting.
                Log.e(TAG, "Unable to set Observe Mode to $isEnabled", e)
                false
            }
        }

    private fun isDefaultWallet() =
        context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_WALLET)

    /** Applies the NFC configuration and returns whether every step succeeded. */
    private suspend fun configure(reason: String, reportErrors: Boolean): Boolean =
        configurationMutex.withLock {
            val activity = activity ?: return@withLock false

            val currentErrors = mutableListOf<String>()
            isObserveModeSwitching = isObserveModeDesired != isObserveModeEnabled
            val success =
                try {
                    withContext(Dispatchers.IO) {
                        configureLocked(activity, reason, currentErrors)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // NfcAdapter methods throw while the NFC service is restarting.
                    Log.e(TAG, "NFC is unavailable after $reason", e)
                    isObserveModeEnabled = false
                    currentErrors += context.getString(R.string.error_nfc_unavailable)
                    false
                } finally {
                    isObserveModeSwitching = false
                }
            if (reportErrors) {
                errors = currentErrors
            }
            success
        }

    private suspend fun configureLocked(
        activity: Activity,
        reason: String,
        errors: MutableList<String>,
    ): Boolean {
        val nfcAdapter: NfcAdapter? =
            try {
                NfcAdapter.getDefaultAdapter(activity)
            } catch (_: Exception) {
                null
            }

        if (nfcAdapter == null) {
            errors += context.getString(R.string.error_nfc_adapter)
            return false
        } else if (!nfcAdapter.isEnabled) {
            isObserveModeEnabled = false
            errors += context.getString(R.string.error_nfc_disabled)
            return false
        } else if (!nfcAdapter.isObserveModeSupported) {
            isObserveModeEnabled = false
            errors += context.getString(R.string.error_observe_mode_unsupported)
            return false
        }

        val cardEmulation =
            try {
                CardEmulation.getInstance(nfcAdapter)
            } catch (_: Exception) {
                Log.e(TAG, "CardEmulation is unavailable")
                null
            }

        if (cardEmulation == null) {
            errors += context.getString(R.string.error_card_emulation)
            return false
        }

        registerEventCallback(cardEmulation)

        try {
            val desiredObserveModeEnabled = isObserveModeDesired

            // Must precede setPreferredService, which applies this default.
            if (
                !cardEmulation.setShouldDefaultToObserveModeForService(
                    component,
                    desiredObserveModeEnabled,
                )
            ) {
                errors += context.getString(R.string.error_observe_mode_preference)
            }

            if (!cardEmulation.setPreferredService(activity, component)) {
                errors += context.getString(R.string.error_preferred_service)
            }

            // setObserveModeEnabled fails during a transaction.
            val retryStart = TimeSource.Monotonic.markNow()
            var observeModeSet = nfcAdapter.setObserveModeEnabled(desiredObserveModeEnabled)
            while (!observeModeSet && retryStart.elapsedNow() < observeModeRetryDuration) {
                delay(100)
                if (this.activity == null) {
                    return false
                }
                observeModeSet = nfcAdapter.setObserveModeEnabled(desiredObserveModeEnabled)
            }

            isObserveModeEnabled =
                if (observeModeSet) desiredObserveModeEnabled else nfcAdapter.isObserveModeEnabled
            if (!observeModeSet) {
                Log.w(TAG, "Observe Mode not set to $desiredObserveModeEnabled after $reason")
                errors +=
                    if (desiredObserveModeEnabled) {
                        context.getString(R.string.error_observe_mode_enable)
                    } else {
                        context.getString(R.string.error_observe_mode_disable)
                    }
            }

            if (
                cardEmulation.getAidsForService(component, CATEGORY_PAYMENT) != aids &&
                    !cardEmulation.registerAidsForService(component, CATEGORY_PAYMENT, aids)
            ) {
                errors += context.getString(R.string.error_aid)
            }

            val discoveryTechnologies =
                if (settings.discoveryTechnologiesApply.appliesWhen(desiredObserveModeEnabled)) {
                    DiscoveryTechnologies(
                        poll =
                            if (settings.barcodePolling) {
                                FLAG_READER_NFC_BARCODE
                            } else {
                                FLAG_READER_DISABLE
                            },
                        listen = settings.listenTechnologies,
                    )
                } else {
                    DiscoveryTechnologies(poll = FLAG_READER_DISABLE, listen = FLAG_LISTEN_KEEP)
                }
            if (appliedDiscoveryTechnologies != discoveryTechnologies) {
                try {
                    nfcAdapter.setDiscoveryTechnology(
                        activity,
                        discoveryTechnologies.poll,
                        discoveryTechnologies.listen,
                    )
                    appliedDiscoveryTechnologies = discoveryTechnologies
                } catch (_: Exception) {
                    errors += context.getString(R.string.error_discovery_technology)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errors += "${e}"
        }

        return errors.isEmpty()
    }

    private fun addEvent(type: CardEmulationEvent.Type) {
        Log.d(TAG, "Card emulation event: $type")
        scanCollector.add(CardEmulationEvent(type))
    }

    private fun registerEventCallback(cardEmulation: CardEmulation) {
        if (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA || unregisterEventCallback != null
        ) {
            return
        }

        val callback =
            object : CardEmulation.NfcEventCallback {
                override fun onRemoteFieldChanged(isDetected: Boolean) =
                    onRemoteFieldChange(isDetected)

                override fun onNfcStateChanged(state: Int) = addEvent(Type.NfcStateChanged(state))

                override fun onAidConflictOccurred(aid: String) =
                    addEvent(Type.AidConflictOccurred(aid))

                override fun onAidNotRouted(aid: String) = addEvent(Type.AidNotRouted(aid))

                override fun onOffHostAidSelected(aid: String, offHostSecureElement: String) =
                    addEvent(Type.OffHostAidSelected(aid, offHostSecureElement))

                override fun onInternalErrorReported(errorType: Int) =
                    addEvent(Type.InternalErrorReported(errorType))

                override fun onObserveModeStateChanged(isEnabled: Boolean) {
                    addEvent(Type.ObserveModeStateChanged(isEnabled))
                    isObserveModeEnabled = isEnabled
                    if (!isEnabled) {
                        scope.launch {
                            configure(
                                reason = "observe mode state changed",
                                reportErrors = false,
                            )
                        }
                    }
                }
            }

        try {
            cardEmulation.registerNfcEventCallback(context.mainExecutor, callback)
            unregisterEventCallback = { cardEmulation.unregisterNfcEventCallback(callback) }
        } catch (e: Exception) {
            Log.e(TAG, "Unable to register NFC event callback", e)
        }
    }

    private fun unregisterEventCallback() {
        try {
            unregisterEventCallback?.invoke()
        } catch (e: Exception) {
            Log.e(TAG, "Unable to unregister NFC event callback", e)
        } finally {
            unregisterEventCallback = null
        }
    }

    private fun onRemoteFieldChange(isDetected: Boolean) {
        if (activity == null) wakeLock.acquire(WAKE_LOCK_TIMEOUT_MILLIS)
        isFieldOn.value = isDetected
        addEvent(Type.RemoteFieldChanged(isDetected))
    }

    companion object {
        private const val IS_PAUSED = "is_paused"
        private const val MAX_RESUME_ATTEMPTS = 10

        /** Has to be longer than [READER_LOSS_DELAY]. */
        private const val WAKE_LOCK_TIMEOUT_MILLIS = 10_000L
        private val READER_LOSS_DELAY = 5.seconds
        private val observeModeRetryDuration = 1.seconds
        private val aids = listOf("A0C0FFEEC0FFEE")

        private var instance: EmulationManager? = null

        @Synchronized
        fun getInstance(context: Context): EmulationManager =
            instance ?: EmulationManager(context.applicationContext).also { instance = it }
    }
}
