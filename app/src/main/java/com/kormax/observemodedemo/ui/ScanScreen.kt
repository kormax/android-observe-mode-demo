package com.kormax.observemodedemo.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.kormax.observemodedemo.DisplayMode
import com.kormax.observemodedemo.Loop
import com.kormax.observemodedemo.R
import com.kormax.observemodedemo.findLastPollingLoop
import com.kormax.observemodedemo.nfc.frame.PollingFrameNameRegistry
import com.kormax.observemodedemo.scan.Scan
import com.kormax.observemodedemo.scan.ScanInfo
import com.kormax.observemodedemo.scan.buildScanInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Shows the polling frames of [scan]. [savedScan] is null while it is not finished. */
context(registry: PollingFrameNameRegistry)
@Composable
fun ScanScreen(
    scan: Scan,
    savedScan: ScanInfo?,
    displayMode: DisplayMode,
    onDisplayModeChange: (DisplayMode) -> Unit,
    onShare: () -> Unit,
    onRename: (String?) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val scanInfo = savedScan ?: remember(scan) { buildScanInfo(scan) }
    var renameDialogOpen by remember { mutableStateOf(false) }
    var deleteDialogOpen by remember { mutableStateOf(false) }
    val loop by
        produceState<List<Loop>?>(null, scan) {
            value = withContext(Dispatchers.Default) { findLastPollingLoop(scan.events) }
        }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            MediumFlexibleTopAppBar(
                title = {
                    Text(scanTitle(scanInfo), maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                },
                subtitle = {
                    Text(
                        if (savedScan == null) {
                            stringResource(R.string.scan_current)
                        } else {
                            formatDateTime(savedScan)
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onShare) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = stringResource(R.string.scan_share),
                        )
                    }
                    ScanMenu(
                        displayMode = displayMode,
                        onDisplayModeChange = onDisplayModeChange,
                        isEditable = savedScan != null,
                        onRename = { renameDialogOpen = true },
                        onDelete = { deleteDialogOpen = true },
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
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (displayMode == DisplayMode.LOOP && loop?.isEmpty() == true) {
                Text(
                    text = stringResource(R.string.scan_no_loop),
                    modifier = Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                PollingEventList(displayMode, loop.orEmpty(), scan.events, rememberLazyListState())
            }
        }
    }

    if (renameDialogOpen) {
        RenameDialog(
            scan = scanInfo,
            onRename = onRename,
            onDismiss = { renameDialogOpen = false },
        )
    }
    if (deleteDialogOpen) {
        DeleteDialog(
            title = stringResource(R.string.scan_delete_title),
            onConfirm = onDelete,
            onDismiss = { deleteDialogOpen = false },
        )
    }
}

@Composable
private fun ScanMenu(
    displayMode: DisplayMode,
    onDisplayModeChange: (DisplayMode) -> Unit,
    isEditable: Boolean,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.scan_more),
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
                    enabled = isEditable,
                    onClick = {
                        expanded = false
                        onRename()
                    },
                    text = { Text(stringResource(R.string.scan_rename)) },
                    shape = MenuDefaults.leadingItemShape,
                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                )
                DropdownMenuItem(
                    enabled = isEditable,
                    onClick = {
                        expanded = false
                        onDelete()
                    },
                    text = { Text(stringResource(R.string.scan_delete)) },
                    shape = MenuDefaults.trailingItemShape,
                    leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                )
            }
        }
    }
}

/** Passes null to [onRename] if the title is left empty. */
@Composable
private fun RenameDialog(scan: ScanInfo, onRename: (String?) -> Unit, onDismiss: () -> Unit) {
    val title = rememberTextFieldState(scan.title.orEmpty())
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.scan_rename)) },
        text = {
            OutlinedTextField(
                state = title,
                modifier = Modifier.focusRequester(focusRequester),
                placeholder = { Text(scanTitle(scan.copy(title = null)), maxLines = 1) },
                lineLimits = TextFieldLineLimits.SingleLine,
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onRename(title.text.trim().toString().ifEmpty { null })
                },
            ) {
                Text(stringResource(R.string.scan_rename_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@Composable
private fun formatDateTime(scan: ScanInfo): String =
    DateUtils.formatDateTime(
        LocalContext.current,
        scan.startTime.toEpochMilli(),
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME,
    )
