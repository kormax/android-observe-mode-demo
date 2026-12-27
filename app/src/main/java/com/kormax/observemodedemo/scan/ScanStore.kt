package com.kormax.observemodedemo.scan

import android.content.Context
import android.util.AtomicFile
import android.util.JsonReader
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.util.readText
import androidx.core.util.writeText
import com.kormax.observemodedemo.buildPollingExportPayload
import com.kormax.observemodedemo.nfc.frame.PollingFrameNameRegistry
import com.kormax.observemodedemo.settings.AppSettings
import com.kormax.observemodedemo.util.orJsonNull
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val TAG = "ScanStore"

/** Stores each scan as an export file. */
class ScanStore(
    private val context: Context,
    private val registry: PollingFrameNameRegistry,
    private val settings: AppSettings,
) {
    private val directory = context.filesDir.resolve("scans")
    private val mutex = Mutex()

    /** Newest first, null until [load] or [save] is called. */
    var scans by mutableStateOf<List<ScanInfo>?>(null)
        private set

    suspend fun load() = withFiles { if (scans == null) update(readInfos()) }

    @Throws(IOException::class)
    suspend fun save(scan: Scan) = withFiles {
        directory.mkdirs()
        AtomicFile(fileOf(scan.startTime))
            .writeText(context(registry) { buildPollingExportPayload(context, scan, settings) })
        update((scans ?: readInfos()).filter { it.startTime != scan.startTime } + buildInfo(scan))
    }

    /** Returns an export of the scan. */
    @Throws(IOException::class)
    suspend fun readJson(startTime: Instant): String = withFiles {
        AtomicFile(fileOf(startTime)).readText()
    }

    @Throws(IOException::class)
    suspend fun read(startTime: Instant): Scan = parseScan(readJson(startTime))

    /** Restores the default title if [title] is null. */
    @Throws(IOException::class)
    suspend fun rename(startTime: Instant, title: String?) = withFiles {
        val file = AtomicFile(fileOf(startTime))
        val json = file.readText().let { parse { JSONObject(it).put("title", title.orJsonNull()) } }
        file.writeText(json.toString(2))
        scans?.let { scans ->
            update(scans.map { if (it.startTime == startTime) it.copy(title = title) else it })
        }
    }

    suspend fun delete(startTimes: Set<Instant>) = withFiles {
        startTimes.forEach { AtomicFile(fileOf(it)).delete() }
        scans?.let { scans -> update(scans.filterNot { it.startTime in startTimes }) }
    }

    private fun readInfos(): List<ScanInfo> =
        directory.listFiles { file -> file.extension == "json" }.orEmpty().mapNotNull(::readInfo)

    /** Returns null if the file is not a valid scan. */
    private fun readInfo(file: File): ScanInfo? =
        try {
            AtomicFile(file)
                .openRead()
                .bufferedReader()
                .use { reader -> parse { ScanInfo.fromJson(JsonReader(reader)) } }
                .takeIf { fileOf(it.startTime) == file }
        } catch (e: IOException) {
            Log.e(TAG, "Unable to read ${file.name}", e)
            null
        }

    /** Sets [scans] and deletes the oldest untitled ones above [MAX_UNTITLED_SCANS]. */
    private fun update(updated: List<ScanInfo>) {
        val sorted = updated.sortedByDescending { it.startTime }
        val extraScans = sorted.filter { it.title == null }.drop(MAX_UNTITLED_SCANS).toSet()
        extraScans.forEach { AtomicFile(fileOf(it.startTime)).delete() }
        scans = sorted - extraScans
    }

    private fun buildInfo(scan: Scan) = context(registry) { buildScanInfo(scan) }

    private fun fileOf(startTime: Instant): File =
        directory.resolve("${startTime.toEpochMilli()}.json")

    private fun parseScan(text: String): Scan = parse {
        Scan.fromJson(JSONObject(text))
    }

    private fun <T> parse(parser: () -> T): T =
        try {
            parser()
        } catch (e: Exception) {
            throw IOException("Invalid scan file", e)
        }

    private suspend fun <T> withFiles(block: suspend () -> T): T =
        withContext(NonCancellable + Dispatchers.IO) { mutex.withLock { block() } }

    private companion object {
        const val MAX_UNTITLED_SCANS = 200
    }
}
