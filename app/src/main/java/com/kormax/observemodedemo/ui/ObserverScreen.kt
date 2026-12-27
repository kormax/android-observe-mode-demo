package com.kormax.observemodedemo.ui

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
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Settings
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kormax.observemodedemo.DisplayMode
import com.kormax.observemodedemo.Loop
import com.kormax.observemodedemo.PollingLoopEvent
import com.kormax.observemodedemo.R
import com.kormax.observemodedemo.device.findDeviceSchematic
import com.kormax.observemodedemo.nfc.NfcEvent
import com.kormax.observemodedemo.nfc.frame.PollingFrameNameRegistry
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
    onOpenScanHistory: () -> Unit,
    onClear: () -> Unit,
    onToggleObserveMode: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(stringResource(R.string.main_title)) },
                actions = {
                    IconButton(enabled = loopEvents.isNotEmpty(), onClick = onClear) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.main_clear),
                        )
                    }
                    IconButton(onClick = onOpenScanHistory) {
                        Icon(
                            painter = painterResource(R.drawable.ic_history),
                            contentDescription = stringResource(R.string.scan_history_title),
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
                    DisplayMode.HISTORY -> loopEvents.any(::isDisplayed)
                }
            when {
                errors.isNotEmpty() -> ErrorList(errors)
                !hasContent ->
                    EmptyState(
                        observing = observeModeEnabled,
                        framesReceived = loopEvents.any { it is PollingLoopEvent },
                    )
                else -> PollingEventList(displayMode, currentLoop, loopEvents, listState)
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

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Outlined.Settings,
                contentDescription = stringResource(R.string.menu_content_description),
            )
        }
        DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
            DisplayModeMenuGroup(
                displayMode = displayMode,
                onDisplayModeChange = {
                    expanded = false
                    onDisplayModeChange(it)
                },
            )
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

private val PLACEMENT_HINT_MAX_SIZE = 200.dp

/** Time a switch may take before progress is shown, to avoid flicker. */
private val PROGRESS_DELAY = 150.milliseconds
