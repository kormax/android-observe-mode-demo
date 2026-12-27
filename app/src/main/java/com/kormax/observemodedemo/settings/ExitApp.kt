package com.kormax.observemodedemo.settings

import androidx.annotation.StringRes
import com.kormax.observemodedemo.R

/** App that is opened when background collection stops near a reader. */
enum class ExitApp(@param:StringRes val label: Int, val packageName: String?) {
    NONE(R.string.settings_exit_app_none, null),
    GOOGLE_WALLET(
        R.string.settings_exit_app_google_wallet,
        "com.google.android.apps.walletnfcrel",
    ),
    SAMSUNG_WALLET(R.string.settings_exit_app_samsung_wallet, "com.samsung.android.spay"),
}
