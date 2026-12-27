package com.kormax.observemodedemo.scan

import android.content.Context
import android.util.Log
import android.widget.Toast
import com.kormax.observemodedemo.PollingLoopEvent
import com.kormax.observemodedemo.R
import com.kormax.observemodedemo.nfc.CardEmulationEvent
import com.kormax.observemodedemo.nfc.frame.PollingFrameNameRegistry
import com.kormax.observemodedemo.settings.AppSettings
import com.kormax.observemodedemo.settings.ScanTimeout
import java.io.IOException
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TAG = "ScanCollector"

/** Collects and saves scans, also in the background if [settings] allow it. Not thread-safe. */
class ScanCollector private constructor(private val context: Context) {
    val settings = AppSettings(context)
    val registry = PollingFrameNameRegistry.load(context.resources)
    val recorder = ScanRecorder()
    val store = ScanStore(context, registry, settings)

    private val notification = ScanNotification(context)
    private val scope = MainScope()
    private var saveJob: Job? = null
    private var unsavedSince: TimeMark? = null
    private var notifiedStartTime = Instant.EPOCH

    var isAppVisible = false
        set(value) {
            field = value
            if (value) notification.cancel()
        }

    /** Whether new events are ignored. */
    var isPaused = false

    private val isCollecting
        get() = !isPaused && (isAppVisible || settings.saveInBackground)

    private val scanTimeout: Duration
        get() {
            val timeout = settings.scanTimeout
            // A new scan cannot be started manually in the background.
            val isManual = timeout == ScanTimeout.NEVER && !isAppVisible
            return (if (isManual) ScanTimeout.SECONDS_10 else timeout).duration
        }

    fun add(delivery: List<PollingLoopEvent>) {
        if (!isCollecting) return
        onAdded(recorder.add(delivery, scanTimeout, isBackground = !isAppVisible))
    }

    fun add(event: CardEmulationEvent) {
        if (!isCollecting) return
        onAdded(recorder.add(event, scanTimeout, isBackground = !isAppVisible))
    }

    fun clear() = save(recorder.clear())

    fun finishScan() {
        save(recorder.finish())
        notification.cancel()
    }

    fun delete(startTimes: Set<Instant>) {
        if (recorder.startTime in startTimes) recorder.clear()
        scope.launch { store.delete(startTimes) }
    }

    fun saveCurrentScan() {
        unsavedSince = null
        save(recorder.takeUnsavedScan())
    }

    /** Has to be called after the scan timeout is changed. */
    fun scheduleSave() {
        val timeout = scanTimeout
        val saveDelay = minOf(timeout, if (isAppVisible) 10.seconds else 1.seconds)
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(saveDelay)
            saveCurrentScan()
            updateNotification()
            delay(timeout - saveDelay)
            finishScan()
        }
    }

    private fun onAdded(previousScan: Scan?) {
        save(previousScan)
        if (recorder.startTime != notifiedStartTime) {
            notifiedStartTime = recorder.startTime
            updateNotification()
        }
        val unsavedTime =
            (unsavedSince ?: TimeSource.Monotonic.markNow()).also { unsavedSince = it }
        // Android may stop the process in the background at any moment.
        if (unsavedTime.elapsedNow() > if (isAppVisible) 1.minutes else 5.seconds) {
            saveCurrentScan()
            updateNotification()
        }
        scheduleSave()
    }

    private fun updateNotification() {
        if (isAppVisible || !settings.notifyInBackground) return
        val scan = recorder.currentScan ?: return
        if (scan.isBackground) notification.show(scan, scanTimeout)
    }

    private fun save(scan: Scan?) {
        if (scan == null) return
        scope.launch {
            try {
                store.save(scan)
            } catch (e: IOException) {
                Log.e(TAG, "Unable to save scan", e)
                if (isAppVisible) {
                    Toast.makeText(context, R.string.scan_error_save, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    companion object {
        private var instance: ScanCollector? = null

        @Synchronized
        fun getInstance(context: Context): ScanCollector =
            instance ?: ScanCollector(context.applicationContext).also { instance = it }
    }
}
