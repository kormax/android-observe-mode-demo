package com.kormax.observemodedemo.settings

import androidx.annotation.StringRes
import com.kormax.observemodedemo.R
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Inactivity after which the next polling frame starts a new scan. */
enum class ScanTimeout(@param:StringRes val label: Int, val duration: Duration) {
    SECONDS_5(R.string.settings_scan_timeout_seconds_5, 5.seconds),
    SECONDS_10(R.string.settings_scan_timeout_seconds_10, 10.seconds),
    SECONDS_30(R.string.settings_scan_timeout_seconds_30, 30.seconds),
    MINUTE_1(R.string.settings_scan_timeout_minute_1, 1.minutes),
    MINUTES_5(R.string.settings_scan_timeout_minutes_5, 5.minutes),
    NEVER(R.string.settings_scan_timeout_never, Duration.INFINITE),
}
