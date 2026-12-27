package com.kormax.observemodedemo.ui

import android.nfc.NfcAdapter.FLAG_LISTEN_NFC_PASSIVE_A
import android.nfc.NfcAdapter.FLAG_LISTEN_NFC_PASSIVE_B
import android.nfc.NfcAdapter.FLAG_LISTEN_NFC_PASSIVE_F
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kormax.observemodedemo.DisplayMode
import com.kormax.observemodedemo.R
import com.kormax.observemodedemo.device.CardEmulationInfo
import com.kormax.observemodedemo.device.DefaultWalletInfo
import com.kormax.observemodedemo.device.NfcInfo
import com.kormax.observemodedemo.device.apiLevelLabel
import com.kormax.observemodedemo.device.findCardEmulationInfo
import com.kormax.observemodedemo.device.findDefaultWalletInfo
import com.kormax.observemodedemo.nfc.PollingProfile
import com.kormax.observemodedemo.settings.AppSettings
import com.kormax.observemodedemo.settings.DiscoveryTechnologiesApply
import com.kormax.observemodedemo.settings.ExitApp
import com.kormax.observemodedemo.settings.ExitTimeout
import com.kormax.observemodedemo.settings.ScanTimeout
import com.kormax.observemodedemo.ui.theme.Warning
import com.kormax.observemodedemo.ui.theme.tintedContainerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class ListenTechnology(
    val flag: Int,
    @param:StringRes val title: Int,
    @param:StringRes val description: Int,
    @param:StringRes val enabledWarning: Int? = null,
    @param:StringRes val disabledWarning: Int? = null,
)

private val technologies =
    listOf(
        ListenTechnology(
            flag = FLAG_LISTEN_NFC_PASSIVE_A,
            title = R.string.settings_discovery_listen_a,
            description = R.string.settings_discovery_listen_a_description,
            disabledWarning = R.string.settings_discovery_listen_a_warning,
        ),
        ListenTechnology(
            flag = FLAG_LISTEN_NFC_PASSIVE_B,
            title = R.string.settings_discovery_listen_b,
            description = R.string.settings_discovery_listen_b_description,
        ),
        ListenTechnology(
            flag = FLAG_LISTEN_NFC_PASSIVE_F,
            title = R.string.settings_discovery_listen_f,
            description = R.string.settings_discovery_listen_f_description,
            enabledWarning = R.string.settings_discovery_listen_f_warning,
        ),
    )

