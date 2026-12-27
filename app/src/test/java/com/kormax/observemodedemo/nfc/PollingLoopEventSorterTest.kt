package com.kormax.observemodedemo.nfc

import com.kormax.observemodedemo.PollingLoopEvent
import com.kormax.observemodedemo.nfc.CardEmulationEvent.Type
import org.junit.Assert.assertEquals
import org.junit.Test

class PollingLoopEventSorterTest {
    private val sorter = PollingLoopEventSorter()

    @Test
    fun restoresOrderAfterManyExpeditedFrames() {
        for (time in 20L..50L) deliver(time, at = time)
        deliver(10, 51, at = 51)

        assertEquals(listOf(10L) + (20L..51L), timestamps())
    }

    @Test
    fun placesNewFrameLastWhenTimestampWrapsDuringPause() {
        deliver(5_000, at = 5_000)
        deliver(4_000, at = 20_000)

        assertEquals(listOf(5_000L, 4_000L), timestamps())
        assertEquals(15_000_000L, sorter.events.last().delta)
    }

    @Test
    fun restoresOrderWhenTimestampWrapsInsideDelivery() {
        deliver(9_500, at = 9_500)
        deliver(100, at = 10_100)
        deliver(9_000, 9_800, 200, at = 10_200)

        assertEquals(
            listOf(9_000L, 9_500L, 9_800L, 100L, 200L),
            timestamps(),
        )
    }

    @Test
    fun placesCardEmulationEventWithoutChangingDeltasOfPollingLoop() {
        deliver(100, at = 100)
        sorter.add(CardEmulationEvent(Type.ObserveModeStateChanged(false), at = 130 * 1_000_000))
        deliver(120, 150, at = 150)

        assertEquals(listOf(0L, 20_000L, 10_000L, 30_000L), sorter.events.map { it.delta })
        assertEquals(2, sorter.events.indexOfFirst { it is CardEmulationEvent })
    }

    private fun timestamps() =
        sorter.events.filterIsInstance<PollingLoopEvent>().map { it.timestamp / 1_000 }

    /** Timestamps and arrival time are in milliseconds. */
    private fun deliver(vararg timestamps: Long, at: Long) =
        sorter.add(
            timestamps.map {
                PollingLoopEvent(
                    it * 1_000,
                    PollingLoopEvent.A,
                    byteArrayOf(),
                    -1,
                    at = at * 1_000_000,
                )
            },
        )
}
