package com.kormax.observemodedemo.nfc

import com.kormax.observemodedemo.PollingLoopEvent
import com.kormax.observemodedemo.findPollingLoop
import kotlin.time.Duration.Companion.seconds

/** Detects when a reader matches one of [profiles]. */
class PollingProfileMatcher(private val profiles: Set<PollingProfile>) {
    private val sorter = PollingLoopEventSorter()
    private val uniqueEvents = mutableMapOf<Pair<Int, String>, PollingLoopEvent>()
    private var frameCount = 0
    private var firstMatchAt: Long? = null

    /** Adds frames of the reader. Returns true if it matches and its polling loop is collected. */
    fun add(delivery: List<PollingLoopEvent>): Boolean {
        val last = delivery.lastOrNull() ?: return false
        if (sorter.events.size > MAX_EVENTS) sorter.clear()
        sorter.add(delivery)
        frameCount += delivery.count { !it.isFieldEvent }
        delivery.forEach { uniqueEvents.putIfAbsent(it.type to it.data.toHexString(), it) }
        if (profiles.none { it.matches(uniqueEvents.values) }) {
            firstMatchAt = null
            return false
        }
        val matchedAt = firstMatchAt ?: last.at.also { firstMatchAt = it }
        // Polling loops of some readers never repeat exactly.
        if (last.at - matchedAt > MAX_LOOP_WAIT) return true
        if (frameCount < MIN_FRAMES) return false
        // HostEmulationManager may deliver F and U frames before the other ones of the same loop.
        val hasOtherFrames = delivery.any {
            it.type != PollingLoopEvent.F && it.type != PollingLoopEvent.UNKNOWN
        }
        return hasOtherFrames && findPollingLoop(sorter.events).isNotEmpty()
    }

    private companion object {
        /** Two polling loops with A, B, F and U frames. */
        const val MIN_FRAMES = 8
        const val MAX_EVENTS = 500
        val MAX_LOOP_WAIT = 3.seconds.inWholeNanoseconds
    }
}
