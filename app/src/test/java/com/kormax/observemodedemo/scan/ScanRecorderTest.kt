package com.kormax.observemodedemo.scan

import com.kormax.observemodedemo.PollingLoopEvent
import com.kormax.observemodedemo.nfc.CardEmulationEvent
import com.kormax.observemodedemo.nfc.CardEmulationEvent.Type
import com.kormax.observemodedemo.nfc.NfcEvent
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ScanRecorderTest {
    private val recorder = ScanRecorder()

    @Test
    fun startsNewScanAfterTimeout() {
        assertNull(deliver("OA", at = 0))
        assertNull(deliver("BX", at = 10))
        assertEquals("OABX", types(deliver("OF", at = 21)))
        assertEquals("OF", types(recorder.currentScan))
    }

    @Test
    fun keepsScanWhenOnlyFieldChangesAfterTimeout() {
        deliver("OA", at = 0)
        assertNull(deliver("X", at = 60))
        assertNull(deliver("O", at = 70))
        assertEquals("OA", types(recorder.currentScan))

        assertEquals("OA", types(deliver("B", at = 71)))
        assertEquals("OB", types(recorder.currentScan))
    }

    @Test
    fun neverStartsNewScanWithoutDelay() {
        deliver("A", at = 0, scanTimeout = Duration.INFINITE)
        assertNull(deliver("B", at = 100_000, scanTimeout = Duration.INFINITE))
        assertEquals("AB", types(recorder.currentScan))
    }

    @Test
    fun keepsEventsOfFinishedScanUntilNextOne() {
        deliver("A", at = 0, scanTimeout = Duration.INFINITE)
        assertEquals("A", types(recorder.finish()))
        assertNull(recorder.currentScan)
        assertEquals(1, recorder.events.size)

        assertNull(deliver("B", at = 1, scanTimeout = Duration.INFINITE))
        assertEquals("B", types(recorder.currentScan))
    }

    @Test
    fun returnsUnsavedScanOnce() {
        deliver("A", at = 0)
        assertNotNull(recorder.takeUnsavedScan())
        assertNull(recorder.takeUnsavedScan())
        deliver("B", at = 1)
        assertEquals("AB", types(recorder.clear()))
        assertNull(recorder.currentScan)
    }

    @Test
    fun skipsScanWithoutPollingFrames() {
        deliver("OXOX", at = 0)
        assertNull(recorder.currentScan)
        assertNull(recorder.clear())
    }

    @Test
    fun keepsStateChangesWithoutStartingScan() {
        report(Type.ObserveModeStateChanged(true), at = 0)
        assertNull(recorder.finish())
        deliver("A", at = 100)
        assertEquals("cA", types(recorder.currentScan))

        assertEquals("cA", types(recorder.finish()))
        assertNull(report(Type.NfcStateChanged(1), at = 101))
        assertNull(report(Type.RemoteFieldChanged(true), at = 102))
        assertNull(report(Type.RemoteFieldChanged(false), at = 103))
        assertEquals("cA", types(recorder.events))
        deliver("B", at = 104)
        assertEquals("cB", types(recorder.currentScan))
    }

    @Test
    fun startsScanWhenAidIsSelected() {
        deliver("A", at = 0)
        assertEquals("A", types(report(Type.AidNotRouted("A000000003101001"), at = 20)))
        assertEquals("c", types(recorder.currentScan))
    }

    @Test
    fun startsNewScanWhenAppMovesToBackground() {
        deliver("A", at = 0)
        assertEquals("A", types(deliver("B", at = 1, isBackground = true)))
        assertEquals(true, recorder.currentScan?.isBackground)
        assertNull(deliver("F", at = 2, isBackground = true))
        assertEquals("BF", types(deliver("A", at = 3)))
        assertEquals(false, recorder.currentScan?.isBackground)
    }

    @Test
    fun limitsBackgroundScan() {
        val limit = ScanRecorder.MAX_BACKGROUND_EVENTS
        deliver("A".repeat(limit), at = 0, isBackground = true)
        assertNull(deliver("B", at = 9, isBackground = true))
        assertNull(deliver("B", at = 18, isBackground = true))
        assertEquals(limit, recorder.events.size)
        assertNotNull(deliver("B", at = 29, isBackground = true))
        assertEquals("B", types(recorder.currentScan))
    }

    private fun types(scan: Scan?) = scan?.let { types(it.events) }

    /** Card emulation events are shown as "c". */
    private fun types(events: List<NfcEvent>) =
        events.joinToString("") { (it as? PollingLoopEvent)?.typeName ?: "c" }

    /** Arrival time is in seconds. */
    private fun report(type: Type, at: Long): Scan? =
        recorder.add(CardEmulationEvent(type, at = at * 1_000_000_000), 10.seconds)

    /** Arrival time is in seconds. */
    private fun deliver(
        types: String,
        at: Long,
        scanTimeout: Duration = 10.seconds,
        isBackground: Boolean = false,
    ): Scan? =
        recorder.add(
            types.mapIndexed { index, type ->
                PollingLoopEvent(
                    timestamp = at * 1_000_000 + index,
                    type = type.code,
                    data = byteArrayOf(),
                    vendorSpecificGain = 0,
                    at = at * 1_000_000_000,
                )
            },
            scanTimeout,
            isBackground,
        )
}
