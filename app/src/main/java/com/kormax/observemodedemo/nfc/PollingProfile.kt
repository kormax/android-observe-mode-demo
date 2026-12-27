package com.kormax.observemodedemo.nfc

import androidx.annotation.StringRes
import com.kormax.observemodedemo.PollingLoopEvent
import com.kormax.observemodedemo.R
import com.kormax.observemodedemo.nfc.frame.Ecp1Frame
import com.kormax.observemodedemo.nfc.frame.Ecp2Frame
import com.kormax.observemodedemo.nfc.frame.EcpFrame
import com.kormax.observemodedemo.nfc.frame.NfcAFrame
import com.kormax.observemodedemo.nfc.frame.NfcBFrame
import com.kormax.observemodedemo.nfc.frame.NfcFFrame
import com.kormax.observemodedemo.nfc.frame.PollingLoopFrame

/** Condition on the polling frames that a reader sends. */
enum class PollingProfile(@param:StringRes val label: Int) {
    /** Only WUPA and WUPB, as required by EMV Contactless Level 1. */
    EMV(R.string.polling_profile_emv),
    FELICA(R.string.polling_profile_felica),
    ECP_TRANSIT(R.string.polling_profile_ecp_transit),
    ECP_ACCESS(R.string.polling_profile_ecp_access),
    ECP_VAS(R.string.polling_profile_ecp_vas),
    ECP(R.string.polling_profile_ecp),
    NFC_A(R.string.polling_profile_nfc_a),
    NFC_B(R.string.polling_profile_nfc_b),
    NFC_F(R.string.polling_profile_nfc_f),
    /** Any frame that Android reports as type U. */
    UNKNOWN(R.string.polling_profile_unknown);

    /** Returns whether [events] of one reader match, regardless of their order. */
    fun matches(events: Collection<PollingLoopEvent>): Boolean {
        val frames =
            events.filterNot { it.isFieldEvent }.map { PollingLoopFrame.parse(it.type, it.data) }
        return when (this) {
            EMV ->
                frames.any { it == NfcAFrame.Wupa } &&
                    frames.any { it is NfcBFrame.Wupb } &&
                    frames.all { it == NfcAFrame.Wupa || it is NfcBFrame.Wupb }
            FELICA -> frames.any { it is NfcFFrame.PollingCommand && !it.systemCode.isWildcard }
            ECP_TRANSIT ->
                frames.any {
                    it is Ecp2Frame.Transit ||
                        it is Ecp1Frame && it.tci.value shr 16 == ECP1_TRANSIT
                }
            ECP_ACCESS ->
                frames.any {
                    it is Ecp2Frame.Access || it is Ecp1Frame && it.tci.value shr 16 in ecp1Access
                }
            ECP_VAS -> frames.any { it is Ecp1Frame && it.tci.value in ecp1Vas }
            ECP -> frames.any { it is EcpFrame }
            NFC_A -> events.any { it.type == PollingLoopEvent.A }
            NFC_B ->
                // Some phones, such as Pixel 9a, may report ECP frames as type B.
                events.any {
                    it.type == PollingLoopEvent.B &&
                        PollingLoopFrame.parse(it.type, it.data) !is EcpFrame
                }
            NFC_F -> events.any { it.type == PollingLoopEvent.F }
            UNKNOWN -> events.any { it.type == PollingLoopEvent.UNKNOWN }
        }
    }

    private companion object {
        /** First byte of the TCI. */
        const val ECP1_TRANSIT = 0x03
        val ecp1Access = setOf(0x01, 0x02, 0x20, 0x82)

        /** VAS_OR_PAYMENT, VAS_AND_PAYMENT and VAS_ONLY. */
        val ecp1Vas = 0x000000..0x000002
    }
}
