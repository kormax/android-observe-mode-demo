package com.kormax.observemodedemo.scan

import com.kormax.observemodedemo.nfc.NfcEvent
import java.time.Instant
import org.json.JSONObject

/** Events collected near one reader. */
class Scan(
    /** Identifies the scan. */
    val startTime: Instant,
    /** Null unless given by the user. */
    val title: String?,
    val events: List<NfcEvent>,
    /** Whether the app was in the background. */
    val isBackground: Boolean = false,
) {
    companion object {
        /** Parses an export. */
        fun fromJson(json: JSONObject): Scan {
            val events = json.getJSONArray("events")
            return Scan(
                startTime = Instant.parse(json.getString("startTime")),
                title = if (json.isNull("title")) null else json.getString("title"),
                events = List(events.length()) { NfcEvent.fromJson(events.getJSONObject(it)) },
                isBackground = json.optBoolean("isBackground"),
            )
        }
    }
}
