package com.kormax.observemodedemo.nfc

import android.nfc.cardemulation.CardEmulation
import android.os.SystemClock
import com.kormax.observemodedemo.nfc.frame.PollingFrameNameRegistry
import org.json.JSONException
import org.json.JSONObject

/** Event reported by [CardEmulation.NfcEventCallback]. */
class CardEmulationEvent(
    val type: Type,
    override val at: Long = SystemClock.elapsedRealtimeNanos(),
    override val delta: Long = -1,
) : NfcEvent {
    sealed interface Type {
        data class ObserveModeStateChanged(val isEnabled: Boolean) : Type

        data class RemoteFieldChanged(val isDetected: Boolean) : Type

        /** [state] is one of the `NfcAdapter.STATE_*` constants. */
        data class NfcStateChanged(val state: Int) : Type

        data class AidConflictOccurred(val aid: String) : Type

        data class AidNotRouted(val aid: String) : Type

        data class OffHostAidSelected(val aid: String, val offHostSecureElement: String) : Type

        /** [errorType] is one of the `CardEmulation.NFC_INTERNAL_ERROR_*` constants. */
        data class InternalErrorReported(val errorType: Int) : Type
    }

    override val isFieldEvent: Boolean
        get() = type is Type.RemoteFieldChanged

    override val isReaderActivity: Boolean
        get() =
            type is Type.AidConflictOccurred ||
                type is Type.AidNotRouted ||
                type is Type.OffHostAidSelected

    override fun withDelta(delta: Long) = CardEmulationEvent(type, at, delta)

    context(registry: PollingFrameNameRegistry)
    override fun toJson(): JSONObject {
        val json = JSONObject().put("arrivalTimestamp", at / 1_000).put("delta", delta)
        return when (type) {
            is Type.ObserveModeStateChanged ->
                json.put("eventType", "ObserveModeStateChanged").put("isEnabled", type.isEnabled)
            is Type.RemoteFieldChanged ->
                json.put("eventType", "RemoteFieldChanged").put("isDetected", type.isDetected)
            is Type.NfcStateChanged ->
                json.put("eventType", "NfcStateChanged").put("state", type.state)
            is Type.AidConflictOccurred ->
                json.put("eventType", "AidConflictOccurred").put("aid", type.aid)
            is Type.AidNotRouted -> json.put("eventType", "AidNotRouted").put("aid", type.aid)
            is Type.OffHostAidSelected ->
                json
                    .put("eventType", "OffHostAidSelected")
                    .put("aid", type.aid)
                    .put("offHostSecureElement", type.offHostSecureElement)
            is Type.InternalErrorReported ->
                json.put("eventType", "InternalErrorReported").put("errorType", type.errorType)
        }
    }

    companion object {
        fun fromJson(json: JSONObject) =
            CardEmulationEvent(
                type =
                    when (val eventType = json.getString("eventType")) {
                        "ObserveModeStateChanged" ->
                            Type.ObserveModeStateChanged(json.getBoolean("isEnabled"))
                        "RemoteFieldChanged" ->
                            Type.RemoteFieldChanged(json.getBoolean("isDetected"))
                        "NfcStateChanged" -> Type.NfcStateChanged(json.getInt("state"))
                        "AidConflictOccurred" -> Type.AidConflictOccurred(json.getString("aid"))
                        "AidNotRouted" -> Type.AidNotRouted(json.getString("aid"))
                        "OffHostAidSelected" ->
                            Type.OffHostAidSelected(
                                json.getString("aid"),
                                json.getString("offHostSecureElement"),
                            )
                        "InternalErrorReported" ->
                            Type.InternalErrorReported(json.getInt("errorType"))
                        else -> throw JSONException("Unknown event type $eventType")
                    },
                at = json.getLong("arrivalTimestamp") * 1_000,
                delta = json.getLong("delta"),
            )
    }
}
