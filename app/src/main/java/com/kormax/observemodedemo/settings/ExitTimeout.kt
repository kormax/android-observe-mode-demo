package com.kormax.observemodedemo.settings

import androidx.annotation.StringRes
import com.kormax.observemodedemo.R
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Time near a reader after which background collection stops. */
enum class ExitTimeout(@param:StringRes val label: Int, val duration: Duration) {
    SECOND_1(R.string.settings_exit_timeout_second_1, 1.seconds),
    SECONDS_2(R.string.settings_exit_timeout_seconds_2, 2.seconds),
    SECONDS_3(R.string.settings_exit_timeout_seconds_3, 3.seconds),
    SECONDS_5(R.string.settings_exit_timeout_seconds_5, 5.seconds),
    NEVER(R.string.settings_exit_timeout_never, Duration.INFINITE),
}
