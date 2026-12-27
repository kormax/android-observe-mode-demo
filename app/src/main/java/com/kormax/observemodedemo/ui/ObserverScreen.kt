package com.kormax.observemodedemo.ui

import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonSize
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kormax.observemodedemo.Constants
import com.kormax.observemodedemo.DisplayMode
import com.kormax.observemodedemo.Loop
import com.kormax.observemodedemo.PollingLoopEvent
import com.kormax.observemodedemo.R
import com.kormax.observemodedemo.device.findDeviceSchematic
import com.kormax.observemodedemo.mapDeltaToTimeText
import com.kormax.observemodedemo.mapPollingFrameTypeToName
import com.kormax.observemodedemo.mapPollingFrameTypeToNameAndColor
import com.kormax.observemodedemo.mapVendorSpecificGainToPowerPercentage
import com.kormax.observemodedemo.nfc.CardEmulationEvent
import com.kormax.observemodedemo.nfc.CardEmulationEvent.Type
import com.kormax.observemodedemo.nfc.NfcEvent
import com.kormax.observemodedemo.nfc.frame.PollingFrameNameRegistry
import com.kormax.observemodedemo.splitIntoFieldSessions
import com.kormax.observemodedemo.ui.theme.tintedContainerColors
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

context(registry: PollingFrameNameRegistry)
@Composable
fun ObserverScreen(
    displayMode: DisplayMode,
    onDisplayModeChange: (DisplayMode) -> Unit,
    errors: List<String>,
    loopEvents: List<NfcEvent>,
    currentLoop: List<Loop>,
    observeModeEnabled: Boolean,
    observeModeSwitching: Boolean,
    listState: LazyListState,
    snackbarHostState: SnackbarHostState,
    onShareText: () -> Unit,
    onShareFile: () -> Unit,
    onClear: () -> Unit,
    onToggleObserveMode: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val displayedEvents =
        remember(loopEvents) {
            loopEvents.filter {
                it !is CardEmulationEvent || cardEmulationEventTitle(it.type) != null
            }
        }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(stringResource(R.string.main_title)) },
                actions = {
                    ExportMenu(
                        enabled = loopEvents.isNotEmpty(),
                        onShareText = onShareText,
                        onShareFile = onShareFile,
                    )
                    IconButton(onClick = onClear) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.main_clear),
                        )
                    }
                    MainMenu(
                        displayMode = displayMode,
                        onDisplayModeChange = onDisplayModeChange,
                        onOpenSettings = onOpenSettings,
                    )
                },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                windowInsets =
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Top,
                    ),
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            ObserveModeToggle(
                enabled = observeModeEnabled,
                switching = observeModeSwitching,
                onToggle = onToggleObserveMode,
                modifier =
                    Modifier.fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                            ),
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            val hasContent =
                when (displayMode) {
                    DisplayMode.LOOP -> currentLoop.isNotEmpty()
                    DisplayMode.HISTORY -> displayedEvents.isNotEmpty()
                }
            when {
                errors.isNotEmpty() -> ErrorList(errors)
                !hasContent ->
                    EmptyState(
                        observing = observeModeEnabled,
                        framesReceived = loopEvents.any { it is PollingLoopEvent },
                    )
                displayMode == DisplayMode.LOOP -> LoopList(currentLoop, listState)
                else -> HistoryList(displayedEvents, listState)
            }
        }
    }
}

@Composable
private fun ExportMenu(enabled: Boolean, onShareText: () -> Unit, onShareFile: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }

    LaunchedEffect(enabled) {
        if (!enabled) {
            expanded = false
        }
    }

    Box {
        IconButton(enabled = enabled, onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Outlined.Share,
                contentDescription = stringResource(R.string.export_share_content_description),
            )
        }
        DropdownMenuPopup(
            expanded = expanded && enabled,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShapes()) {
                DropdownMenuItem(
                    onClick = {
                        expanded = false
                        onShareText()
                    },
                    text = { Text(stringResource(R.string.export_share_text_option)) },
                    shape = MenuDefaults.leadingItemShape,
                    leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                )
                DropdownMenuItem(
                    onClick = {
                        expanded = false
                        onShareFile()
                    },
                    text = { Text(stringResource(R.string.export_share_file_option)) },
                    shape = MenuDefaults.trailingItemShape,
                    leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
                )
            }
        }
    }
}

