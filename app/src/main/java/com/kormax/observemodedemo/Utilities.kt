package com.kormax.observemodedemo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.nfc.cardemulation.PollingFrame
import android.os.Build
import android.os.Parcelable
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.pm.PackageInfoCompat
import com.kormax.observemodedemo.device.findNfcModuleInfo
import com.kormax.observemodedemo.device.toJson
import com.kormax.observemodedemo.nfc.NfcEvent
import com.kormax.observemodedemo.nfc.frame.PollingFrameNameRegistry
import com.kormax.observemodedemo.nfc.frame.PollingLoopFrame
import com.kormax.observemodedemo.scan.Scan
import com.kormax.observemodedemo.scan.buildScanInfo
import com.kormax.observemodedemo.settings.AppSettings
import com.kormax.observemodedemo.settings.toJson
import com.kormax.observemodedemo.util.orJsonNull
import java.time.Instant
import java.time.Instant.now
import kotlin.math.ceil
import kotlinx.parcelize.IgnoredOnParcel
import kotlinx.parcelize.Parcelize
import org.json.JSONArray
import org.json.JSONObject

class Constants {
    companion object {
        const val POLLING_LOOP_EVENT_ACTION = "com.kormax.observemodedemo.POLLING_FRAME_DATA"
        const val POLLING_LOOP_EVENT_DATA_KEY = "frame"

        val POLLING_FRAME_TYPES_WITHOUT_GAIN_AND_DATA = setOf("X", "O")
    }
}

enum class DisplayMode(@param:StringRes val label: Int) {
    HISTORY(R.string.display_mode_history),
    LOOP(R.string.display_mode_loop),
}

data class Loop(
    val startDelta: Long,
    val endDelta: Long,
    val events: Array<PollingLoopEvent>,
    val timestamp: Instant = now(),
)

@Parcelize
class PollingFrameNotification(val frames: Array<PollingFrame>, val at: Long) : Parcelable

@Parcelize
class PollingLoopEvent(
    val timestamp: Long,
    val type: Int,
    val data: ByteArray,
    val vendorSpecificGain: Int,
    override val delta: Long = -1,
    override val at: Long = SystemClock.elapsedRealtimeNanos(),
) : Parcelable, NfcEvent {

    constructor(
        frame: PollingFrame,
        at: Long,
    ) : this(frame.timestamp, frame.type, frame.data, frame.vendorSpecificGain, -1, at)

    val timestampNanos: Long
        get() = timestamp * 1_000

    override fun withDelta(delta: Long): PollingLoopEvent {
        return PollingLoopEvent(timestamp, type, data, vendorSpecificGain, delta, at)
    }

    companion object {
        val A = PollingFrame.POLLING_LOOP_TYPE_A
        val B = PollingFrame.POLLING_LOOP_TYPE_B
        val F = PollingFrame.POLLING_LOOP_TYPE_F
        /** NFC-V, which [PollingFrame] defines no constant for. */
        val V = 'V'.code
        val ON = PollingFrame.POLLING_LOOP_TYPE_ON
        val OFF = PollingFrame.POLLING_LOOP_TYPE_OFF
        val UNKNOWN = PollingFrame.POLLING_LOOP_TYPE_UNKNOWN

        fun fromJson(json: JSONObject) =
            PollingLoopEvent(
                timestamp = json.getLong("timestamp"),
                type =
                    when (json.getString("type")) {
                        "A" -> A
                        "B" -> B
                        "F" -> F
                        "V" -> V
                        "O" -> ON
                        "X" -> OFF
                        else -> UNKNOWN
                    },
                data = json.getString("data").hexToByteArray(),
                vendorSpecificGain = json.getInt("vendorSpecificGain"),
                delta = json.getLong("delta"),
                at = json.getLong("arrivalTimestamp") * 1_000,
            )
    }

    override val isFieldEvent: Boolean
        get() = type == ON || type == OFF

    override val isReaderActivity: Boolean
        get() = !isFieldEvent

    /** Empty for field activity events. */
    context(registry: PollingFrameNameRegistry)
    val name: String
        get() =
            when (type) {
                ON,
                OFF -> ""
                else -> {
                    val frame = PollingLoopFrame.parse(type, data)
                    registry.getNameComponents(frame).joinToString("_")
                }
            }

    context(registry: PollingFrameNameRegistry)
    override fun toJson(): JSONObject =
        JSONObject().apply {
            put("timestamp", timestamp)
            put("arrivalTimestamp", at / 1_000)
            put("delta", delta)
            put("type", typeName)
            put("data", data.toHexString())
            put("vendorSpecificGain", vendorSpecificGain)
            name.takeIf { it.isNotBlank() }?.let { put("name", it) }
        }

    @IgnoredOnParcel
    val typeName: String by lazy {
        return@lazy when (type) {
            A -> "A"
            B -> "B"
            F -> "F"
            V -> "V"
            UNKNOWN -> "U"
            ON -> "O"
            OFF -> "X"
            else -> "U*"
        }
    }
}

