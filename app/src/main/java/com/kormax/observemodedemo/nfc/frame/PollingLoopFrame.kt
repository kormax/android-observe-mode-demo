package com.kormax.observemodedemo.nfc.frame

import android.nfc.cardemulation.PollingFrame

/** Parsed form of a polling frame. */
sealed class PollingLoopFrame {
    /** Name of the command, such as "WUPA" or "SENSF". */
    abstract val displayName: String

    /** [displayName] with the kind of content, such as "ECP2", "TRANSIT". */
    open val nameComponents: List<String>
        get() = listOf(displayName)

    abstract fun toByteArray(): ByteArray

    companion object {
        /** Parses a frame of a [type] defined in [PollingFrame], dropping corrupted extra bytes. */
        fun parse(type: Int, data: ByteArray): PollingLoopFrame =
            when (type) {
                PollingFrame.POLLING_LOOP_TYPE_F -> NfcFFrame.fromByteArray(data)
                PollingFrame.POLLING_LOOP_TYPE_B ->
                    EcpFrame.fromByteArray(data)
                        ?: NfcBFrame.fromByteArray(data)
                        ?: NfcAFrame.fromByteArray(data)
                else ->
                    EcpFrame.fromByteArray(data)
                        ?: NfcAFrame.fromByteArray(data)
                        ?: NfcBFrame.fromByteArray(data)
            }?.takeIf { isReportedAs(type, it) } ?: parseCorrupted(type, data) ?: UnknownFrame(data)

        /** Android detects standard requests, and always reports them with their own type. */
        private fun isReportedAs(type: Int, frame: PollingLoopFrame): Boolean =
            when (frame) {
                NfcAFrame.Reqa,
                NfcAFrame.Wupa -> type == PollingFrame.POLLING_LOOP_TYPE_A
                is NfcBFrame.Request -> type == PollingFrame.POLLING_LOOP_TYPE_B
                else -> true
            }

        /** Some phones, such as Pixel 7, may report polling frames with extra or missing bytes. */
        private fun parseCorrupted(type: Int, data: ByteArray): PollingLoopFrame? {
            Ecp2Frame.fromCorruptedByteArray(data)?.let {
                return it
            }
            return when {
                data.size < 2 -> null
                type == PollingFrame.POLLING_LOOP_TYPE_A ->
                    NfcAFrame.fromByteArray(data.copyOf(1))?.takeIf {
                        it == NfcAFrame.Reqa || it == NfcAFrame.Wupa
                    }
                type == PollingFrame.POLLING_LOOP_TYPE_B && data.size > NfcBFrame.Request.LENGTH ->
                    NfcBFrame.Request.fromByteArray(data.copyOf(NfcBFrame.Request.LENGTH))
                // Quirk: software ST implementation added length byte to NFC-B frames without CRC
                data.size == 2 && data[0] == 0x01.toByte() ->
                    NfcBFrame.Picopass.fromByteArray(data.copyOfRange(1, 2))
                else -> null
            }
        }
    }
}
