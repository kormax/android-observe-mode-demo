package com.kormax.observemodedemo.nfc

import android.os.SystemClock
import com.kormax.observemodedemo.nfc.frame.PollingFrameNameRegistry
import org.json.JSONObject

/** Event of a polling loop or card emulation. */
interface NfcEvent {
    /** Arrival time in nanoseconds, uses [SystemClock.elapsedRealtimeNanos]. */
    val at: Long

    /**
     * Time since the previous event in microseconds. Polling loop events ignore card emulation
     * events.
     */
    val delta: Long

    fun withDelta(delta: Long): NfcEvent

    context(registry: PollingFrameNameRegistry)
    fun toJson(): JSONObject
}
