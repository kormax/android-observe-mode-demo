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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.kormax.observemodedemo.DisplayMode
import com.kormax.observemodedemo.R
import com.kormax.observemodedemo.device.DefaultWalletInfo
import com.kormax.observemodedemo.device.NfcInfo
import com.kormax.observemodedemo.device.apiLevelLabel
import com.kormax.observemodedemo.device.findCardEmulationInfo
import com.kormax.observemodedemo.device.findDefaultWalletInfo
import com.kormax.observemodedemo.settings.DiscoveryTechnologiesApply
import com.kormax.observemodedemo.ui.theme.OnWarningContainerDark
import com.kormax.observemodedemo.ui.theme.OnWarningContainerLight
import com.kormax.observemodedemo.ui.theme.WarningContainerDark
import com.kormax.observemodedemo.ui.theme.WarningContainerLight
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
    walletInfo: DefaultWalletInfo?,
    nfcInfo: NfcInfo,
    onOpenDefaultApps: () -> Unit,
    onOpenNfcSettings: () -> Unit,
    onShareDeviceInfo: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val cardEmulation = remember { findCardEmulationInfo(context) }
    val otherWalletIsDefault = walletInfo?.displayName != null && !walletInfo.isThisApp

    Scaffold(
        topBar = {
            TopAppBar(
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.primary,
                    ),
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier.fillMaxSize().padding(innerPadding).verticalScroll(rememberScrollState()),
        ) {
            SectionTitle(stringResource(R.string.settings_section_display))
            DropdownItem(
                title = stringResource(R.string.settings_default_display_mode),
                options = DisplayMode.entries,
                label = DisplayMode::label,
                selected = defaultDisplayMode,
                onSelect = onDefaultDisplayModeChange,
            )
            Divider()
            SectionTitle(stringResource(R.string.settings_section_observe_mode))
            SwitchItem(
                title = stringResource(R.string.settings_observe_mode_on_start),
                description =
                    stringResource(
                        if (observeModeOnStart) R.string.settings_on else R.string.settings_off,
                    ),
                checked = observeModeOnStart,
                onCheckedChange = onObserveModeOnStartChange,
            )
            Divider()
            SectionTitle(stringResource(R.string.settings_section_discovery))
            DiscoveryTechnologiesHeader()
            SubsectionTitle(stringResource(R.string.settings_discovery_listen))
            for (technology in technologies) {
                val enabled = listenTechnologies and technology.flag != 0
                SwitchItem(
                    title = stringResource(technology.title),
                    description = stringResource(technology.description),
                    checked = enabled,
                    onCheckedChange = {
                        onListenTechnologiesChange(listenTechnologies xor technology.flag)
                    },
                )
                val enabledInObserveMode =
                    enabled || !discoveryTechnologiesApply.appliesWhen(observeModeEnabled = true)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                    SwitchWarning(text = technology.enabledWarning, visible = enabledInObserveMode)
                    SwitchWarning(
                        text = technology.disabledWarning,
                        visible =
                            !enabledInObserveMode &&
                                nfcInfo.isExitFramesSupported != false &&
                                (walletInfo == null || otherWalletIsDefault),
                    )
                }
            }
            SubsectionTitle(stringResource(R.string.settings_discovery_extras))
            SwitchItem(
                title = stringResource(R.string.settings_discovery_poll_barcode),
                description = stringResource(R.string.settings_discovery_poll_barcode_description),
                checked = barcodePolling,
                onCheckedChange = onBarcodePollingChange,
            )
            DropdownItem(
                title = stringResource(R.string.settings_discovery_apply),
                options = DiscoveryTechnologiesApply.entries,
                label = DiscoveryTechnologiesApply::label,
                selected = discoveryTechnologiesApply,
                onSelect = onDiscoveryTechnologiesApplyChange,
            )
            Divider()
            SectionTitle(stringResource(R.string.settings_section_wallet))
            DefaultWalletItem(walletInfo = walletInfo, onClick = onOpenDefaultApps)
            if (otherWalletIsDefault) {
                WalletWarning()
            } else if (walletInfo?.isThisApp == true) {
                WarningBlock {
                    Text(
                        text = stringResource(R.string.settings_default_wallet_this_app_warning),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Divider()
            Row(verticalAlignment = Alignment.Bottom) {
                SectionTitle(
                    text = stringResource(R.string.settings_section_device),
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onShareDeviceInfo,
                    modifier = Modifier.padding(end = 4.dp).offset(y = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = stringResource(R.string.settings_device_share),
                    )
                }
            }
            InfoItem(
                title = stringResource(R.string.settings_device_model),
                value = "${Build.MANUFACTURER} ${Build.MODEL}",
            )
            InfoItem(
                title = stringResource(R.string.settings_device_android_version),
                value = Build.VERSION.RELEASE_OR_PREVIEW_DISPLAY,
            )
            InfoItem(
                title = stringResource(R.string.settings_device_api_level),
                value = apiLevelLabel,
            )
            InfoItem(
                title = stringResource(R.string.settings_device_build),
                value = Build.DISPLAY,
            )
            InfoItem(
                title = stringResource(R.string.settings_device_nfc_module),
                value =
                    nfcInfo.module?.let { "${it.packageName}\n${it.versionCode}" }
                        ?: stringResource(R.string.settings_device_nfc_module_missing),
            )
            if (nfcInfo.isNfcEnabled == false && nfcInfo.isObserveModeSupported == null) {
                NfcDisabledNotice(onOpenNfcSettings = onOpenNfcSettings)
            } else {
                InfoItem(
                    title = stringResource(R.string.settings_device_observe_mode),
                    value = supportLabel(nfcInfo.isObserveModeSupported),
                )
                InfoItem(
                    title = stringResource(R.string.settings_device_exit_frames),
                    value = supportLabel(nfcInfo.isExitFramesSupported),
                )
                InfoItem(
                    title = stringResource(R.string.settings_device_annotations),
                    value = supportLabel(nfcInfo.isReaderModeAnnotationSupported),
                )
            }
            InfoItem(
                title = stringResource(R.string.settings_device_card_emulation),
                value =
                    listLabel(
                        R.string.settings_device_card_emulation_iso_dep to cardEmulation.isoDep,
                        R.string.settings_device_card_emulation_nfc_f to cardEmulation.nfcF,
                    ),
            )
            InfoItem(
                title = stringResource(R.string.settings_device_secure_elements),
                value =
                    listLabel(
                        R.string.settings_device_secure_elements_ese to cardEmulation.ese,
                        R.string.settings_device_secure_elements_uicc to cardEmulation.uicc,
                    ),
            )
        }
    }
}

@Composable
private fun NfcDisabledNotice(onOpenNfcSettings: () -> Unit) {
    ListItem(
        headlineContent = {
            Text(
                text = stringResource(R.string.settings_device_nfc_off),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            TextButton(onClick = onOpenNfcSettings) {
                Text(stringResource(R.string.settings_device_nfc_settings))
            }
        },
    )
}

@Composable
private fun InfoItem(title: String, value: String) {
    ListItem(headlineContent = { Text(title) }, supportingContent = { Text(value) })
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
private fun DiscoveryTechnologiesHeader() {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
    ) {
        for (text in
            listOf(
                R.string.settings_discovery_header,
                R.string.settings_discovery_header_frames,
            )) {
            Text(
                text = stringResource(text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SwitchWarning(@StringRes text: Int?, visible: Boolean) {
    if (text == null) return
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        WarningBlock {
            Text(text = stringResource(text), style = MaterialTheme.typography.bodySmall)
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
) {
    var expanded by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(stringResource(label(selected))) },
        trailingContent = {
            Box {
                Icon(imageVector = Icons.Filled.ArrowDropDown, contentDescription = null)
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    for (option in options) {
                        DropdownMenuItem(
                            text = { Text(stringResource(label(option))) },
                            onClick = {
                                onSelect(option)
                                expanded = false
                            },
                        )
                    }
                }
            }
        },
        modifier = Modifier.clickable(role = Role.DropdownList) { expanded = true },
    )
}

@Composable
private fun DefaultWalletItem(walletInfo: DefaultWalletInfo?, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(R.string.settings_default_wallet)) },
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
            Icon(imageVector = Icons.Filled.KeyboardArrowRight, contentDescription = null)
        },
        modifier =
            Modifier.clickable(
                onClickLabel = stringResource(R.string.settings_default_wallet_change),
                onClick = onClick,
            ),
    )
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
private fun WalletWarning() {
    WarningBlock {
        Text(
            text = stringResource(R.string.settings_default_wallet_warning_title),
            style = MaterialTheme.typography.titleSmall,
        )
        for (item in
            listOf(
                R.string.settings_default_wallet_warning_filters,
                R.string.settings_default_wallet_warning_auto_transact,
                R.string.settings_default_wallet_warning_discovery,
            )) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "•", style = MaterialTheme.typography.bodySmall)
                Text(text = stringResource(item), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun WarningBlock(
    modifier: Modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val darkTheme = isSystemInDarkTheme()
    Surface(
        color = if (darkTheme) WarningContainerDark else WarningContainerLight,
        contentColor = if (darkTheme) OnWarningContainerDark else OnWarningContainerLight,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Icon(imageVector = Icons.Rounded.Warning, contentDescription = null)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun SubsectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp),
    )
}

@Composable
private fun SwitchItem(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(description) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier =
            Modifier.toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
    )
}
