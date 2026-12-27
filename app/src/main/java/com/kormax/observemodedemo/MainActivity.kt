package com.kormax.observemodedemo

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.nfc.NfcAdapter
import android.nfc.NfcAdapter.FLAG_LISTEN_KEEP
import android.nfc.NfcAdapter.FLAG_READER_DISABLE
import android.nfc.NfcAdapter.FLAG_READER_NFC_BARCODE
import android.nfc.cardemulation.CardEmulation
import android.nfc.cardemulation.CardEmulation.CATEGORY_PAYMENT
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.kormax.observemodedemo.device.NfcInfoStore
import com.kormax.observemodedemo.device.buildDeviceReport
import com.kormax.observemodedemo.device.findDefaultWalletInfo
import com.kormax.observemodedemo.device.findSecureElementInfo
import com.kormax.observemodedemo.nfc.CardEmulationEvent
import com.kormax.observemodedemo.nfc.CardEmulationEvent.Type
import com.kormax.observemodedemo.nfc.PollingLoopEventSorter
import com.kormax.observemodedemo.nfc.frame.PollingFrameNameRegistry
import com.kormax.observemodedemo.settings.AppSettings
import com.kormax.observemodedemo.ui.ObserverScreen
import com.kormax.observemodedemo.ui.SettingsScreen
import com.kormax.observemodedemo.ui.rememberDefaultWalletInfo
import com.kormax.observemodedemo.ui.theme.ObserveModeDemoTheme
import com.kormax.observemodedemo.util.createJsonFileChooser
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val TAG = "MainActivity"

class MainActivity : ComponentActivity() {
    private var errors by mutableStateOf(listOf<String>())
    private val observeModeEnabledState = mutableStateOf(false)
    private val desiredObserveModeEnabledState = mutableStateOf(true)
    private var observeModeSwitching by mutableStateOf(false)
    private var registeredNfcEventCallback: CardEmulation.NfcEventCallback? = null
    private var registeredNfcEventCardEmulation: CardEmulation? = null
    private val nfcConfigurationMutex = Mutex()
    private val observeModeRetryDuration = 1.seconds
    private val aids = listOf("A0C0FFEEC0FFEE")
    private val settings by lazy { AppSettings(applicationContext) }
    private var appliedDiscoveryTechnologies: DiscoveryTechnologies? = null
    private val nfcInfoStore by lazy { NfcInfoStore.getInstance(this) }
    private val component by lazy { ComponentName(this, ObserveModeHostApduService::class.java) }
    private val pollingFrameNameRegistry by lazy { PollingFrameNameRegistry.load(resources) }
    private val sampleThreshold = 64
    private val loopEventSorter = PollingLoopEventSorter()
    private val exportFileTimestampFormatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")

    private data class DiscoveryTechnologies(val poll: Int, val listen: Int)

