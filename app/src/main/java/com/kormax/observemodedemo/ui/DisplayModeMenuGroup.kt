package com.kormax.observemodedemo.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.kormax.observemodedemo.DisplayMode
import com.kormax.observemodedemo.R

/** Has to be the first of two groups in a menu. */
@Composable
internal fun DisplayModeMenuGroup(
    displayMode: DisplayMode,
    onDisplayModeChange: (DisplayMode) -> Unit,
) {
    val displayModes = DisplayMode.entries
    DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 2)) {
        MenuDefaults.DropdownMenuGroupLabel {
            Text(stringResource(R.string.menu_display_mode))
        }
        displayModes.forEachIndexed { index, mode ->
            SelectableDropdownMenuItem(
                selected = mode == displayMode,
                onClick = {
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
}