@Composable
fun SystemBroadcastReceiver(systemAction: String, onSystemEvent: (intent: Intent?) -> Unit) {
    // Grab the current context in this part of the UI tree
    val context = LocalContext.current

    // Safely use the latest onSystemEvent lambda passed to the function
    val currentOnSystemEvent by rememberUpdatedState(onSystemEvent)

    // If either context or systemAction changes, unregister and register again
    DisposableEffect(context, systemAction) {
        val intentFilter = IntentFilter(systemAction)
        val broadcast =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    currentOnSystemEvent(intent)
                }
            }

        context.registerReceiver(broadcast, intentFilter, Context.RECEIVER_EXPORTED)
        // When the effect leaves the Composition, remove the callback
        onDispose { context.unregisterReceiver(broadcast) }
    }
}

@Composable
fun mapDeltaToTimeText(microseconds: Long) =
    when {
        microseconds == -1L -> stringResource(R.string.delta_continuous)
        microseconds >= 60_000_000 ->
            stringResource(R.string.delta_minutes, ceil(microseconds / 60_000_000.0).toInt())
        microseconds >= 1_000_000 ->
            stringResource(R.string.delta_seconds, ceil(microseconds / 1_000_000.0).toInt())
        microseconds >= 1_000 ->
            stringResource(R.string.delta_milliseconds, ceil(microseconds / 1_000.0).toInt())
        else -> stringResource(R.string.delta_microseconds, microseconds)
    }

fun mapVendorSpecificGainToPowerPercentage(vendorSpecificGain: Int): String {
    // Currently only Google Pixel with the ST chip have observe mode available, so this works fine
    // In the future, this would require maintaining a database of value ranges for each model
    // or an ability to get the adjusted value, based on OEM calibration like done for BLE.
    val squashedGain = vendorSpecificGain.coerceIn(0, 12)
    val percentage = squashedGain * 100 / 12
    return "$percentage%"
}

fun mapPollingFrameTypeToNameAndColor(type: Int) =
    when (type) {
        PollingLoopEvent.A -> ("A" to Color(0xFF0E79B2))
        PollingLoopEvent.B -> ("B" to Color(0xFFF53E54))
        PollingLoopEvent.F -> ("F" to Color(0xFF9EBD89))
        PollingLoopEvent.V -> ("V" to Color(0xFFFFB300))
        PollingLoopEvent.OFF -> ("X" to Color.DarkGray)
        PollingLoopEvent.ON -> ("O" to Color.White)
        PollingLoopEvent.UNKNOWN -> ("U" to Color.Magenta)
        else -> "U(${type})" to Color.Magenta
    }

fun mapPollingFrameTypeToName(type: Int) = mapPollingFrameTypeToNameAndColor(type).first

fun mapPollingLoopToString(frames: Array<PollingFrame>) =
    frames.map { mapPollingFrameTypeToName(it.type) }.joinToString("") { it }

inline fun <reified T> smallestRepeatingSequence(
    arr: Array<T>,
    noinline comparator: (T, T) -> Boolean,
): Array<T> {
    val n = arr.size
    for (length in 1..ceil((n / 2).toDouble()).toInt()) {
        if (n % length == 0) {
            val subArray = arr.copyOfRange(0, length)
            if (arr.equalTo(subArray.repeat(n / length), comparator)) {
                return subArray
            }
        }
    }
    return emptyArray()
}

val fieldTypeToIndex =
    hashMapOf(
        // PollingFrame.POLLING_LOOP_TYPE_ON to 1,
        PollingFrame.POLLING_LOOP_TYPE_A to 2,
        PollingFrame.POLLING_LOOP_TYPE_B to 3,
        PollingFrame.POLLING_LOOP_TYPE_F to 4,
        // PollingFrame.POLLING_LOOP_TYPE_V to 5
        // PollingFrame.POLLING_LOOP_TYPE_OFF to 6
    )

