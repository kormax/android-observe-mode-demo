package com.kormax.observemodedemo.scan

import android.util.JsonReader
import android.util.JsonToken
import com.kormax.observemodedemo.PollingLoopEvent
import com.kormax.observemodedemo.nfc.NfcEvent
import com.kormax.observemodedemo.nfc.frame.EcpFrame
import com.kormax.observemodedemo.nfc.frame.NfcFFrame
import com.kormax.observemodedemo.nfc.frame.PollingFrameNameRegistry
import com.kormax.observemodedemo.nfc.frame.PollingLoopFrame
import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject

/** Summary of a [Scan]. */
data class ScanInfo(
    val startTime: Instant,
    val title: String?,
    /** Names of polling frames that identify the reader. */
    val readerFrameNames: List<String>,
    /** Polling frame types, such as "A" and "F". */
    val technologies: List<String>,
    val frameCount: Int,
    val durationMicros: Long,
    val isBackground: Boolean,
) {
    fun toSummaryJson(): JSONObject =
        JSONObject()
            .put("readerFrameNames", JSONArray(readerFrameNames))
            .put("technologies", JSONArray(technologies))
            .put("frameCount", frameCount)
            .put("durationMicros", durationMicros)

    companion object {
        /** Reads an export without its events. */
        fun fromJson(reader: JsonReader): ScanInfo {
            var startTime = Instant.EPOCH
            var title: String? = null
            var readerFrameNames = listOf<String>()
            var technologies = listOf<String>()
            var frameCount = 0
            var durationMicros = 0L
            var isBackground = false

            fun readSummary() {
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "readerFrameNames" -> readerFrameNames = readStrings(reader)
                        "technologies" -> technologies = readStrings(reader)
                        "frameCount" -> frameCount = reader.nextInt()
                        "durationMicros" -> durationMicros = reader.nextLong()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
            }

            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "startTime" -> startTime = Instant.parse(reader.nextString())
                    "title" ->
                        if (reader.peek() == JsonToken.NULL) reader.nextNull()
                        else title = reader.nextString()
                    "isBackground" -> isBackground = reader.nextBoolean()
                    "summary" -> readSummary()
                    "events" -> break
                    else -> reader.skipValue()
                }
            }
            return ScanInfo(
                startTime,
                title,
                readerFrameNames,
                technologies,
                frameCount,
                durationMicros,
                isBackground,
            )
        }

        private fun readStrings(reader: JsonReader): List<String> {
            val strings = mutableListOf<String>()
            reader.beginArray()
            while (reader.hasNext()) strings += reader.nextString()
            reader.endArray()
            return strings
        }
    }
}

context(registry: PollingFrameNameRegistry)
fun buildScanInfo(scan: Scan): ScanInfo {
    val frames = scan.events.filterIsInstance<PollingLoopEvent>().filterNot { it.isFieldEvent }
    val uniqueFrames = frames.distinctBy { it.type to it.data.toHexString() }
    return ScanInfo(
        startTime = scan.startTime,
        title = scan.title,
        readerFrameNames =
            uniqueFrames
                .filter { identifiesReader(PollingLoopFrame.parse(it.type, it.data)) }
                .map { it.name }
                .distinct(),
        technologies = uniqueFrames.map { it.typeName }.distinct().sorted(),
        frameCount = frames.size,
        durationMicros = calculateDurationMicros(scan.events),
        isBackground = scan.isBackground,
    )
}

private fun calculateDurationMicros(events: List<NfcEvent>): Long {
    val loopEvents = events.filterIsInstance<PollingLoopEvent>()
    if (loopEvents.isNotEmpty()) return loopEvents.drop(1).sumOf { it.delta }
    val readerEvents = events.filter { it.isReaderActivity || it.isFieldEvent }
    if (readerEvents.isEmpty()) return 0
    return (readerEvents.last().at - readerEvents.first().at) / 1_000
}

private fun identifiesReader(frame: PollingLoopFrame): Boolean =
    when (frame) {
        is EcpFrame -> true
        is NfcFFrame.PollingCommand -> !frame.systemCode.isWildcard
        else -> false
    }