@Composable
private fun MainMenu(
    displayMode: DisplayMode,
    onDisplayModeChange: (DisplayMode) -> Unit,
    onOpenSettings: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val displayModes = DisplayMode.entries

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Outlined.Settings,
                contentDescription = stringResource(R.string.menu_content_description),
            )
        }
        DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 2)) {
                MenuDefaults.DropdownMenuGroupLabel {
                    Text(stringResource(R.string.menu_display_mode))
                }
                displayModes.forEachIndexed { index, mode ->
                    SelectableDropdownMenuItem(
                        selected = mode == displayMode,
                        onClick = {
                            expanded = false
                            onDisplayModeChange(mode)
                        },
                        text = { Text(stringResource(mode.label)) },
                        shapes = MenuDefaults.itemShape(index = index, count = displayModes.size),
                        selectedLeadingIcon = {
                            Icon(Icons.Outlined.Check, contentDescription = null)
                        },
                    )
                }
            }
            Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 1, count = 2)) {
                DropdownMenuItem(
                    onClick = {
                        expanded = false
                        onOpenSettings()
                    },
                    text = { Text(stringResource(R.string.settings_title)) },
                    shape = MenuDefaults.standaloneItemShape,
                    leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                )
            }
        }
    }
}

@Composable
private fun ObserveModeToggle(
    enabled: Boolean,
    switching: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showProgress by remember { mutableStateOf(false) }
    LaunchedEffect(switching) {
        if (switching) {
            delay(PROGRESS_DELAY)
        }
        showProgress = switching
    }

    ToggleButton(
        checked = enabled,
        onCheckedChange = { onToggle() },
        modifier = modifier,
        buttonSize = ToggleButtonSize.Medium,
        icon = {
            if (showProgress) {
                LoadingIndicator(
                    modifier = Modifier.size(24.dp),
                    color = LocalContentColor.current,
                )
            } else {
                Icon(
                    painter =
                        painterResource(
                            if (enabled) R.drawable.ic_visibility else R.drawable.ic_visibility_off,
                        ),
                    contentDescription = null,
                )
            }
        },
        colors =
            ToggleButtonDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surfaceBright,
                contentColor = MaterialTheme.colorScheme.primary,
            ),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
    ) {
        Text(
            text =
                stringResource(
                    when {
                        showProgress && enabled -> R.string.main_observe_mode_turning_off
                        showProgress -> R.string.main_observe_mode_turning_on
                        enabled -> R.string.main_observe_mode_on
                        else -> R.string.main_observe_mode_off
                    },
                ),
            style = MaterialTheme.typography.titleMediumEmphasized,
        )
    }
}

@Composable
private fun ErrorList(errors: List<String>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        items(errors.size) { index ->
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(index = index, count = errors.size),
                colors =
                    ListItemDefaults.segmentedColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        leadingContentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = stringResource(R.string.main_warning),
                    )
                },
            ) {
                Text(errors[index])
            }
        }
    }
}

@Composable
private fun EmptyState(observing: Boolean, framesReceived: Boolean) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        val hintSize = minOf(maxWidth, maxHeight, PLACEMENT_HINT_MAX_SIZE)
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val context = LocalContext.current
            val configuration = LocalConfiguration.current
            val schematic = remember(context, configuration) { findDeviceSchematic(context) }
            ReaderPlacementHint(
                schematic = schematic,
                active = observing,
                readerDetected = framesReceived,
                maxSize = hintSize,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                text =
                    stringResource(
                        when {
                            !observing -> R.string.main_empty_observe_mode_off
                            framesReceived -> R.string.main_empty_detecting_loop
                            else -> R.string.main_empty_waiting_for_reader
                        },
                    ),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                minLines = 2,
            )
        }
    }
}

context(registry: PollingFrameNameRegistry)
@Composable
private fun LoopList(loops: List<Loop>, listState: LazyListState) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(loops.size) { index -> PollingLoopItem(loop = loops[index]) }
    }
}