    private enum class ExportShareMode {
        TEXT,
        FILE,
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContext = this
        desiredObserveModeEnabledState.value = settings.observeModeOnStart

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    initializeNfc()
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable + Dispatchers.IO) {
                        nfcConfigurationMutex.withLock { unregisterNfcEventCallback() }
                    }
                }
            }
        }

        setContent {
            val snackbarHostState = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()

            val loopEvents = loopEventSorter.events

            var currentLoop: List<Loop> by remember { mutableStateOf(listOf()) }

            // Derive compose state from activity's mutable state - ensures recomposition
            // whenever the activity state changes (from initializeNfc or button toggle)
            val observeModeEnabledDerived by remember {
                derivedStateOf { this@MainActivity.observeModeEnabledState.value }
            }

            var settingsOpen by remember { mutableStateOf(false) }
            val defaultWalletInfo = rememberDefaultWalletInfo()
            val listState = rememberLazyListState()
            var currentMode by remember { mutableStateOf(settings.defaultDisplayMode) }

            fun sharePollingData(mode: ExportShareMode) {
                val eventsSnapshot = loopEvents.toList()
                if (eventsSnapshot.isEmpty()) {
                    return
                }
                scope.launch {
                    val payloadResult =
                        withContext(Dispatchers.Default) {
                            runCatching {
                                context(pollingFrameNameRegistry) {
                                    buildPollingExportPayload(appContext, eventsSnapshot)
                                }
                            }
                        }
                    val payload = payloadResult.getOrNull()
                    if (payload == null) {
                        Log.e(TAG, "Unable to export polling data", payloadResult.exceptionOrNull())
                        snackbarHostState.showSnackbar(
                            appContext.getString(R.string.export_share_failure),
                        )
                        return@launch
                    }

                    val shareTitle = appContext.getString(R.string.export_share_title)

                    when (mode) {
                        ExportShareMode.TEXT -> {
                            val chooser =
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).apply {
                                        type = "application/json"
                                        putExtra(Intent.EXTRA_TEXT, payload)
                                        putExtra(Intent.EXTRA_SUBJECT, shareTitle)
                                        putExtra(Intent.EXTRA_TITLE, shareTitle)
                                    },
                                    shareTitle,
                                )

                            try {
                                appContext.startActivity(chooser)
                            } catch (error: ActivityNotFoundException) {
                                Log.w(TAG, "No handler available for export", error)
                                snackbarHostState.showSnackbar(
                                    appContext.getString(R.string.export_share_unavailable),
                                )
                            }
                        }

                        ExportShareMode.FILE -> {
                            val timestamp = LocalDateTime.now().format(exportFileTimestampFormatter)
                            val chooserResult =
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        createJsonFileChooser(
                                            context = appContext,
                                            fileName = "observe-mode-export-$timestamp.json",
                                            title = shareTitle,
                                            content = payload,
                                        )
                                    }
                                }
                            val chooser = chooserResult.getOrNull()
                            if (chooser == null) {
                                Log.e(
                                    TAG,
                                    "Unable to write export file",
                                    chooserResult.exceptionOrNull(),
                                )
                                snackbarHostState.showSnackbar(
                                    appContext.getString(R.string.export_share_failure),
                                )
                                return@launch
                            }

                            try {
                                appContext.startActivity(chooser)
                            } catch (error: ActivityNotFoundException) {
                                Log.w(TAG, "No handler available for export file", error)
                                snackbarHostState.showSnackbar(
                                    appContext.getString(R.string.export_share_unavailable),
                                )
                            }
                        }
                    }
                }
            }

            SystemBroadcastReceiver(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED) { intent ->
                when (intent?.getIntExtra(NfcAdapter.EXTRA_ADAPTER_STATE, NfcAdapter.STATE_OFF)) {
                    NfcAdapter.STATE_ON,
                    NfcAdapter.STATE_OFF ->
                        lifecycleScope.launch { initializeNfc(adapterStateChanged = true) }
                }
            }

            SystemBroadcastReceiver(Constants.POLLING_LOOP_EVENT_ACTION) { intent ->
                val event =
                    intent?.getParcelableExtra(
                        Constants.POLLING_LOOP_EVENT_DATA_KEY,
                        PollingFrameNotification::class.java,
                    ) ?: return@SystemBroadcastReceiver

                loopEventSorter.add(event.frames.map { PollingLoopEvent(it, event.at) })

                errors = emptyList()

                // Sample 64 last polling loop events.
                val sample =
                    loopEventSorter.events
                        .asReversed()
                        .asSequence()
                        .filterIsInstance<PollingLoopEvent>()
                        .take(sampleThreshold)
                        .toList()
                        .reversed()
                        .toTypedArray()

                // Find a sequence that repeats at least two times back-to-back
                val unalignedLoop =
                    largestRepeatingSequence(
                        sample,
                        { it1, it2 -> it1.type == it2.type && it1.data.contentEquals(it2.data) },
                    )
                // Attempt to align polling loop sequence based on general assumptions about polling
                // loops
                val loop = alignPollingLoop(unalignedLoop)

                if (loop.isNotEmpty()) {
                    currentLoop = mapPollingEventsToLoopActivity(loop)
                }
            }

            ObserveModeDemoTheme {
                if (settingsOpen) {
                    BackHandler { settingsOpen = false }
                    SettingsScreen(
                        listenTechnologies = settings.listenTechnologies,
                        onListenTechnologiesChange = {
                            settings.listenTechnologies = it
                            applyDiscoverySettings()
                        },
                        barcodePolling = settings.barcodePolling,
                        onBarcodePollingChange = {
                            settings.barcodePolling = it
                            applyDiscoverySettings()
                        },
                        discoveryTechnologiesApply = settings.discoveryTechnologiesApply,
                        onDiscoveryTechnologiesApplyChange = {
                            settings.discoveryTechnologiesApply = it
                            applyDiscoverySettings()
                        },
                        observeModeOnStart = settings.observeModeOnStart,
                        onObserveModeOnStartChange = { settings.observeModeOnStart = it },
                        defaultDisplayMode = settings.defaultDisplayMode,
                        onDefaultDisplayModeChange = { settings.defaultDisplayMode = it },
                        walletInfo = defaultWalletInfo,
                        nfcInfo = nfcInfoStore.info,
                        onOpenDefaultApps = {
                            try {
                                startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                            } catch (e: ActivityNotFoundException) {
                                Log.w(TAG, "No default apps settings available", e)
                            }
                        },
                        onOpenNfcSettings = {
                            try {
                                startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
                            } catch (e: ActivityNotFoundException) {
                                Log.w(TAG, "No NFC settings available", e)
                            }
                        },
                        onShareDeviceInfo = { lifecycleScope.launch { shareDeviceInfo() } },
                        onBack = { settingsOpen = false },
                    )
                    return@ObserveModeDemoTheme
                }

                context(pollingFrameNameRegistry) {
                    ObserverScreen(
                        displayMode = currentMode,
                        onDisplayModeChange = { currentMode = it },
                        errors = errors,
                        loopEvents = loopEvents,
                        currentLoop = currentLoop,
                        observeModeEnabled = observeModeEnabledDerived,
                        observeModeSwitching = observeModeSwitching,
                        listState = listState,
                        snackbarHostState = snackbarHostState,
                        onShareText = { sharePollingData(ExportShareMode.TEXT) },
                        onShareFile = { sharePollingData(ExportShareMode.FILE) },
                        onClear = {
                            loopEventSorter.clear()
                            currentLoop = listOf()
                        },
                        onToggleObserveMode = {
                            scope.launch {
                                if (observeModeSwitching) {
                                    return@launch
                                }
                                val desired = !observeModeEnabledState.value
                                desiredObserveModeEnabledState.value = desired

                                val success =
                                    ensureNfcConfigured(
                                        reason = "user toggle",
                                        reportErrors = false,
                                    )
                                if (!success || observeModeEnabledState.value != desired) {
                                    snackbarHostState.showSnackbar(
                                        getString(
                                            if (desired) {
                                                R.string.error_observe_mode_enable
                                            } else {
                                                R.string.error_observe_mode_disable
                                            },
                                        ),
                                    )
                                }
                            }
                        },
                        onOpenSettings = { settingsOpen = true },
                    )
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        enableEdgeToEdge()
    }

    private val isInForeground
        get() = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

    private suspend fun shareDeviceInfo() {
        val chooser =
            try {
                withContext(Dispatchers.IO) {
                    createJsonFileChooser(
                        context = this@MainActivity,
                        fileName = "observe-mode-device-info.json",
                        title = getString(R.string.settings_device_share_title),
                        content =
                            buildDeviceReport(
                                context = this@MainActivity,
                                nfcInfo = nfcInfoStore.refresh(),
                                secureElements = findSecureElementInfo(this@MainActivity),
                                defaultWalletInfo = findDefaultWalletInfo(this@MainActivity),
                                settings = settings,
                            ),
                    )
                }
            } catch (e: IOException) {
                Log.e(TAG, "Unable to write device information", e)
                Toast.makeText(this, R.string.export_share_failure, Toast.LENGTH_SHORT).show()
                return
            }
        startActivity(chooser)
    }

    private suspend fun initializeNfc(adapterStateChanged: Boolean = false) {
        ensureNfcConfigured(
            reason = if (adapterStateChanged) "adapter state change" else "activity resume",
            adapterStateChanged = adapterStateChanged,
            reportErrors = true,
        )
        nfcInfoStore.refresh()
    }

    private fun applyDiscoverySettings() {
        lifecycleScope.launch {
            ensureNfcConfigured(reason = "settings change", reportErrors = true)
        }
    }

    /** Applies the NFC configuration and returns whether every step succeeded. */
    private suspend fun ensureNfcConfigured(
        reason: String,
        adapterStateChanged: Boolean = false,
        reportErrors: Boolean,
    ): Boolean = nfcConfigurationMutex.withLock {
        if (adapterStateChanged) {
            // Android clears the discovery technology when NFC is turned off.
            appliedDiscoveryTechnologies = null
        }
        if (!isInForeground) {
            return@withLock false
        }

        val currentErrors = mutableListOf<String>()
        observeModeSwitching = desiredObserveModeEnabledState.value != observeModeEnabledState.value
        val success =
            try {
                withContext(Dispatchers.IO) {
                    ensureNfcConfiguredLocked(reason = reason, errors = currentErrors)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // NfcAdapter methods throw while the NFC service is restarting.
                Log.e(TAG, "NFC is unavailable after $reason", e)
                observeModeEnabledState.value = false
                currentErrors += getString(R.string.error_nfc_unavailable)
                false
            } finally {
                observeModeSwitching = false
            }
        if (reportErrors) {
            errors = currentErrors
        }
        success
    }

    private suspend fun ensureNfcConfiguredLocked(
        reason: String,
        errors: MutableList<String>,
    ): Boolean {
        val nfcAdapter: NfcAdapter? =
            try {
                NfcAdapter.getDefaultAdapter(this@MainActivity)
            } catch (_: Exception) {
                null
            }

        if (nfcAdapter == null) {
            errors += getString(R.string.error_nfc_adapter)
            return false
        } else if (!nfcAdapter.isEnabled) {
            observeModeEnabledState.value = false
            errors += getString(R.string.error_nfc_disabled)
            return false
        } else if (!nfcAdapter.isObserveModeSupported) {
            observeModeEnabledState.value = false
            errors += getString(R.string.error_observe_mode_unsupported)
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
            errors += getString(R.string.error_card_emulation)
            return false
        }

        registerNfcEventCallback(cardEmulation)

        try {
            val desiredObserveModeEnabled = desiredObserveModeEnabledState.value

            // Must precede setPreferredService, which applies this default.
            if (
                !cardEmulation.setShouldDefaultToObserveModeForService(
                    component,
                    desiredObserveModeEnabled,
                )
            ) {
                errors += getString(R.string.error_observe_mode_preference)
            }

            if (!cardEmulation.setPreferredService(this@MainActivity, component)) {
                errors += getString(R.string.error_preferred_service)
            }

            // setObserveModeEnabled fails during a transaction.
            val retryStart = TimeSource.Monotonic.markNow()
            var observeModeSet = nfcAdapter.setObserveModeEnabled(desiredObserveModeEnabled)
            while (!observeModeSet && retryStart.elapsedNow() < observeModeRetryDuration) {
                delay(100)
                if (!isInForeground) {
                    return false
                }
                observeModeSet = nfcAdapter.setObserveModeEnabled(desiredObserveModeEnabled)
            }

            observeModeEnabledState.value =
                if (observeModeSet) desiredObserveModeEnabled else nfcAdapter.isObserveModeEnabled
            if (!observeModeSet) {
                Log.w(TAG, "Observe Mode not set to $desiredObserveModeEnabled after $reason")
                errors +=
                    if (desiredObserveModeEnabled) {
                        getString(R.string.error_observe_mode_enable)
                    } else {
                        getString(R.string.error_observe_mode_disable)
                    }
            }

            if (
                cardEmulation.getAidsForService(component, CATEGORY_PAYMENT) != aids &&
                    !cardEmulation.registerAidsForService(component, CATEGORY_PAYMENT, aids)
            ) {
                errors += getString(R.string.error_aid)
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
                        this@MainActivity,
                        discoveryTechnologies.poll,
                        discoveryTechnologies.listen,
                    )
                    appliedDiscoveryTechnologies = discoveryTechnologies
                } catch (_: Exception) {
                    errors += getString(R.string.error_discovery_technology)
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
        loopEventSorter.add(CardEmulationEvent(type))
    }

    private fun registerNfcEventCallback(cardEmulation: CardEmulation) {
        if (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA ||
                registeredNfcEventCallback != null
        ) {
            return
        }

        val callback =
            object : CardEmulation.NfcEventCallback {
                override fun onRemoteFieldChanged(isDetected: Boolean) =
                    addEvent(Type.RemoteFieldChanged(isDetected))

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
                    observeModeEnabledState.value = isEnabled
                    if (!isEnabled) {
                        lifecycleScope.launch {
                            ensureNfcConfigured(
                                reason = "observe mode state changed",
                                reportErrors = false,
                            )
                        }
                    }
                }
            }

        try {
            cardEmulation.registerNfcEventCallback(mainExecutor, callback)
            registeredNfcEventCallback = callback
            registeredNfcEventCardEmulation = cardEmulation
        } catch (e: Exception) {
            Log.e(TAG, "Unable to register NFC event callback", e)
        }
    }

    private fun unregisterNfcEventCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) {
            return
        }
        val callback = registeredNfcEventCallback ?: return
        try {
            registeredNfcEventCardEmulation?.unregisterNfcEventCallback(callback)
        } catch (e: Exception) {
            Log.e(TAG, "Unable to unregister NFC event callback", e)
        } finally {
            registeredNfcEventCallback = null
            registeredNfcEventCardEmulation = null
        }
    }
}
