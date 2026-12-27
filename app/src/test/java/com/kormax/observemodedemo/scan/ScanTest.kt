package com.kormax.observemodedemo.scan

import com.kormax.observemodedemo.PollingLoopEvent
import com.kormax.observemodedemo.nfc.CardEmulationEvent
import com.kormax.observemodedemo.nfc.CardEmulationEvent.Type
import com.kormax.observemodedemo.nfc.frame.EcpTciNameRegistry
import com.kormax.observemodedemo.nfc.frame.FeliCaSystemCodeNameRegistry
import com.kormax.observemodedemo.nfc.frame.PollingFrameNameRegistry
import java.io.File
import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class ScanTest {
    private val registry =
        PollingFrameNameRegistry(
            EcpTciNameRegistry.fromJson(File("src/main/res/raw/ecp_tcis.json").readText()),
            FeliCaSystemCodeNameRegistry.fromJson(
                File("src/main/res/raw/felica_system_codes.json").readText(),
            ),
        )
    private val events =
        listOf(
                "O" to "01",
                "A" to "52",
                "U" to "6a02c801000300027900000000",
                "V" to "26",
                "X" to "00",
            )
            .mapIndexed { index, (type, data) ->
                PollingLoopEvent(
                    timestamp = index * 5_000L,
                    type = type.single().code,
                    data = data.hexToByteArray(),
                    vendorSpecificGain = 9,
                    delta = if (index == 0) 0 else 5_000,
                    at = index * 5_000_000L,
                )
            }

    @Test
    fun keepsEventsInJson() {
        val types =
            listOf(
                Type.ObserveModeStateChanged(false),
                Type.RemoteFieldChanged(true),
                Type.NfcStateChanged(3),
                Type.AidConflictOccurred("A0000000031010"),
                Type.AidNotRouted("A0000000041010"),
                Type.OffHostAidSelected("325041592E5359532E4444463031", "eSE1"),
                Type.InternalErrorReported(2),
            )
        val cardEmulationEvents = types.map {
            CardEmulationEvent(it, at = 30_000_000, delta = 5_000)
        }
        val scan =
            Scan(
                Instant.ofEpochMilli(1_234),
                "Office door",
                events + cardEmulationEvents,
                isBackground = true,
            )
        val json =
            context(registry) {
                JSONObject()
                    .put("startTime", scan.startTime.toString())
                    .put("title", scan.title)
                    .put("isBackground", scan.isBackground)
                    .put("events", JSONArray(scan.events.map { it.toJson() }))
            }
        val restored = Scan.fromJson(JSONObject(json.toString()))

        assertEquals(scan.startTime, restored.startTime)
        assertEquals(scan.title, restored.title)
        assertEquals(scan.isBackground, restored.isBackground)
        assertEquals(describe(scan), describe(restored))
    }

    @Test
    fun describesReader() {
        val info = context(registry) { buildScanInfo(Scan(Instant.EPOCH, null, events)) }

        assertEquals(listOf("ECP2_TRANSIT_TFL"), info.readerFrameNames)
        assertEquals(listOf("A", "U", "V"), info.technologies)
        assertEquals(3, info.frameCount)
        assertEquals(20_000L, info.durationMicros)
    }

    private fun describe(scan: Scan) =
        context(registry) { scan.events.map { it.toJson().toString() } }
}