context(registry: PollingFrameNameRegistry)
@Composable
private fun HistoryList(events: List<NfcEvent>, listState: LazyListState) {
    val sessions = remember(events) { splitIntoFieldSessions(events) }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().lazyListScrollbar(listState),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        sessions.forEachIndexed { sessionIndex, session ->
            items(session.size) { index ->
                val event = session[index]
                val startsNextSession = sessionIndex > 0 && index == 0
                val modifier = Modifier.padding(top = if (startsNextSession) SESSION_GAP else 0.dp)
                when (event) {
                    is PollingLoopEvent ->
                        PollingEventItem(
                            event = event,
                            time = event.timestamp.toString(),
                            index = index,
                            count = session.size,
                            modifier = modifier,
                        )
                    is CardEmulationEvent ->
                        CardEmulationEventItem(
                            event = event,
                            index = index,
                            count = session.size,
                            modifier = modifier,
                        )
                }
            }
        }
    }
}

context(registry: PollingFrameNameRegistry)
@Composable
private fun PollingLoopItem(loop: Loop) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val isStartContinuous = loop.startDelta == -1L
        if (!isStartContinuous) {
            Text(
                text = mapDeltaToTimeText(loop.startDelta),
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val firstEventIndex = if (isStartContinuous) 1 else 0
        val rowCount = firstEventIndex + loop.events.size + 1
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            if (isStartContinuous) {
                LoopEdgeItem(delta = loop.startDelta, index = 0, count = rowCount)
            }
            loop.events.forEachIndexed { index, event ->
                PollingEventItem(
                    event = event,
                    time = mapDeltaToTimeText(event.delta),
                    index = firstEventIndex + index,
                    count = rowCount,
                )
            }
            LoopEdgeItem(delta = loop.endDelta, index = rowCount - 1, count = rowCount)
        }
    }
}

/** First or last row of a loop. */
@Composable
private fun LoopEdgeItem(delta: Long, index: Int, count: Int) {
    val (containerColor, contentColor) = frameColors(PollingLoopEvent.OFF)
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        modifier = Modifier.fillMaxWidth().heightIn(min = FIELD_ROW_MIN_HEIGHT),
        contentPadding = FIELD_ROW_PADDING,
        colors =
            ListItemDefaults.segmentedColors(
                containerColor = containerColor,
                contentColor = contentColor,
            ),
    ) {
        Text(
            text = mapDeltaToTimeText(delta),
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.labelLargeEmphasized,
            textAlign = TextAlign.Center,
        )
    }
}

/** Row of a segmented group with [count] rows. */
context(registry: PollingFrameNameRegistry)
@Composable
private fun PollingEventItem(
    event: PollingLoopEvent,
    time: String,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
) {
    val typeName = mapPollingFrameTypeToName(event.type)
    val hasDataAndGain = typeName !in Constants.POLLING_FRAME_TYPES_WITHOUT_GAIN_AND_DATA
    val (containerColor, contentColor) = frameColors(event.type)

    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = if (hasDataAndGain) FRAME_ROW_MIN_HEIGHT else FIELD_ROW_MIN_HEIGHT),
        contentPadding = if (hasDataAndGain) FRAME_ROW_PADDING else FIELD_ROW_PADDING,
        colors =
            ListItemDefaults.segmentedColors(
                containerColor = containerColor,
                contentColor = contentColor,
                supportingContentColor = contentColor,
                trailingContentColor = contentColor,
            ),
        supportingContent =
            if (hasDataAndGain) {
                { Text(text = event.data.toHexString(), fontFamily = FontFamily.Monospace) }
            } else {
                null
            },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Text(text = time, style = MaterialTheme.typography.labelLargeEmphasized)
                if (hasDataAndGain) {
                    Text(
                        text =
                            stringResource(
                                R.string.main_frame_type_and_gain,
                                typeName,
                                mapVendorSpecificGainToPowerPercentage(event.vendorSpecificGain),
                            ),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        },
    ) {
        Text(
            text = frameTitle(event),
            style =
                if (hasDataAndGain) {
                    MaterialTheme.typography.titleMediumEmphasized
                } else {
                    MaterialTheme.typography.labelLargeEmphasized
                },
        )
    }
}

