package com.kormax.observemodedemo

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.kormax.observemodedemo.device.NfcInfoStore
import com.kormax.observemodedemo.device.buildDeviceReport
import com.kormax.observemodedemo.device.findDefaultWalletInfo
import com.kormax.observemodedemo.device.findSecureElementInfo
import com.kormax.observemodedemo.settings.AppSettings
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
    private var registeredNfcEventCallback: CardEmulation.NfcEventCallback? = null
    private var registeredNfcEventCardEmulation: CardEmulation? = null
    private val nfcConfigurationMutex = Mutex()
    private val observeModeRetryDuration = 1.seconds
    private val aids = listOf("A0C0FFEEC0FFEE")
    private val settings by lazy { AppSettings(applicationContext) }
    private var appliedDiscoveryTechnologies: DiscoveryTechnologies? = null
    private val nfcInfoStore by lazy { NfcInfoStore.getInstance(this) }
    private val component by lazy { ComponentName(this, ObserveModeHostApduService::class.java) }
    private val sortThreshold = 16
    private val sampleThreshold = 64
    private val wrapThreshold = 1_000_000L * 3 // 3 seconds
    private val exportFileTimestampFormatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")

    private data class DiscoveryTechnologies(val poll: Int, val listen: Int)

    private enum class ExportShareMode {
        TEXT,
        FILE,
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

            var loopEvents: List<PollingLoopEvent> by remember { mutableStateOf(listOf()) }

            var currentLoop: List<Loop> by remember { mutableStateOf(listOf()) }

            // Derive compose state from activity's mutable state - ensures recomposition
            // whenever the activity state changes (from initializeNfc or button toggle)
            val observeModeEnabledDerived by remember {
                derivedStateOf { this@MainActivity.observeModeEnabledState.value }
            }

            var exportMenuExpanded by remember { mutableStateOf(false) }
            var settingsMenuExpanded by remember { mutableStateOf(false) }
            var settingsOpen by remember { mutableStateOf(false) }
            val defaultWalletInfo = rememberDefaultWalletInfo()
            val listState = rememberLazyListState()
            var currentMode by remember { mutableStateOf(settings.defaultDisplayMode) }

            LaunchedEffect(loopEvents.isEmpty()) {
                if (loopEvents.isEmpty()) {
                    exportMenuExpanded = false
                }
            }

            fun sharePollingData(mode: ExportShareMode) {
                exportMenuExpanded = false
                val eventsSnapshot = loopEvents.toList()
                if (eventsSnapshot.isEmpty()) {
                    return
                }
                scope.launch {
                    val payloadResult =
                        withContext(Dispatchers.Default) {
                            runCatching { buildPollingExportPayload(appContext, eventsSnapshot) }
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

                loopEvents += event.frames.map { PollingLoopEvent(it, -1, event.at) }

                val toSort = loopEvents.takeLast(maxOf(sortThreshold, event.frames.size) + 1)

                // HostEmulation manager may deliver "Expeditable" frame types (F, U) in front of
                // all of the other frames regardless of the original order.
                // Because of that, we have to re-sort the received loop events back after the fact.
                // What complicates the task, is that the timestamp value may wrap back
                // due to specifics of internal timer implementation on the NFC controller
                // To handle that, we can sample N last frames, find out which ones were not wrapped
                // by checking that they are not M seconds earlier than the first frame, and split
                // frames into wrapped and not-wrapped after the fact
                // Inside of those two groups, we can restore the order by sorting via timestamps.
                // For the resulting events, re-calculate the delta from the previous event,
                // and replace last N events with the updated ones
                if (toSort.isNotEmpty()) {
                    val first = toSort.first()

                    val (wrapped, notWrapped) =
                        toSort.drop(1).partition { it.timestamp < first.timestamp - wrapThreshold }

                    if (wrapped.isNotEmpty()) {
                        Log.i(
                            TAG,
                            "Loop wrapped" +
                                " from ${notWrapped.size} ${
                                        mapPollingLoopEventsToString(
                                            notWrapped,
                                        )
                                    }" +
                                " to ${wrapped.size} ${mapPollingLoopEventsToString(wrapped)}",
                        )
                    }

                    val sorted =
                        (notWrapped.sortedBy { it.timestamp } + wrapped.sortedBy { it.timestamp })

                    // Update deltas for sorted elements
                    var previousTimestamp = first.timestamp
                    val updated =
                        sorted
                            .mapIndexed { index, element ->
                                val delta = (element.timestamp - previousTimestamp).coerceAtLeast(0)
                                previousTimestamp = element.timestamp
                                element.withDelta(delta)
                            }
                            .toMutableList()

                    loopEvents = loopEvents.dropLast(updated.size) + updated
                }

                errors = emptyList()

                // Sample 64 last frames.
                val sample = loopEvents.takeLast(sampleThreshold).toTypedArray()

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

                Scaffold(
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            colors =
                                TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    titleContentColor = MaterialTheme.colorScheme.primary,
                                ),
                            title = { Text(stringResource(R.string.main_title)) },
                            actions = {
                                Box {
                                    IconButton(
                                        enabled = loopEvents.isNotEmpty(),
                                        onClick = { exportMenuExpanded = true },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Share,
                                            contentDescription =
                                                stringResource(
                                                    R.string.export_share_content_description,
                                                ),
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = exportMenuExpanded && loopEvents.isNotEmpty(),
                                        onDismissRequest = { exportMenuExpanded = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(
                                                        R.string.export_share_text_option,
                                                    ),
                                                )
                                            },
                                            onClick = { sharePollingData(ExportShareMode.TEXT) },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Outlined.Share,
                                                    contentDescription = null,
                                                )
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(
                                                        R.string.export_share_file_option,
                                                    ),
                                                )
                                            },
                                            onClick = { sharePollingData(ExportShareMode.FILE) },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Outlined.Email,
                                                    contentDescription = null,
                                                )
                                            },
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        loopEvents = listOf()
                                        currentLoop = listOf()
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = stringResource(R.string.main_clear),
                                    )
                                }
                                Box {
                                    IconButton(onClick = { settingsMenuExpanded = true }) {
                                        Icon(
                                            imageVector = Icons.Outlined.Settings,
                                            contentDescription =
                                                stringResource(R.string.menu_content_description),
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = settingsMenuExpanded,
                                        onDismissRequest = { settingsMenuExpanded = false },
                                    ) {
                                        Text(
                                            text = stringResource(R.string.menu_display_mode),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier =
                                                Modifier.padding(
                                                    horizontal = 12.dp,
                                                    vertical = 8.dp,
                                                ),
                                        )
                                        for (mode in DisplayMode.entries) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(mode.label)) },
                                                onClick = {
                                                    currentMode = mode
                                                    settingsMenuExpanded = false
                                                },
                                                trailingIcon = {
                                                    if (currentMode == mode) {
                                                        Icon(
                                                            imageVector =
                                                                Icons.Outlined.CheckCircle,
                                                            contentDescription =
                                                                stringResource(
                                                                    R.string.menu_selected,
                                                                ),
                                                        )
                                                    }
                                                },
                                            )
                                        }

                                        Divider()

                                        DropdownMenuItem(
                                            text = {
                                                Text(stringResource(R.string.settings_title))
                                            },
                                            onClick = {
                                                settingsMenuExpanded = false
                                                settingsOpen = true
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Outlined.Settings,
                                                    contentDescription = null,
                                                )
                                            },
                                        )
                                    }
                                }
                            },
                        )
                    },
                ) { innerPadding ->
                    Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        Column(modifier = Modifier.weight(8f).fillMaxWidth()) {
                            if (errors.isNotEmpty()) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    for (error in errors) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Warning,
                                                contentDescription =
                                                    stringResource(R.string.main_warning),
                                            )
                                            Text(text = error)
                                        }
                                    }
                                }
                            } else {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    userScrollEnabled = true,
                                ) {
                                    when (currentMode) {
                                        DisplayMode.LOOP ->
                                            items(currentLoop) { PollingLoopItem(loop = it) }

                                        DisplayMode.HISTORY ->
                                            items(loopEvents) {
                                                PollingEventItem(event = it, display = "timestamp")
                                            }
                                    }
                                }
                            }
                        }
                        Divider()
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                        ) {
                            Text(
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                text =
                                    stringResource(
                                        if (observeModeEnabledDerived) {
                                            R.string.main_observe_mode_on
                                        } else {
                                            R.string.main_observe_mode_off
                                        },
                                    ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        Column(
                            modifier =
                                Modifier.weight(1f)
                                    .fillMaxWidth()
                                    .background(color = Color.Transparent),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        val desired =
                                            !this@MainActivity.observeModeEnabledState.value
                                        this@MainActivity.desiredObserveModeEnabledState.value =
                                            desired

                                        val success =
                                            ensureNfcConfigured(
                                                reason = "user toggle",
                                                reportErrors = false,
                                            )
                                        val actual = this@MainActivity.observeModeEnabledState.value

                                        val isApplied = success && actual == desired
                                        snackbarHostState.showSnackbar(
                                            getString(
                                                when {
                                                    desired && isApplied ->
                                                        R.string.main_observe_mode_enabled
                                                    desired ->
                                                        R.string.main_observe_mode_enable_failure
                                                    isApplied -> R.string.main_observe_mode_disabled
                                                    else ->
                                                        R.string.main_observe_mode_disable_failure
                                                },
                                            ),
                                        )
                                    }
                                },
                            ) {
                                Text(stringResource(R.string.main_observe_mode_toggle))
                            }
                        }
                    }
                }
            }
        }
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

    private fun registerNfcEventCallback(cardEmulation: CardEmulation) {
        if (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA ||
                registeredNfcEventCallback != null
        ) {
            return
        }

        val callback =
            object : CardEmulation.NfcEventCallback {
                override fun onObserveModeStateChanged(isEnabled: Boolean) {
                    observeModeEnabledState.value = isEnabled
                    Log.d(TAG, "Observe Mode state changed: isEnabled=$isEnabled")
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

@Composable
fun PollingLoopItem(loop: Loop) {
    return Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = mapDeltaToTimeText(loop.startDelta),
            // fontSize = 12.sp
        )

        ElevatedCard(
            colors =
                CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().wrapContentHeight(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                for (event in loop.events) {
                    // Decide if we want to display delta values between frame blocks or in them
                    /*Text(
                        text = mapTimestampToTimeText(event.delta),
                        fontSize = 12.sp
                    )*/
                    PollingEventItem(event = event, display = "delta")
                }
                Text(
                    text = mapDeltaToTimeText(loop.endDelta),
                    // fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
fun PollingEventItem(event: PollingLoopEvent, display: String = "delta") {
    val (typeName, color) = mapPollingFrameTypeToNameAndColor(event.type)
    val dataGainDisplayed = typeName !in Constants.POLLING_FRAME_TYPES_WITHOUT_GAIN_AND_DATA

    val (type, delta, gain) =
        Triple(
            typeName,
            when (display) {
                "delta" -> mapDeltaToTimeText(event.delta)
                "timestamp" -> event.timestamp.toString()
                else -> ""
            },
            mapVendorSpecificGainToPowerPercentage(event.vendorSpecificGain),
        )

    ElevatedCard(
        colors =
            CardDefaults.cardColors(
                containerColor =
                    MaterialTheme.colorScheme.surfaceVariant
                        .copy(alpha = 0.8f)
                        .compositeOver(color.copy(alpha = 0.2f)),
            ),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        modifier =
            Modifier.fillMaxWidth()
                .wrapContentHeight()
                .border(
                    width = 1.dp,
                    color = color.copy(alpha = 0.8f),
                    shape = MaterialTheme.shapes.medium,
                ),
    ) {
        Column(modifier = Modifier.fillMaxWidth().width(IntrinsicSize.Max)) {
            Row(
                modifier =
                    Modifier.padding(
                            bottom = if (dataGainDisplayed) 4.dp else 10.dp,
                            top = 10.dp,
                            start = 10.dp,
                            end = 10.dp,
                        )
                        .fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Text(text = type, modifier = Modifier.width(32.dp))

                Spacer(modifier = Modifier.width(8.dp))

                Text(text = event.name, modifier = Modifier.weight(1f))

                if (display != "") {
                    Text(
                        textAlign = TextAlign.End,
                        text = delta,
                        modifier = Modifier.wrapContentWidth(Alignment.End),
                    )
                }
            }
            if (dataGainDisplayed) {
                Divider(modifier = Modifier.fillMaxWidth(), color = color.copy(alpha = 0.6f))
                Row(
                    modifier =
                        Modifier.padding(top = 4.dp, bottom = 10.dp, start = 10.dp, end = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(modifier = Modifier.weight(1f), text = event.data.toHexString())
                    Text(text = gain)
                }
            }
        }
    }
}