fun alignPollingLoop(events: Array<PollingLoopEvent>): Array<PollingLoopEvent> {
    // Attempt to align the polling loop by calculating best rotation using the following rules:
    //
    // 1. If there are rotations which start with an ON event and end with an OFF event, discard all
    // other rotations
    // 2. Give 2 points for each type for loops that follow the A -> B -> F order (Unknown frame
    // type is ignored)
    // 3. If there are empty ON and OFF event pairs, give 1 point if they are placed at the end
    //
    // As a potential improvement, delta values could also be taken into account to find proper
    // alignment

    if (events.size <= 1) {
        return events
    }

    // Stores a pair of score and rotation values
    var biggest = Pair(0.0, 0)

    val rotations =
        events.indices
            .filter {
                events.get(0, it).type == PollingLoopEvent.ON &&
                    events.get(events.size - 1, it).type == PollingLoopEvent.OFF
            }
            .ifEmpty { events.indices.toList() }

    for (rotation in rotations) {
        var score = 0.0
        var previousTech = -1

        // To provide stability in continuous loops
        // assign score based on length
        score += events.get(0, rotation).data.size * 0.000001
        // first byte
        score += events.get(0, rotation).data.getOrElse(0, { "00".hexToByte() }) * 0.000000001

        for (index in events.indices) {
            val currentTech = fieldTypeToIndex.getOrDefault(events.get(index, rotation).type, -1)
            if (previousTech < currentTech) {
                score += 2
                previousTech = currentTech
            } else if (previousTech == currentTech) {
                // Prefer if same events come back-to-back
                score += 0.001
            }
        }

        // If rotated polling loop does not start with an empty pair of ON and OFF events
        // (instead, ends with one), increase score
        if (
            events.get(events.size - 2, rotation).type == PollingLoopEvent.ON &&
                events.get(events.size - 1, rotation).type == PollingLoopEvent.OFF
        ) {
            score += 1
        }

        if (biggest.first < score) {
            biggest = Pair(score, rotation)
        }
    }

    return events.rotate(biggest.second)
}

inline fun <reified T> largestRepeatingSequence(
    arr: Array<T>,
    noinline comparator: (T, T) -> Boolean,
): Array<T> {
    val possibilities = mutableListOf<Array<T>>()
    for (start in 0 until ceil(arr.size / 2.0).toInt()) {
        for (end in start until arr.size) {
            val pattern = arr.copyOfRange(start, end + 1)
            if (arr.containsSubArray(pattern.repeat(2), comparator)) {
                possibilities.add(pattern)
            }
        }
    }
    val sequence = possibilities.maxByOrNull { it.size } ?: emptyArray()
    return smallestRepeatingSequence(sequence, comparator).takeIf { it.isNotEmpty() } ?: sequence
}

inline fun <reified T> Array<T>.repeat(n: Int): Array<T> {
    return Array(size * n) { this[it % size] }
}

inline fun <reified T> Array<T>.rotate(n: Int): Array<T> {
    if (n == 0) {
        return this
    }
    return Array(size) { this[(it + n) % size] }
}

fun <T> Array<T>.get(index: Int, rotation: Int): T {
    return this[(index + rotation) % this.size]
}

fun <T> Array<T>.containsSubArray(subArray: Array<T>, comparator: (T, T) -> Boolean): Boolean {
    if (subArray.isEmpty()) return true

    var subIndex = 0
    for (index in indices) {
        if (comparator(this[index], subArray[subIndex])) {
            subIndex++
            if (subIndex == subArray.size) {
                return true
            }
        } else {
            subIndex = 0
        }
    }
    return false
}

fun <T> Array<T>.equalTo(other: Array<T>, comparator: (T, T) -> Boolean): Boolean {
    if (this.size != other.size) return false

    for (i in this.indices) {
        if (!comparator(this[i], other[i])) {
            return false
        }
    }
    return true
}

private const val LOOP_SAMPLE_SIZE = 64
private const val MAX_LOOP_SAMPLES = 50