/** Row of a segmented group with [count] rows. */
@Composable
private fun CardEmulationEventItem(
    event: CardEmulationEvent,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
) {
    val isError = event.type is Type.InternalErrorReported
    val colorScheme = MaterialTheme.colorScheme
    val contentColor =
        if (isError) colorScheme.onErrorContainer else colorScheme.onSecondaryContainer
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        modifier = modifier.fillMaxWidth().heightIn(min = FIELD_ROW_MIN_HEIGHT),
        contentPadding = FIELD_ROW_PADDING,
        colors =
            ListItemDefaults.segmentedColors(
                containerColor =
                    if (isError) colorScheme.errorContainer else colorScheme.secondaryContainer,
                contentColor = contentColor,
                supportingContentColor = contentColor,
            ),
        supportingContent =
            cardEmulationEventDetails(event.type)?.let { details -> { Text(details) } },
    ) {
        Text(
            text = cardEmulationEventTitle(event.type)?.let { stringResource(it) }.orEmpty(),
            style = MaterialTheme.typography.labelLargeEmphasized,
        )
    }
}

/** Returns null if the event should not be displayed. */
@StringRes
private fun cardEmulationEventTitle(type: Type): Int? =
    when (type) {
        is Type.ObserveModeStateChanged ->
            if (type.isEnabled) R.string.main_observe_mode_on else R.string.main_observe_mode_off
        // Polling loop already has events for the field.
        is Type.RemoteFieldChanged -> null
        is Type.NfcStateChanged ->
            when (type.state) {
                NfcAdapter.STATE_ON -> R.string.event_nfc_on
                NfcAdapter.STATE_TURNING_ON -> R.string.event_nfc_turning_on
                NfcAdapter.STATE_TURNING_OFF -> R.string.event_nfc_turning_off
                else -> R.string.event_nfc_off
            }
        is Type.AidConflictOccurred -> R.string.event_aid_conflict
        is Type.AidNotRouted -> R.string.event_aid_not_routed
        is Type.OffHostAidSelected -> R.string.event_off_host_aid_selected
        is Type.InternalErrorReported ->
            when (type.errorType) {
                CardEmulation.NFC_INTERNAL_ERROR_NFC_CRASH_RESTART ->
                    R.string.event_nfc_crash_restart
                CardEmulation.NFC_INTERNAL_ERROR_NFC_HARDWARE_ERROR ->
                    R.string.event_nfc_hardware_error
                CardEmulation.NFC_INTERNAL_ERROR_COMMAND_TIMEOUT ->
                    R.string.event_nfc_command_timeout
                else -> R.string.event_nfc_internal_error
            }
    }

private fun cardEmulationEventDetails(type: Type): String? =
    when (type) {
        is Type.AidConflictOccurred -> type.aid
        is Type.AidNotRouted -> type.aid
        is Type.OffHostAidSelected -> "${type.aid} · ${type.offHostSecureElement}"
        else -> null
    }

context(registry: PollingFrameNameRegistry)
@Composable
private fun frameTitle(event: PollingLoopEvent): String =
    when (event.type) {
        PollingLoopEvent.ON -> stringResource(R.string.main_frame_field_on)
        PollingLoopEvent.OFF -> stringResource(R.string.main_frame_field_off)
        else ->
            event.name.ifEmpty {
                stringResource(R.string.main_frame_unnamed, mapPollingFrameTypeToName(event.type))
            }
    }

/** Container and content colors for a frame of [type]; field events stay neutral. */
@Composable
private fun frameColors(type: Int): Pair<Color, Color> =
    if (type == PollingLoopEvent.ON || type == PollingLoopEvent.OFF) {
        MaterialTheme.colorScheme.surfaceBright to MaterialTheme.colorScheme.onSurface
    } else {
        tintedContainerColors(mapPollingFrameTypeToNameAndColor(type).second)
    }

/** Row heights below the Material defaults, which leave too much space around the text. */
private val FRAME_ROW_MIN_HEIGHT = 60.dp

private val FIELD_ROW_MIN_HEIGHT = 28.dp

private val FRAME_ROW_PADDING = PaddingValues(horizontal = 16.dp, vertical = 8.dp)

private val FIELD_ROW_PADDING = PaddingValues(horizontal = 16.dp, vertical = 4.dp)

/** Space between field sessions, on top of the gap between rows. */
private val SESSION_GAP = 14.dp

private val PLACEMENT_HINT_MAX_SIZE = 200.dp

/** Time a switch may take before progress is shown, to avoid flicker. */
private val PROGRESS_DELAY = 150.milliseconds
