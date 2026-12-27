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
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.kormax.observemodedemo.device.NfcInfoStore
import com.kormax.observemodedemo.device.buildDeviceReport
import com.kormax.observemodedemo.device.findDefaultWalletInfo
import com.kormax.observemodedemo.device.findSecureElementInfo
import com.kormax.observemodedemo.nfc.CardEmulationEvent
import com.kormax.observemodedemo.nfc.CardEmulationEvent.Type
import com.kormax.observemodedemo.nfc.frame.PollingFrameNameRegistry
import com.kormax.observemodedemo.scan.Scan
import com.kormax.observemodedemo.scan.ScanRecorder
import com.kormax.observemodedemo.scan.ScanStore
import com.kormax.observemodedemo.scan.buildScanInfo
import com.kormax.observemodedemo.settings.AppSettings
import com.kormax.observemodedemo.ui.ObserverScreen
import com.kormax.observemodedemo.ui.ScanHistoryScreen
import com.kormax.observemodedemo.ui.ScanScreen
import com.kormax.observemodedemo.ui.SettingsScreen
import com.kormax.observemodedemo.ui.rememberDefaultWalletInfo
import com.kormax.observemodedemo.ui.theme.ObserveModeDemoTheme
import com.kormax.observemodedemo.util.createJsonFileChooser
import com.kormax.observemodedemo.util.writeSharedFile
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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
    private val maxSaveDelay = 10.seconds
    private val saveInterval = 1.minutes
    private val aids = listOf("A0C0FFEEC0FFEE")
    private val settings by lazy { AppSettings(applicationContext) }
    private var appliedDiscoveryTechnologies: DiscoveryTechnologies? = null
    private val nfcInfoStore by lazy { NfcInfoStore.getInstance(this) }
    private val component by lazy { ComponentName(this, ObserveModeHostApduService::class.java) }
    private val pollingFrameNameRegistry by lazy { PollingFrameNameRegistry.load(resources) }
    private val scanRecorder = ScanRecorder()
    private val scanStore by lazy {
        ScanStore(applicationContext, pollingFrameNameRegistry, settings)
    }
    private val exportFileTimestampFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")

    private data class DiscoveryTechnologies(val poll: Int, val listen: Int)

    private sealed interface Screen {
        data object Observer : Screen

        data object Settings : Screen

        data object ScanHistory : Screen

        data class Scan(val startTime: Instant) : Screen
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
                    while (true) {
                        delay(saveInterval)
                        saveCurrentScan()
                    }
                } finally {
                    withContext(NonCancellable) { saveCurrentScan() }
                    withContext(NonCancellable + Dispatchers.IO) {
                        nfcConfigurationMutex.withLock { unregisterNfcEventCallback() }
                    }
                }
            }
        }

        setContent {
            val snackbarHostState = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()

            // Derive compose state from activity's mutable state - ensures recomposition
            // whenever the activity state changes (from initializeNfc or button toggle)
            val observeModeEnabledDerived by remember {
                derivedStateOf { this@MainActivity.observeModeEnabledState.value }
            }

            var screen by remember { mutableStateOf<Screen>(Screen.Observer) }
            val defaultWalletInfo = rememberDefaultWalletInfo()
            val listState = rememberLazyListState()
            val scanHistoryListState = rememberLazyListState()
            var currentMode by remember { mutableStateOf(settings.defaultDisplayMode) }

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

                val delivery = event.frames.map { PollingLoopEvent(it, event.at) }
                val finishedScan = scanRecorder.add(delivery, settings.scanTimeout.duration)
                lifecycleScope.launch { saveScan(finishedScan) }

                errors = emptyList()
            }

            LaunchedEffect(scanRecorder.events, settings.scanTimeout) {
                val timeout = settings.scanTimeout.duration
                val saveDelay = minOf(timeout, maxSaveDelay)
                delay(saveDelay)
                saveCurrentScan()
                delay(timeout - saveDelay)
                saveScan(scanRecorder.finish())
            }

            ObserveModeDemoTheme {
                if (screen == Screen.Settings) {
                    BackHandler { screen = Screen.Observer }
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
                        scanTimeout = settings.scanTimeout,
                        onScanTimeoutChange = { settings.scanTimeout = it },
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
                        onBack = { screen = Screen.Observer },
                    )
                    return@ObserveModeDemoTheme
                }

                val currentScan = scanRecorder.currentScan
                if (screen == Screen.ScanHistory) {
                    BackHandler { screen = Screen.Observer }
                    LaunchedEffect(Unit) { scanStore.load() }
                    ScanHistoryScreen(
                        currentScan =
                            remember(currentScan?.events) {
                                context(pollingFrameNameRegistry) {
                                    currentScan?.let { buildScanInfo(it) }
                                }
                            },
                        savedScans = scanStore.scans,
                        listState = scanHistoryListState,
                        onOpenScan = { screen = Screen.Scan(it) },
                        onShare = { lifecycleScope.launch { shareScans(it) } },
                        onDelete = ::deleteScans,
                        onBack = { screen = Screen.Observer },
                    )
                    return@ObserveModeDemoTheme
                }

                (screen as? Screen.Scan)?.let { (startTime) ->
                    BackHandler { screen = Screen.ScanHistory }
                    val isCurrent = currentScan?.startTime == startTime
                    // Current scan stays open after it is finished.
                    var openedScan by remember(startTime) { mutableStateOf<Scan?>(null) }
                    LaunchedEffect(startTime, currentScan?.events) {
                        if (isCurrent) {
                            openedScan = currentScan
                        } else if (openedScan == null) {
                            try {
                                openedScan = scanStore.read(startTime)
                            } catch (e: IOException) {
                                Log.e(TAG, "Unable to open scan", e)
                                showToast(R.string.scan_error_open)
                                screen = Screen.ScanHistory
                            }
                        }
                    }
                    val scan = openedScan
                    if (scan == null) {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            content = {},
                        )
                        return@ObserveModeDemoTheme
                    }
                    context(pollingFrameNameRegistry) {
                        ScanScreen(
                            scan = scan,
                            savedScan =
                                scanStore.scans
                                    ?.find { it.startTime == startTime }
                                    ?.takeUnless { isCurrent },
                            displayMode = currentMode,
                            onDisplayModeChange = { currentMode = it },
                            onShare = { lifecycleScope.launch { shareScans(setOf(startTime)) } },
                            onRename = { title ->
                                lifecycleScope.launch {
                                    try {
                                        scanStore.rename(startTime, title)
                                    } catch (e: IOException) {
                                        Log.e(TAG, "Unable to rename scan", e)
                                        showToast(R.string.scan_error_save)
                                    }
                                }
                            },
                            onDelete = {
                                screen = Screen.ScanHistory
                                deleteScans(setOf(startTime))
                            },
                            onBack = { screen = Screen.ScanHistory },
                        )
                    }
                    return@ObserveModeDemoTheme
                }

                context(pollingFrameNameRegistry) {
                    ObserverScreen(
                        displayMode = currentMode,
                        onDisplayModeChange = { currentMode = it },
                        errors = errors,
                        loopEvents = scanRecorder.events,
                        currentLoop = scanRecorder.loop,
                        observeModeEnabled = observeModeEnabledDerived,
                        observeModeSwitching = observeModeSwitching,
                        listState = listState,
                        snackbarHostState = snackbarHostState,
                        onOpenScanHistory = { screen = Screen.ScanHistory },
                        onClear = {
                            val scan = scanRecorder.clear()
                            lifecycleScope.launch { saveScan(scan) }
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
                        onOpenSettings = { screen = Screen.Settings },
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

    private fun deleteScans(startTimes: Set<Instant>) {
        if (scanRecorder.startTime in startTimes) scanRecorder.clear()
        lifecycleScope.launch { scanStore.delete(startTimes) }
    }

    private suspend fun saveCurrentScan() = saveScan(scanRecorder.takeUnsavedScan())

    private suspend fun saveScan(scan: Scan?) {
        try {
            scan?.let { scanStore.save(it) }
        } catch (e: IOException) {
            Log.e(TAG, "Unable to save scan", e)
            showToast(R.string.scan_error_save)
        }
    }

    private fun showToast(@StringRes text: Int) =
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    /** Shares each scan as a separate file. */
    private suspend fun shareScans(startTimes: Set<Instant>) {
        val chooser =
            try {
                withContext(Dispatchers.IO) {
                    val files =
                        startTimes.sorted().map { startTime ->
                            val timestamp =
                                exportFileTimestampFormatter.format(
                                    startTime.atZone(ZoneId.systemDefault()),
                                )
                            writeSharedFile(
                                context = this@MainActivity,
                                fileName = "observe-mode-scan-$timestamp.json",
                                content = exportScan(startTime),
                            )
                        }
                    createJsonFileChooser(getString(R.string.export_share_title), files)
                }
            } catch (e: IOException) {
                Log.e(TAG, "Unable to export scans", e)
                showToast(R.string.export_share_failure)
                return
            }
        startActivity(chooser)
    }

    @Throws(IOException::class)
    private suspend fun exportScan(startTime: Instant): String {
        val currentScan = scanRecorder.currentScan
        // Saved scans contain the software versions they were collected with.
        if (currentScan?.startTime != startTime) return scanStore.readJson(startTime)
        return context(pollingFrameNameRegistry) {
            buildPollingExportPayload(this, currentScan, settings)
        }
    }

    private suspend fun shareDeviceInfo() {
        val chooser =
            try {
                withContext(Dispatchers.IO) {
                    val file =
                        writeSharedFile(
                            context = this@MainActivity,
                            fileName = "observe-mode-device-info.json",
                            content =
                                buildDeviceReport(
                                    context = this@MainActivity,
                                    nfcInfo = nfcInfoStore.refresh(),
                                    secureElements = findSecureElementInfo(this@MainActivity),
                                    defaultWalletInfo = findDefaultWalletInfo(this@MainActivity),
                                    settings = settings,
                                ),
                        )
                    createJsonFileChooser(
                        getString(R.string.settings_device_share_title),
                        listOf(file),
                    )
                }
            } catch (e: IOException) {
                Log.e(TAG, "Unable to write device information", e)
                showToast(R.string.export_share_failure)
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
        val finishedScan = scanRecorder.add(CardEmulationEvent(type), settings.scanTimeout.duration)
        lifecycleScope.launch { saveScan(finishedScan) }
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