/** Returns the polling loop that repeats at the end of [events], or an empty list. */
fun findPollingLoop(events: List<NfcEvent>): List<Loop> {
    val sample =
        events
            .asReversed()
            .asSequence()
            .filterIsInstance<PollingLoopEvent>()
            .take(LOOP_SAMPLE_SIZE)
            .toList()
            .reversed()
            .toTypedArray()

    // Find a sequence that repeats at least two times back-to-back
    val unalignedLoop =
        largestRepeatingSequence(
            sample,
            { it1, it2 -> it1.type == it2.type && it1.data.contentEquals(it2.data) },
        )
    // Attempt to align polling loop sequence based on general assumptions about polling loops
    val loop = alignPollingLoop(unalignedLoop)
    return if (loop.isEmpty()) emptyList() else mapPollingEventsToLoopActivity(loop)
}

/** Returns the last polling loop that repeats anywhere in [events], or an empty list. */
fun findLastPollingLoop(events: List<NfcEvent>): List<Loop> {
    val loopEvents = events.filterIsInstance<PollingLoopEvent>()
    return (loopEvents.size downTo 1 step LOOP_SAMPLE_SIZE / 2)
        .take(MAX_LOOP_SAMPLES)
        .firstNotNullOfOrNull { end ->
            findPollingLoop(loopEvents.subList(0, end)).takeIf { it.isNotEmpty() }
        }
        .orEmpty()
}

fun mapPollingEventsToLoopActivity(events: Array<PollingLoopEvent>): List<Loop> {
    val result = mutableListOf<Loop>()

    var startDelta = -1L
    var elements = emptyArray<PollingLoopEvent>()
    var currentIndex = 0
    for (event in events) {
        if (event.type == PollingFrame.POLLING_LOOP_TYPE_OFF) {
            currentIndex = 0
            result += Loop(startDelta, event.delta, elements.map { it }.toTypedArray(), now())
            elements = emptyArray<PollingLoopEvent>()
            startDelta = -1
            continue
        }
        if (currentIndex == 0 && event.type == PollingFrame.POLLING_LOOP_TYPE_ON) {
            startDelta = event.delta
        } else {
            elements += event
        }
        currentIndex += 1
    }

    if (elements.isNotEmpty() || startDelta != -1L) {
        result += Loop(startDelta, -1, elements.map { it }.toTypedArray(), now())
    }
    return result
}

/**
 * Splits events into field sessions.
 *
 * A field-on event always starts a session and a field-off event always ends one, even when the
 * matching event was lost.
 */
fun splitIntoFieldSessions(events: List<NfcEvent>): List<List<NfcEvent>> {
    val sessions = mutableListOf<MutableList<NfcEvent>>()
    var previousType: Int? = PollingLoopEvent.OFF
    for (event in events) {
        val type = (event as? PollingLoopEvent)?.type
        if (type == PollingLoopEvent.ON || previousType == PollingLoopEvent.OFF) {
            sessions += mutableListOf<NfcEvent>()
        }
        sessions.last() += event
        previousType = type
    }
    return sessions
}

context(registry: PollingFrameNameRegistry)
fun buildPollingExportPayload(
    context: Context,
    scan: Scan,
    settings: AppSettings,
    exportInstant: Instant = Instant.now(),
): String {
    val packageInfo =
        context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(0),
        )

    val deviceInfo =
        JSONObject().apply {
            put("manufacturer", Build.MANUFACTURER)
            put("model", Build.MODEL)
            put("device", Build.DEVICE)
            put("hardware", Build.HARDWARE)
            put("brand", Build.BRAND)
            put("product", Build.PRODUCT)
        }

    val softwareInfo =
        JSONObject().apply {
            put("packageName", context.packageName)
            put("versionName", packageInfo.versionName ?: "")
            put("versionCode", PackageInfoCompat.getLongVersionCode(packageInfo))
            put("sdkInt", Build.VERSION.SDK_INT)
            put("release", Build.VERSION.RELEASE)
            put("codename", Build.VERSION.CODENAME)
            put("build", Build.DISPLAY)
            put("nfcModule", findNfcModuleInfo(context)?.toJson().orJsonNull())
        }

    val payload =
        JSONObject().apply {
            put("exportTime", exportInstant.toString())
            put("deviceInfo", deviceInfo)
            put("softwareInfo", softwareInfo)
            put("settings", settings.toJson())
            put("startTime", scan.startTime.toString())
            put("title", scan.title.orJsonNull())
            put("isBackground", scan.isBackground)
            put("summary", buildScanInfo(scan).toSummaryJson())
            // ScanInfo.fromJson stops reading at the events, so they have to be last.
            put("events", JSONArray(scan.events.map { it.toJson() }))
        }

    return payload.toString(2)
}
