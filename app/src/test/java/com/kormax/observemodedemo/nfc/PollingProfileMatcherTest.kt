package com.kormax.observemodedemo.nfc

import com.kormax.observemodedemo.PollingLoopEvent
import com.kormax.observemodedemo.nfc.PollingProfile.ECP
import com.kormax.observemodedemo.nfc.PollingProfile.ECP_ACCESS
import com.kormax.observemodedemo.nfc.PollingProfile.ECP_TRANSIT
import com.kormax.observemodedemo.nfc.PollingProfile.ECP_VAS
import com.kormax.observemodedemo.nfc.PollingProfile.EMV
import com.kormax.observemodedemo.nfc.PollingProfile.FELICA
import com.kormax.observemodedemo.nfc.PollingProfile.NFC_A
import com.kormax.observemodedemo.nfc.PollingProfile.NFC_B
import com.kormax.observemodedemo.nfc.PollingProfile.NFC_F
import com.kormax.observemodedemo.nfc.PollingProfile.UNKNOWN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PollingProfileMatcherTest {
    private var at = 0L

    @Test
    fun findsProfiles() {
        assertEquals(setOf(EMV, NFC_A, NFC_B), findMatching("A52", "B050008"))
        assertEquals(setOf(NFC_A), findMatching("A52"))
        assertEquals(setOf(NFC_A, NFC_B), findMatching("A26", "B050000"))
        assertEquals(setOf(ECP, ECP_TRANSIT, UNKNOWN), findMatching("U6a02c80100030002"))
        assertEquals(setOf(ECP, ECP_TRANSIT, UNKNOWN), findMatching("U6a01030002"))
        assertEquals(setOf(ECP, ECP_TRANSIT), findMatching("B6a02c80100030002"))
        assertEquals(
            setOf(ECP, ECP_ACCESS, UNKNOWN),
            findMatching("U6a02cb0206021100deadbeefdeadbeef"),
        )
        assertEquals(setOf(ECP, ECP_ACCESS, UNKNOWN), findMatching("U6a01021100"))
        assertEquals(setOf(ECP, ECP_VAS, UNKNOWN), findMatching("U6a01000000"))
        assertEquals(setOf(ECP, UNKNOWN), findMatching("U6a01c30000"))
        assertEquals(setOf(UNKNOWN), findMatching("U0d3721"))
        assertEquals(setOf(NFC_F, FELICA), findMatching("F0000030000"))
        assertEquals(setOf(NFC_F), findMatching("F00ffff0000"))
    }

    @Test
    fun waitsForPollingLoop() {
        val matcher = PollingProfileMatcher(setOf(ECP_TRANSIT))
        assertFalse(matcher.add(deliver("O01", "A52", "U6a01030002")))
        assertFalse(matcher.add(deliver("B050008", "X00")))
        assertFalse(matcher.add(deliver("O01", "A52", "U6a01030002", "B050008", "X00")))
        assertTrue(matcher.add(deliver("O01", "A52", "U6a01030002", "B050008", "X00")))
    }

    @Test
    fun waitsForFramesDeliveredLater() {
        val matcher = PollingProfileMatcher(setOf(ECP_TRANSIT))
        repeat(10) { assertFalse(matcher.add(deliver("U6a01030002"))) }
        assertTrue(matcher.add(deliver("O01", "A52", "X00", "O01", "A52", "X00")))
    }

    @Test
    fun stopsWaitingWithoutPollingLoop() {
        val matcher = PollingProfileMatcher(setOf(ECP_TRANSIT))
        assertFalse(matcher.add(deliver("U6a01030002")))
        at += 4_000_000
        assertTrue(matcher.add(deliver("A52")))
    }

    @Test
    fun ignoresOtherReaders() {
        val matcher = PollingProfileMatcher(setOf(EMV))
        assertFalse(matcher.add(deliver("A52", "U6a01000000", "B050008")))
        assertFalse(matcher.add(deliver("A52", "U6a01000000", "B050008")))
    }

    private fun findMatching(vararg frames: String): Set<PollingProfile> {
        val events = deliver(*frames)
        return PollingProfile.entries.filter { it.matches(events) }.toSet()
    }

    /** Each frame is a type followed by its data. */
    private fun deliver(vararg frames: String): List<PollingLoopEvent> {
        val timestamps = frames.map { at.also { at += 10_000 } }
        return frames.zip(timestamps) { frame, timestamp ->
            PollingLoopEvent(
                timestamp = timestamp,
                type = frame[0].code,
                data = frame.drop(1).hexToByteArray(),
                vendorSpecificGain = 0,
                at = timestamps.last() * 1_000,
            )
        }
    }
}