@Composable
fun SettingsScreen(
    listenTechnologies: Int,
    onListenTechnologiesChange: (Int) -> Unit,
    barcodePolling: Boolean,
    onBarcodePollingChange: (Boolean) -> Unit,
    discoveryTechnologiesApply: DiscoveryTechnologiesApply,
    onDiscoveryTechnologiesApplyChange: (DiscoveryTechnologiesApply) -> Unit,
    observeModeOnStart: Boolean,
    onObserveModeOnStartChange: (Boolean) -> Unit,
    defaultDisplayMode: DisplayMode,
    onDefaultDisplayModeChange: (DisplayMode) -> Unit,
    scanTimeout: ScanTimeout,
    onScanTimeoutChange: (ScanTimeout) -> Unit,
    saveInBackground: Boolean,
    onSaveInBackgroundChange: (Boolean) -> Unit,
    exitProfiles: Set<PollingProfile>,
    onExitProfilesChange: (Set<PollingProfile>) -> Unit,
    exitTimeout: ExitTimeout,
    onExitTimeoutChange: (ExitTimeout) -> Unit,
    exitApp: ExitApp,
    onExitAppChange: (ExitApp) -> Unit,
    notifyInBackground: Boolean,
    onNotifyInBackgroundChange: (Boolean) -> Unit,
    walletInfo: DefaultWalletInfo?,
    nfcInfo: NfcInfo,
    onOpenDefaultApps: () -> Unit,
    onOpenNfcSettings: () -> Unit,
    onShareDeviceInfo: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val cardEmulation = remember { findCardEmulationInfo(context) }
    val exitApps = remember {
        ExitApp.entries.filter { app ->
            app.packageName == null ||
                context.packageManager.getLaunchIntentForPackage(app.packageName) != null
        }
    }
    val otherWalletIsDefault = walletInfo?.displayName != null && !walletInfo.isThisApp

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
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
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            SectionTitle(stringResource(R.string.settings_section_display))
            SettingsGroup {
                item { shapes ->
                    DropdownItem(
                        title = stringResource(R.string.settings_default_display_mode),
                        options = DisplayMode.entries,
                        label = DisplayMode::label,
                        selected = defaultDisplayMode,
                        onSelect = onDefaultDisplayModeChange,
                        shapes = shapes,
                    )
                }
            }
            SectionTitle(stringResource(R.string.scan_history_title))
            SectionDescription(R.string.settings_scan_timeout_description)
            Spacer(Modifier.height(8.dp))
            SettingsGroup {
                item { shapes ->
                    DropdownItem(
                        title = stringResource(R.string.settings_scan_timeout),
                        options = ScanTimeout.entries,
                        label = ScanTimeout::label,
                        selected = scanTimeout,
                        onSelect = onScanTimeoutChange,
                        shapes = shapes,
                    )
                }
            }
            SectionTitle(stringResource(R.string.settings_section_observe_mode))
            SettingsGroup {
                item { shapes ->
                    SwitchItem(
                        title = stringResource(R.string.settings_observe_mode_on_start),
                        description =
                            stringResource(
                                if (observeModeOnStart) R.string.settings_on
                                else R.string.settings_off,
                            ),
                        checked = observeModeOnStart,
                        onCheckedChange = onObserveModeOnStartChange,
                        shapes = shapes,
                    )
                }
            }
            SectionTitle(stringResource(R.string.settings_section_discovery))
            SectionDescription(
                R.string.settings_discovery_header,
                R.string.settings_discovery_header_frames,
            )
            Spacer(Modifier.height(8.dp))
            SettingsGroup {
                item { shapes ->
                    LabelItem(stringResource(R.string.settings_discovery_listen), shapes)
                }
                for (technology in technologies) {
                    val enabled = listenTechnologies and technology.flag != 0
                    val enabledInObserveMode =
                        enabled ||
                            !discoveryTechnologiesApply.appliesWhen(observeModeEnabled = true)
                    item { shapes ->
                        SwitchItem(
                            title = stringResource(technology.title),
                            description = stringResource(technology.description),
                            checked = enabled,
                            onCheckedChange = {
                                onListenTechnologiesChange(listenTechnologies xor technology.flag)
                            },
                            shapes = shapes,
                        )
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                        technology.enabledWarning?.let { text ->
                            item(visible = enabledInObserveMode) { shapes ->
                                WarningItem(shapes) { Text(stringResource(text)) }
                            }
                        }
                        technology.disabledWarning?.let { text ->
                            item(
                                visible =
                                    !enabledInObserveMode &&
                                        nfcInfo.isExitFramesSupported != false &&
                                        (walletInfo == null || otherWalletIsDefault),
                            ) { shapes ->
                                WarningItem(shapes) { Text(stringResource(text)) }
                            }
                        }
                    }
                }
                item { shapes ->
                    LabelItem(stringResource(R.string.settings_discovery_extras), shapes)
                }
                item { shapes ->
                    SwitchItem(
                        title = stringResource(R.string.settings_discovery_poll_barcode),
                        description =
                            stringResource(R.string.settings_discovery_poll_barcode_description),
                        checked = barcodePolling,
                        onCheckedChange = onBarcodePollingChange,
                        shapes = shapes,
                    )
                }
                item { shapes ->
                    DropdownItem(
                        title = stringResource(R.string.settings_discovery_apply),
                        options = DiscoveryTechnologiesApply.entries,
                        label = DiscoveryTechnologiesApply::label,
                        selected = discoveryTechnologiesApply,
                        onSelect = onDiscoveryTechnologiesApplyChange,
                        shapes = shapes,
                    )
                }
            }
            SectionTitle(stringResource(R.string.settings_section_wallet))
            SettingsGroup {
                item { shapes ->
                    DefaultWalletItem(
                        walletInfo = walletInfo,
                        onClick = onOpenDefaultApps,
                        shapes = shapes,
                    )
                }
                item(visible = otherWalletIsDefault) { shapes ->
                    WarningListItem(
                        title = R.string.settings_default_wallet_warning_title,
                        items =
                            listOf(
                                R.string.settings_default_wallet_warning_filters,
                                R.string.settings_default_wallet_warning_auto_transact,
                                R.string.settings_default_wallet_warning_discovery,
                            ),
                        shapes = shapes,
                    )
                }
                item(visible = walletInfo?.isThisApp == true) { shapes ->
                    WarningItem(shapes) {
                        Text(stringResource(R.string.settings_default_wallet_this_app_warning))
                    }
                }
            }
            if (AppSettings.IS_BACKGROUND_SCANNING_SUPPORTED) {
                SectionTitle(stringResource(R.string.settings_section_background))
                val canCollect = walletInfo?.isThisApp == true
                val isCollecting = canCollect && saveInBackground
                SettingsGroup {
                    item { shapes ->
                        SwitchItem(
                            title = stringResource(R.string.settings_background_save),
                            description =
                                stringResource(
                                    if (canCollect) R.string.settings_background_save_description
                                    else R.string.settings_background_save_unavailable,
                                ),
                            checked = isCollecting,
                            onCheckedChange = onSaveInBackgroundChange,
                            shapes = shapes,
                            enabled = canCollect,
                        )
                    }
                    item(visible = isCollecting) { shapes ->
                        MultiSelectItem(
                            title = stringResource(R.string.settings_exit_profiles),
                            options = PollingProfile.entries,
                            label = PollingProfile::label,
                            selected = exitProfiles,
                            emptyLabel = R.string.settings_exit_profiles_none,
                            onSelectedChange = onExitProfilesChange,
                            shapes = shapes,
                        )
                    }
                    item(visible = isCollecting) { shapes ->
                        DropdownItem(
                            title = stringResource(R.string.settings_exit_timeout),
                            options = ExitTimeout.entries,
                            label = ExitTimeout::label,
                            selected = exitTimeout,
                            onSelect = onExitTimeoutChange,
                            shapes = shapes,
                        )
                    }
                    item(
                        visible =
                            isCollecting &&
                                (exitProfiles.isNotEmpty() || exitTimeout != ExitTimeout.NEVER),
                    ) { shapes ->
                        DropdownItem(
                            title = stringResource(R.string.settings_exit_app),
                            options = exitApps,
                            label = ExitApp::label,
                            selected = exitApp,
                            onSelect = onExitAppChange,
                            shapes = shapes,
                        )
                    }
                    item(visible = isCollecting) { shapes ->
                        SwitchItem(
                            title = stringResource(R.string.settings_background_notification),
                            description =
                                stringResource(
                                    R.string.settings_background_notification_description,
                                ),
                            checked = notifyInBackground,
                            onCheckedChange = onNotifyInBackgroundChange,
                            shapes = shapes,
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                SectionTitle(
                    text = stringResource(R.string.settings_section_device),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onShareDeviceInfo, modifier = Modifier.offset(y = 6.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = stringResource(R.string.settings_device_share),
                    )
                }
            }
            DeviceInfoGroup(
                nfcInfo = nfcInfo,
                cardEmulation = cardEmulation,
                onOpenNfcSettings = onOpenNfcSettings,
            )
        }
    }
}

private class SettingsGroupItem(
    val visible: Boolean,
    val content: @Composable (ListItemShapes) -> Unit,
)

private class SettingsGroupScope {
    val items = mutableListOf<SettingsGroupItem>()

    /** Adds a row that has to use the shapes passed to [content]. */
    fun item(visible: Boolean = true, content: @Composable (ListItemShapes) -> Unit) {
        items += SettingsGroupItem(visible, content)
    }
}

/** Shows the items added by [content] as one segmented group. */
@Composable
private fun SettingsGroup(content: SettingsGroupScope.() -> Unit) {
    val items = SettingsGroupScope().apply(content).items
    val count = items.count { it.visible }
    Column {
        items.forEachIndexed { position, item ->
            val index = items.take(position).count { it.visible }
            AnimatedVisibility(
                visible = item.visible,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                val gap = if (index == 0) 0.dp else ListItemDefaults.SegmentedGap
                Box(modifier = Modifier.padding(top = gap)) {
                    // An item that is being hidden is not included in the count.
                    val shapeIndex = index.coerceAtMost(count - 1)
                    item.content(ListItemDefaults.segmentedShapes(shapeIndex, count))
                }
            }
        }
    }
}

@Composable
private fun itemColors() =
    ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceBright,
        disabledContainerColor = MaterialTheme.colorScheme.surfaceBright,
        selectedContainerColor = MaterialTheme.colorScheme.surfaceBright,
        selectedContentColor = MaterialTheme.colorScheme.onSurface,
        selectedSupportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

@Composable
private fun DeviceInfoGroup(
    nfcInfo: NfcInfo,
    cardEmulation: CardEmulationInfo,
    onOpenNfcSettings: () -> Unit,
) {
    val capabilities =
        if (nfcInfo.isNfcEnabled == false && nfcInfo.isObserveModeSupported == null) {
            null
        } else {
            listOf(
                R.string.settings_device_observe_mode to
                    supportLabel(nfcInfo.isObserveModeSupported),
                R.string.settings_device_exit_frames to supportLabel(nfcInfo.isExitFramesSupported),
                R.string.settings_device_annotations to
                    supportLabel(nfcInfo.isReaderModeAnnotationSupported),
            )
        }
    val general =
        listOf(
            R.string.settings_device_model to "${Build.MANUFACTURER} ${Build.MODEL}",
            R.string.settings_device_android_version to Build.VERSION.RELEASE_OR_PREVIEW_DISPLAY,
            R.string.settings_device_api_level to apiLevelLabel,
            R.string.settings_device_build to Build.DISPLAY,
            R.string.settings_device_nfc_module to
                (nfcInfo.module?.let { "${it.packageName}\n${it.versionCode}" }
                    ?: stringResource(R.string.settings_device_nfc_module_missing)),
        )
    val hardware =
        listOf(
            R.string.settings_device_card_emulation to
                listLabel(
                    R.string.settings_device_card_emulation_iso_dep to cardEmulation.isoDep,
                    R.string.settings_device_card_emulation_nfc_f to cardEmulation.nfcF,
                ),
            R.string.settings_device_secure_elements to
                listLabel(
                    R.string.settings_device_secure_elements_ese to cardEmulation.ese,
                    R.string.settings_device_secure_elements_uicc to cardEmulation.uicc,
                ),
        )
    SettingsGroup {
        infoItems(general)
        if (capabilities == null) {
            item { shapes -> NfcDisabledNotice(onOpenNfcSettings, shapes) }
        } else {
            infoItems(capabilities)
        }
        infoItems(hardware)
    }
}

private fun SettingsGroupScope.infoItems(items: List<Pair<Int, String>>) {
    for ((title, value) in items) {
        item { shapes -> InfoItem(title = stringResource(title), value = value, shapes = shapes) }
    }
}

@Composable
private fun NfcDisabledNotice(onOpenNfcSettings: () -> Unit, shapes: ListItemShapes) {
    SegmentedListItem(
        shapes = shapes,
        colors = itemColors(),
        trailingContent = {
            TextButton(onClick = onOpenNfcSettings) {
                Text(stringResource(R.string.settings_device_nfc_settings))
            }
        },
    ) {
        Text(
            text = stringResource(R.string.settings_device_nfc_off),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun InfoItem(title: String, value: String, shapes: ListItemShapes) {
    SegmentedListItem(
        shapes = shapes,
        colors = itemColors(),
        supportingContent = { Text(value) },
    ) {
        Text(title)
    }
}

/** Returns the labels of the present items, or a label for none. */
@Composable
private fun listLabel(vararg items: Pair<Int, Boolean>): String {
    val labels = items.filter { (_, isPresent) -> isPresent }.map { stringResource(it.first) }
    return labels.joinToString().ifEmpty { stringResource(R.string.settings_device_none) }
}

@Composable
private fun supportLabel(supported: Boolean?) =
    stringResource(
        when (supported) {
            true -> R.string.settings_device_supported
            false -> R.string.settings_device_not_supported
            null -> R.string.settings_device_unknown
        },
    )

/** Returns the default wallet, looked up again on every resume, or null until it is known. */
@Composable
fun rememberDefaultWalletInfo(): DefaultWalletInfo? {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var walletInfo by remember { mutableStateOf<DefaultWalletInfo?>(null) }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            walletInfo = withContext(Dispatchers.IO) { findDefaultWalletInfo(context) }
        }
    }
    return walletInfo
}

@Composable
private fun SectionDescription(@StringRes vararg texts: Int) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        for (text in texts) {
            Text(
                text = stringResource(text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun <T> DropdownItem(
    title: String,
    options: List<T>,
    label: (T) -> Int,
    selected: T,
    onSelect: (T) -> Unit,
    shapes: ListItemShapes,
) {
    var expanded by remember { mutableStateOf(false) }
    SegmentedListItem(
        onClick = { expanded = true },
        shapes = shapes,
        modifier = Modifier.semantics { role = Role.DropdownList },
        colors = itemColors(),
        supportingContent = { Text(stringResource(label(selected))) },
        trailingContent = {
            Box {
                Icon(imageVector = Icons.Filled.ArrowDropDown, contentDescription = null)
                DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShapes()) {
                        options.forEachIndexed { index, option ->
                            SelectableDropdownMenuItem(
                                selected = option == selected,
                                onClick = {
                                    onSelect(option)
                                    expanded = false
                                },
                                text = { Text(stringResource(label(option))) },
                                shapes =
                                    MenuDefaults.itemShape(index = index, count = options.size),
                                selectedLeadingIcon = {
                                    Icon(Icons.Outlined.Check, contentDescription = null)
                                },
                            )
                        }
                    }
                }
            }
        },
    ) {
        Text(title)
    }
}

@Composable
private fun <T> MultiSelectItem(
    title: String,
    options: List<T>,
    label: (T) -> Int,
    selected: Set<T>,
    @StringRes emptyLabel: Int,
    onSelectedChange: (Set<T>) -> Unit,
    shapes: ListItemShapes,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabels = options.filter { it in selected }.map { stringResource(label(it)) }
    SegmentedListItem(
        onClick = { expanded = true },
        shapes = shapes,
        modifier = Modifier.semantics { role = Role.DropdownList },
        colors = itemColors(),
        supportingContent = {
            Text(selectedLabels.joinToString().ifEmpty { stringResource(emptyLabel) })
        },
        trailingContent = {
            Box {
                Icon(imageVector = Icons.Filled.ArrowDropDown, contentDescription = null)
                DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShapes()) {
                        options.forEachIndexed { index, option ->
                            val isSelected = option in selected
                            SelectableDropdownMenuItem(
                                selected = isSelected,
                                onClick = {
                                    onSelectedChange(
                                        if (isSelected) selected - option else selected + option,
                                    )
                                },
                                text = { Text(stringResource(label(option))) },
                                shapes =
                                    MenuDefaults.itemShape(index = index, count = options.size),
                                selectedLeadingIcon = {
                                    Icon(Icons.Outlined.Check, contentDescription = null)
                                },
                            )
                        }
                    }
                }
            }
        },
    ) {
        Text(title)
    }
}

@Composable
private fun DefaultWalletItem(
    walletInfo: DefaultWalletInfo?,
    onClick: () -> Unit,
    shapes: ListItemShapes,
) {
    val changeLabel = stringResource(R.string.settings_default_wallet_change)
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        modifier =
            Modifier.semantics {
                onClick(label = changeLabel) {
                    onClick()
                    true
                }
            },
        colors = itemColors(),
        supportingContent = {
            if (walletInfo == null) {
                Text(
                    text = "",
                    modifier = Modifier.width(120.dp).skeleton(RoundedCornerShape(4.dp)),
                )
            } else {
                Text(
                    when {
                        walletInfo.isThisApp ->
                            stringResource(R.string.settings_default_wallet_this_app)
                        else ->
                            walletInfo.displayName
                                ?: stringResource(R.string.settings_default_wallet_unknown)
                    },
                )
            }
        },
        leadingContent = {
            Box(modifier = Modifier.size(40.dp)) {
                val icon = walletInfo?.icon
                if (walletInfo == null) {
                    Box(modifier = Modifier.fillMaxSize().skeleton(CircleShape))
                } else if (icon != null) {
                    Image(
                        bitmap = icon,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        },
        trailingContent = {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
            )
        },
    ) {
        Text(stringResource(R.string.settings_default_wallet))
    }
}

/** Draws a pulsing placeholder in place of content that is still loading. */
@Composable
private fun Modifier.skeleton(shape: Shape): Modifier {
    val alpha by
        rememberInfiniteTransition()
            .animateFloat(
                initialValue = 0.08f,
                targetValue = 0.2f,
                animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
            )
    return background(MaterialTheme.colorScheme.onSurface.copy(alpha = alpha), shape)
}

@Composable
private fun WarningListItem(@StringRes title: Int, items: List<Int>, shapes: ListItemShapes) {
    WarningItem(shapes) {
        Text(text = stringResource(title), style = MaterialTheme.typography.titleSmall)
        for (item in items) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("•")
                Text(stringResource(item))
            }
        }
    }
}

