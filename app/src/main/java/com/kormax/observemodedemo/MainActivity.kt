package com.kormax.observemodedemo

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.nfc.NfcAdapter
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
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
import com.kormax.observemodedemo.nfc.EmulationManager
import com.kormax.observemodedemo.scan.Scan
import com.kormax.observemodedemo.scan.ScanCollector
import com.kormax.observemodedemo.scan.buildScanInfo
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "MainActivity"

class MainActivity : ComponentActivity() {
    private val scanCollector by lazy { ScanCollector.getInstance(this) }
    private val emulationManager by lazy { EmulationManager.getInstance(this) }
    private val settings by lazy { scanCollector.settings }
    private val nfcInfoStore by lazy { NfcInfoStore.getInstance(this) }
    private val pollingFrameNameRegistry by lazy { scanCollector.registry }
    private val scanRecorder by lazy { scanCollector.recorder }
    private val scanStore by lazy { scanCollector.store }
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            settings.notifyInBackground = isGranted
            if (!isGranted) showToast(R.string.settings_background_notification_denied)
        }
    private val exportFileTimestampFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")

    private sealed interface Screen {
        data object Observer : Screen

        data object Settings : Screen

        data object ScanHistory : Screen

        data class Scan(val startTime: Instant) : Screen
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        emulationManager.onCreate()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    emulationManager.onResume(this@MainActivity)
                    nfcInfoStore.refresh()
                    awaitCancellation()
                } finally {
                    scanCollector.saveCurrentScan()
                    withContext(NonCancellable) { emulationManager.onPause() }
                }
            }
        }

        setContent {
            val snackbarHostState = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()

            var screen by remember { mutableStateOf<Screen>(Screen.Observer) }
            val defaultWalletInfo = rememberDefaultWalletInfo()
            val listState = rememberLazyListState()
            val scanHistoryListState = rememberLazyListState()
            var currentMode by remember { mutableStateOf(settings.defaultDisplayMode) }

            SystemBroadcastReceiver(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED) { intent ->
                when (intent?.getIntExtra(NfcAdapter.EXTRA_ADAPTER_STATE, NfcAdapter.STATE_OFF)) {
                    NfcAdapter.STATE_ON,
                    NfcAdapter.STATE_OFF ->
                        lifecycleScope.launch {
                            emulationManager.onAdapterStateChange()
                            nfcInfoStore.refresh()
                        }
                }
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
                        onScanTimeoutChange = {
                            settings.scanTimeout = it
                            scanCollector.scheduleSave()
                        },
                        saveInBackground = settings.saveInBackground,
                        onSaveInBackgroundChange = { settings.saveInBackground = it },
                        exitProfiles = settings.exitProfiles,
                        onExitProfilesChange = { settings.exitProfiles = it },
                        exitTimeout = settings.exitTimeout,
                        onExitTimeoutChange = { settings.exitTimeout = it },
                        exitApp = settings.exitApp,
                        onExitAppChange = { settings.exitApp = it },
                        notifyInBackground = settings.notifyInBackground,
                        onNotifyInBackgroundChange = ::setNotifyInBackground,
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
                        onDelete = scanCollector::delete,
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
                                scanCollector.delete(setOf(startTime))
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
                        errors = emulationManager.errors,
                        loopEvents = scanRecorder.events,
                        currentLoop = scanRecorder.loop,
                        observeModeEnabled = emulationManager.isObserveModeEnabled,
                        observeModeSwitching = emulationManager.isObserveModeSwitching,
                        listState = listState,
                        snackbarHostState = snackbarHostState,
                        onOpenScanHistory = { screen = Screen.ScanHistory },
                        onClear = scanCollector::clear,
                        onToggleObserveMode = {
                            scope.launch {
                                if (emulationManager.isObserveModeSwitching) return@launch
                                val desired = !emulationManager.isObserveModeEnabled
                                if (!emulationManager.toggleObserveMode()) {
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

    override fun onStart() {
        super.onStart()
        scanCollector.isAppVisible = true
        if (!areNotificationsEnabled()) settings.notifyInBackground = false
    }

    override fun onStop() {
        scanCollector.isAppVisible = false
        super.onStop()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        enableEdgeToEdge()
    }

    private fun setNotifyInBackground(isEnabled: Boolean) {
        if (isEnabled && !areNotificationsEnabled()) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            settings.notifyInBackground = isEnabled
        }
    }

    private fun areNotificationsEnabled() =
        getSystemService(NotificationManager::class.java).areNotificationsEnabled()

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

    private fun applyDiscoverySettings() {
        lifecycleScope.launch { emulationManager.onSettingsChange() }
    }
}
