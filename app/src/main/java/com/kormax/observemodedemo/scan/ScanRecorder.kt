package com.kormax.observemodedemo.scan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kormax.observemodedemo.Loop
import com.kormax.observemodedemo.PollingLoopEvent
import com.kormax.observemodedemo.findPollingLoop
import com.kormax.observemodedemo.nfc.CardEmulationEvent
import com.kormax.observemodedemo.nfc.CardEmulationEvent.Type
import com.kormax.observemodedemo.nfc.NfcEvent
import com.kormax.observemodedemo.nfc.PollingLoopEventSorter
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds

/** Collects events of the current scan. */
class ScanRecorder {
    private val sorter = PollingLoopEventSorter()
    private var lastArrival = 0L
    private var isFinished by mutableStateOf(false)
    private var isBackground = false
    private var savedEvents = listOf<NfcEvent>()
    private val heldEvents = mutableListOf<List<NfcEvent>>()

    private val hasScan: Boolean
        get() = events.any { it.isReaderActivity }

    /** Identifies the scan that [events] belong to. */
    var startTime: Instant = Instant.EPOCH
        private set

    val events: List<NfcEvent>
        get() = sorter.events

    /** Last detected polling loop, empty until one is detected. */
    var loop by mutableStateOf(listOf<Loop>())
        private set

    /** Null if the scan is finished or has no reader activity. */
    val currentScan: Scan?
        get() =
            events
                .takeIf { hasScan && !isFinished }
                ?.let { Scan(startTime, title = null, events = it, isBackground) }

    /**
     * Adds frames that were delivered together. If they start a new scan, returns the previous one
     * if it has unsaved events.
     */
    fun add(
        delivery: List<PollingLoopEvent>,
        scanTimeout: Duration,
        isBackground: Boolean = false,
    ): Scan? = addEvents(delivery, scanTimeout, isBackground)

    /** Adds [event]. If it starts a new scan, returns the previous one if it has unsaved events. */
    fun add(
        event: CardEmulationEvent,
        scanTimeout: Duration,
        isBackground: Boolean = false,
    ): Scan? = addEvents(listOf(event), scanTimeout, isBackground)

    private fun addEvents(
        newEvents: List<NfcEvent>,
        scanTimeout: Duration,
        isBackground: Boolean,
    ): Scan? {
        if (newEvents.isEmpty()) return null
        val hasActivity = newEvents.any { it.isReaderActivity }
        val inactivity = (newEvents.last().at - lastArrival).nanoseconds
        val isAfterScan =
            hasScan && (isFinished || inactivity > scanTimeout || isBackground != this.isBackground)
        if (isAfterScan && !hasActivity) {
            holdEvents(newEvents)
            return null
        }
        if (isBackground && !isAfterScan && events.size >= MAX_BACKGROUND_EVENTS) {
            lastArrival = newEvents.last().at
            return null
        }

        val previousScan = if (isAfterScan) clear() else null
        if (hasActivity && !hasScan) {
            startTime = Instant.now().truncatedTo(ChronoUnit.MILLIS)
            isFinished = false
            this.isBackground = isBackground
        }
        for (group in heldEvents + listOf(newEvents)) {
            sorter.add(group.filterIsInstance<PollingLoopEvent>())
            group.filterIsInstance<CardEmulationEvent>().forEach { sorter.add(it) }
        }
        heldEvents.clear()
        lastArrival = newEvents.last().at
        findPollingLoop(events).takeIf { it.isNotEmpty() }?.let { loop = it }
        return previousScan
    }

    /** Keeps [newEvents] for the next scan, except for reader fields without any activity. */
    private fun holdEvents(newEvents: List<NfcEvent>) {
        heldEvents += newEvents
        val last = newEvents.last()
        val isFieldOff =
            (last as? PollingLoopEvent)?.type == PollingLoopEvent.OFF ||
                (last as? CardEmulationEvent)?.type == Type.RemoteFieldChanged(false)
        if (isFieldOff) heldEvents.removeAll { group -> group.all { it.isFieldEvent } }
    }

    /** Ends the scan, but keeps its [events]. Returns it if it has unsaved events. */
    fun finish(): Scan? {
        val scan = takeUnsavedScan()
        if (hasScan) isFinished = true
        return scan
    }

    /** Removes [events]. Returns the scan if it has unsaved events. */
    fun clear(): Scan? {
        val scan = takeUnsavedScan()
        sorter.clear()
        savedEvents = events
        loop = listOf()
        return scan
    }

    /** Returns the current scan if it has events that were not returned before. */
    fun takeUnsavedScan(): Scan? {
        if (events === savedEvents) return null
        savedEvents = events
        return currentScan
    }

    companion object {
        /** Limits memory use when the device is left on a reader. */
        const val MAX_BACKGROUND_EVENTS = 10_000
    }
}