@Composable
private fun WarningItem(shapes: ListItemShapes, content: @Composable ColumnScope.() -> Unit) {
    val (containerColor, contentColor) = tintedContainerColors(Warning)
    SegmentedListItem(
        shapes = shapes,
        colors =
            ListItemDefaults.segmentedColors(
                containerColor = containerColor,
                contentColor = contentColor,
                leadingContentColor = contentColor,
            ),
        leadingContent = { Icon(imageVector = Icons.Rounded.Warning, contentDescription = null) },
    ) {
        ProvideTextStyle(MaterialTheme.typography.bodySmall) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
        }
    }
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 8.dp),
    )
}

/** Names the rows below it. */
@Composable
private fun LabelItem(text: String, shapes: ListItemShapes) {
    SegmentedListItem(
        shapes = shapes,
        modifier = Modifier.heightIn(min = LABEL_ITEM_MIN_HEIGHT),
        colors = itemColors(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SwitchItem(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    shapes: ListItemShapes,
    enabled: Boolean = true,
) {
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        shapes = shapes.copy(selectedShape = shapes.shape),
        modifier = Modifier.semantics { role = Role.Switch },
        colors = itemColors(),
        supportingContent = { Text(description) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
    ) {
        Text(title)
    }
}

/** Replaces the default minimum height, which is taller than a label needs. */
private val LABEL_ITEM_MIN_HEIGHT = 36.dp
