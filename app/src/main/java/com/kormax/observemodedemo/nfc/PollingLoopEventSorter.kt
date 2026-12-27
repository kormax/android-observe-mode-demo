package com.kormax.observemodedemo.nfc

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kormax.observemodedemo.PollingLoopEvent
import kotlin.time.Duration.Companion.seconds

/** Timestamp is considered wrapped if it is earlier than the previous one by more than this. */
private val minWrapDecrease = 1.seconds.inWholeNanoseconds

/** Maximum expected delay between detection and delivery of a polling frame. */
private val maxDeliveryDelay = 3.seconds.inWholeNanoseconds

/**
 * Restores the original order of polling loop events.
 *
 * HostEmulationManager may deliver "Expeditable" polling frames (F, U) in front of all of the other
 * frames regardless of the original order. Because of that, we have to re-sort the received events
 * back after the fact.
 *
 * What complicates the task, is that the timestamp value may wrap back due to specifics of internal
 * timer implementation on the NFC controller, and the wrap period depends on the chip. To handle
 * that, we use the arrival time to convert timestamps to detection times, and sort by those.
 */
class PollingLoopEventSorter {
    var events by mutableStateOf(listOf<NfcEvent>())
        private set

    /** Estimated detection time of each event, uses the same clock as [NfcEvent.at]. */
    private val detectionTimes = mutableListOf<Long>()

    /** Difference between the detection time and the timestamp of a polling frame. */
    private var offset: Long? = null
    private var offsetBeforeWrap: Long? = null
    private var lastTimestamp = 0L

    /** Adds frames that were delivered together and updates deltas. */
    fun add(delivery: List<PollingLoopEvent>) {
        if (delivery.isEmpty()) return
        insert(delivery.zip(estimateDetectionTimes(delivery)))
    }

    /** Adds [event] by its arrival time and updates deltas. */
    fun add(event: CardEmulationEvent) = insert(listOf(event to event.at))

    fun clear() {
        events = listOf()
        detectionTimes.clear()
    }

    private fun insert(newEvents: List<Pair<NfcEvent, Long>>) {
        val sorted = events.toMutableList()
        var firstChanged = sorted.size
        for ((event, detectionTime) in newEvents) {
            val index = detectionTimes.indexOfLast { it <= detectionTime } + 1
            sorted.add(index, event)
            detectionTimes.add(index, detectionTime)
            firstChanged = minOf(firstChanged, index)
        }
        var previousLoopIndex =
            (firstChanged - 1 downTo 0).firstOrNull { sorted[it] is PollingLoopEvent }
        for (index in firstChanged..sorted.lastIndex) {
            // Deltas of a polling loop should not depend on other events.
            val isLoopEvent = sorted[index] is PollingLoopEvent
            val previousIndex = if (isLoopEvent) previousLoopIndex else index - 1
            val previousTime =
                detectionTimes.getOrNull(previousIndex ?: -1) ?: detectionTimes[index]
            sorted[index] = sorted[index].withDelta((detectionTimes[index] - previousTime) / 1_000)
            if (isLoopEvent) previousLoopIndex = index
        }
        events = sorted
    }

    private fun estimateDetectionTimes(delivery: List<PollingLoopEvent>): List<Long> {
        // Frames are delivered as soon as the last one of them is detected, so only the last frame
        // has an arrival time that is close to its detection time. Because of that, we use it to
        // calculate the offset for the whole delivery.
        val last = delivery.last()
        var currentOffset = updateOffset(last)

        val times = LongArray(delivery.size)
        times[delivery.lastIndex] = currentOffset + last.timestampNanos
        for (index in delivery.lastIndex - 1 downTo 0) {
            val timestamp = delivery[index].timestampNanos
            if (timestamp - delivery[index + 1].timestampNanos > minWrapDecrease) {
                // The timestamp has wrapped between this frame and the next one, so this frame and
                // all of the previous ones need the offset from before the wrap. If we don't know
                // it, we assume that this frame was detected right at the moment of the wrap.
                val latestOffset = currentOffset - timestamp
                currentOffset = minOf(offsetBeforeWrap ?: latestOffset, latestOffset)
            }
            times[index] = currentOffset + timestamp
        }
        return times.asList()
    }

    private fun updateOffset(last: PollingLoopEvent): Long {
        val previous = offset
        val latest = last.at - last.timestampNanos
        val updated =
            when {
                previous == null -> latest
                lastTimestamp - last.timestampNanos > minWrapDecrease ||
                    latest - previous > maxDeliveryDelay -> {
                    offsetBeforeWrap = previous
                    // Arrival of the previous frames could have been delayed, so we have to make
                    // sure that the new offset does not place new frames in front of them.
                    maxOf(latest, previous + lastTimestamp)
                }
                else -> previous
            }
        offset = updated
        lastTimestamp = last.timestampNanos
        return updated
    }
}
