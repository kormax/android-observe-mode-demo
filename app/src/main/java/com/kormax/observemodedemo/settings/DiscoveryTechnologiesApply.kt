package com.kormax.observemodedemo.settings

import androidx.annotation.StringRes
import com.kormax.observemodedemo.R

/** When the selected discovery technologies replace the device defaults. */
enum class DiscoveryTechnologiesApply(@param:StringRes val label: Int) {
    ALWAYS(R.string.settings_discovery_apply_always),
    OBSERVE_MODE_ON(R.string.settings_discovery_apply_observe_mode_on),
    OBSERVE_MODE_OFF(R.string.settings_discovery_apply_observe_mode_off);

    fun appliesWhen(observeModeEnabled: Boolean) =
        when (this) {
            ALWAYS -> true
            OBSERVE_MODE_ON -> observeModeEnabled
            OBSERVE_MODE_OFF -> !observeModeEnabled
        }
}
