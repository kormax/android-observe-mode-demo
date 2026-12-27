package com.kormax.observemodedemo.device

import android.nfc.NfcAdapter
import android.util.Log
import com.kormax.observemodedemo.util.orJsonNull
import org.json.JSONObject

private const val TAG = "NfcInfo"

/** NFC state and capabilities of the device. Flags are null if unknown. */
data class NfcInfo(
    val isNfcEnabled: Boolean?,
    val isObserveModeSupported: Boolean?,
    val isExitFramesSupported: Boolean?,
    val isReaderModeAnnotationSupported: Boolean?,
    val isPowerSavingModeSupported: Boolean?,
    val module: NfcModuleInfo?,
)

/** Returns null if the NFC service is unavailable. */
fun <T> queryNfcAdapter(adapter: NfcAdapter?, query: NfcAdapter.() -> T): T? =
    try {
        adapter?.query()
    } catch (e: Exception) {
        // NfcAdapter methods throw while the NFC service is restarting.
        Log.e(TAG, "Unable to query NFC adapter", e)
        null
    }

fun NfcInfo.toJson(): JSONObject =
    JSONObject()
        .put("enabled", isNfcEnabled.orJsonNull())
        .put("module", module?.toJson().orJsonNull())
        .put("observeModeSupported", isObserveModeSupported.orJsonNull())
        .put("exitFramesSupported", isExitFramesSupported.orJsonNull())
        .put(
            "readerModePollingLoopAnnotationsSupported",
            isReaderModeAnnotationSupported.orJsonNull(),
        )
        .put("powerSavingModeSupported", isPowerSavingModeSupported.orJsonNull())
