package com.kormax.observemodedemo.ui

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kormax.observemodedemo.R
import com.kormax.observemodedemo.mapDeltaToTimeText
import com.kormax.observemodedemo.scan.ScanInfo
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

private const val MAX_SHOWN_FRAME_NAMES = 3

/** Shows a list of scans. [savedScans] is null while they are loading. */
@Composable
fun ScanHistoryScreen(
    currentScan: ScanInfo?,
    savedScans: List<ScanInfo>?,
    listState: LazyListState,
    onOpenScan: (Instant) -> Unit,
    onShare: (Set<Instant>) -> Unit,
    onDelete: (Set<Instant>) -> Unit,
    onBack: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    // Null unless scans are being selected.
    var selection by remember { mutableStateOf<Set<Instant>?>(null) }
    var deletionCandidates by remember { mutableStateOf(setOf<Instant>()) }
    // The current scan may already be saved too.
    val finishedScans = savedScans.orEmpty().filter { it.startTime != currentScan?.startTime }
    val scans = listOfNotNull(currentScan) + finishedScans

    BackHandler(enabled = selection != null) { selection = null }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            MediumFlexibleTopAppBar(
                title = {
                    Text(
                        selection?.let {
                            pluralStringResource(R.plurals.scan_history_selected, it.size, it.size)
                        } ?: stringResource(R.string.scan_history_title),
                    )
                },
                navigationIcon = {
                    if (selection != null) {
                        IconButton(onClick = { selection = null }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(android.R.string.cancel),
                            )
                        }
                    } else {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.settings_back),
                            )
                        }
                    }
                },
                actions = {
                    val selected = selection
                    if (selected != null) {
                        IconButton(
                            enabled = selected.isNotEmpty(),
                            onClick = { onShare(selected) },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Share,
                                contentDescription = stringResource(R.string.scan_share),
                            )
                        }
                        IconButton(
                            enabled = selected.isNotEmpty(),
                            onClick = { deletionCandidates = selected },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = stringResource(R.string.scan_delete),
                            )
                        }
                    } else {
                        ScanHistoryMenu(
                            enabled = scans.isNotEmpty(),
                            deletableScans = finishedScans,
                            onSelect = { selection = setOf() },
                            onDelete = { deletionCandidates = it },
                        )
                    }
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
            if (scans.isNotEmpty()) {
                ScanList(
                    scans = scans,
                    currentStartTime = currentScan?.startTime,
                    selection = selection,
                    onSelectionChange = { selection = it },
                    listState = listState,
                    onOpenScan = onOpenScan,
                )
            } else if (savedScans != null) {
                Text(
                    text = stringResource(R.string.scan_history_empty),
                    modifier = Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (deletionCandidates.isNotEmpty()) {
        DeleteDialog(
            title =
                pluralStringResource(
                    R.plurals.scan_history_delete_title,
                    deletionCandidates.size,
                    deletionCandidates.size,
                ),
            onConfirm = {
                onDelete(deletionCandidates)
                selection = null
            },
            onDismiss = { deletionCandidates = setOf() },
        )
    }
}

@Composable
private fun ScanHistoryMenu(
    enabled: Boolean,
    deletableScans: List<ScanInfo>,
    onSelect: () -> Unit,
    onDelete: (Set<Instant>) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var deleteExpanded by remember { mutableStateOf(false) }

    Box {
        IconButton(enabled = enabled, onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.scan_more),
            )
        }
        DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShapes()) {
                DropdownMenuItem(
                    onClick = {
                        expanded = false
                        onSelect()
                    },
                    text = { Text(stringResource(R.string.scan_history_select)) },
                    shape = MenuDefaults.leadingItemShape,
                    leadingIcon = { Icon(Icons.Outlined.Check, contentDescription = null) },
                )
                DropdownMenuItem(
                    enabled = deletableScans.isNotEmpty(),
                    onClick = {
                        expanded = false
                        deleteExpanded = true
                    },
                    text = { Text(stringResource(R.string.scan_history_delete)) },
                    shape = MenuDefaults.trailingItemShape,
                    leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                )
            }
        }
        DropdownMenuPopup(
            expanded = deleteExpanded,
            onDismissRequest = { deleteExpanded = false },
        ) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShapes()) {
                MenuDefaults.DropdownMenuGroupLabel { Text(stringResource(R.string.scan_delete)) }
                ScanAge.entries.forEachIndexed { index, age ->
                    val matchingScans =
                        deletableScans
                            .map { it.startTime }
                            .filter { it < age.latestStart() }
                            .toSet()
                    DropdownMenuItem(
                        enabled = matchingScans.isNotEmpty(),
                        onClick = {
                            deleteExpanded = false
                            onDelete(matchingScans)
                        },
                        text = { Text(stringResource(age.label)) },
                        shape =
                            MenuDefaults.itemShape(index = index, count = ScanAge.entries.size)
                                .shape,
                    )
                }
            }
        }
    }
}

private enum class ScanAge(@param:StringRes val label: Int, val days: Long?) {
    ANY(R.string.scan_history_delete_all, null),
    BEFORE_TODAY(R.string.scan_history_delete_before_today, 0),
    OVER_7_DAYS(R.string.scan_history_delete_over_7_days, 7);

    fun latestStart(): Instant {
        if (days == null) return Instant.MAX
        val today = LocalDate.now()
        return today.minusDays(days).atStartOfDay(ZoneId.systemDefault()).toInstant()
    }
}

@Composable
private fun ScanList(
    scans: List<ScanInfo>,
    currentStartTime: Instant?,
    selection: Set<Instant>?,
    onSelectionChange: (Set<Instant>) -> Unit,
    listState: LazyListState,
    onOpenScan: (Instant) -> Unit,
) {
    val scansByDay =
        remember(scans) {
            scans.groupBy { LocalDate.ofInstant(it.startTime, ZoneId.systemDefault()) }
        }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().lazyListScrollbar(listState),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        for ((day, dayScans) in scansByDay) {
            item(key = day.toString()) { SectionTitle(formatDay(dayScans.first().startTime)) }
            itemsIndexed(dayScans, key = { _, scan -> scan.startTime.toEpochMilli() }) { index, scan
                ->
                ScanItem(
                    scan = scan,
                    isCurrent = scan.startTime == currentStartTime,
                    isSelected = selection?.contains(scan.startTime),
                    index = index,
                    count = dayScans.size,
                    onClick = {
                        when {
                            selection == null -> onOpenScan(scan.startTime)
                            scan.startTime in selection ->
                                onSelectionChange(selection - scan.startTime)
                            else -> onSelectionChange(selection + scan.startTime)
                        }
                    },
                    onLongClick = { onSelectionChange(selection.orEmpty() + scan.startTime) },
                    modifier =
                        Modifier.padding(
                            top = if (index == 0) 0.dp else ListItemDefaults.SegmentedGap,
                        ),
                )
            }
        }
    }
}

/** Row of a segmented group with [count] rows. [isSelected] is null unless selecting. */
@Composable
private fun ScanItem(
    scan: ScanInfo,
    isCurrent: Boolean,
    isSelected: Boolean?,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shapes = ListItemDefaults.segmentedShapes(index = index, count = count)
    val colors =
        ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright)
    val time: @Composable () -> Unit = {
        Text(
            text =
                if (isCurrent) stringResource(R.string.scan_current)
                else formatTime(scan.startTime),
            style = MaterialTheme.typography.labelLargeEmphasized,
        )
    }

    if (isSelected == null) {
        SegmentedListItem(
            onClick = onClick,
            onLongClick = onLongClick,
            shapes = shapes,
            modifier = modifier,
            colors = colors,
            supportingContent = { ScanDetails(scan) },
            trailingContent = time,
        ) {
            Text(scanTitle(scan))
        }
    } else {
        SegmentedListItem(
            checked = isSelected,
            onCheckedChange = { onClick() },
            shapes = shapes,
            modifier = modifier,
            colors = colors,
            leadingContent = {
                Checkbox(checked = isSelected, onCheckedChange = null)
            },
            supportingContent = { ScanDetails(scan) },
            trailingContent = time,
        ) {
            Text(scanTitle(scan))
        }
    }
}

@Composable
private fun ScanDetails(scan: ScanInfo) {
    Column {
        if (scan.title != null && scan.readerFrameNames.isNotEmpty()) {
            Text(formatFrameNames(scan.readerFrameNames))
        }
        Text(
            listOf(
                    if (scan.isBackground) stringResource(R.string.scan_background) else "",
                    scan.technologies.joinToString(),
                    mapDeltaToTimeText(scan.durationMicros),
                    pluralStringResource(
                        R.plurals.scan_frame_count,
                        scan.frameCount,
                        scan.frameCount,
                    ),
                )
                .filter { it.isNotEmpty() }
                .joinToString(" · "),
        )
    }
}

/** Returns the title given by the user, or a description of the reader. */
@Composable
internal fun scanTitle(scan: ScanInfo): String =
    scan.title
        ?: formatFrameNames(scan.readerFrameNames).ifEmpty {
            stringResource(R.string.scan_unknown_reader)
        }

@Composable
private fun formatFrameNames(names: List<String>): String {
    val shownNames = names.take(MAX_SHOWN_FRAME_NAMES).joinToString()
    val hiddenCount = names.size - MAX_SHOWN_FRAME_NAMES
    return if (hiddenCount > 0) {
        stringResource(R.string.scan_frame_names_more, shownNames, hiddenCount)
    } else {
        shownNames
    }
}

@Composable
internal fun formatTime(time: Instant): String =
    DateFormat.getTimeFormat(LocalContext.current).format(Date.from(time))

@Composable
private fun formatDay(time: Instant): String =
    DateUtils.getRelativeTimeSpanString(
            time.toEpochMilli(),
            System.currentTimeMillis(),
            DateUtils.DAY_IN_MILLIS,
        )
        .toString()
