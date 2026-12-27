package com.kormax.observemodedemo.nfc.frame

/** FeliCa command without the length byte. */
sealed class NfcFFrame(
    val code: FeliCaCommandCode,
    override val displayName: String,
) : PollingLoopFrame() {
    class PollingCommand(
        val systemCode: FeliCaSystemCode,
        val requestCode: RequestCode,
        val timeSlot: TimeSlot,
    ) : NfcFFrame(POLLING, "SENSF") {
        override fun toByteArray(): ByteArray =
            code.toByteArray() + systemCode.toByteArray() + requestCode.value + timeSlot.value

        /** Data requested in addition to IDm and PMm. */
        sealed class RequestCode(open val value: Byte) {
            data object NoRequest : RequestCode(0x00)

            data object SystemCodeRequest : RequestCode(0x01)

            data object CommunicationPerformanceRequest : RequestCode(0x02)

            data class Unknown(override val value: Byte) : RequestCode(value)

            companion object {
                val entries: List<RequestCode> by lazy {
                    listOf(NoRequest, SystemCodeRequest, CommunicationPerformanceRequest)
                }

                private val knownByValue: Map<Byte, RequestCode> by lazy {
                    entries.associateBy { it.value }
                }

                fun fromValue(value: Byte): RequestCode = knownByValue[value] ?: Unknown(value)
            }
        }

        /** [numberOfSlots] is null if the value is unknown. */
        sealed class TimeSlot(open val value: Byte, val numberOfSlots: Int?) {
            data object Slot1 : TimeSlot(0x00, 1)

            data object Slot2 : TimeSlot(0x01, 2)

            data object Slot4 : TimeSlot(0x03, 4)

            data object Slot8 : TimeSlot(0x07, 8)

            data object Slot16 : TimeSlot(0x0F, 16)

            data class Unknown(override val value: Byte) : TimeSlot(value, null)

            companion object {
                val entries: List<TimeSlot> by lazy {
                    listOf(Slot1, Slot2, Slot4, Slot8, Slot16)
                }

                private val knownByValue: Map<Byte, TimeSlot> by lazy {
                    entries.associateBy { it.value }
                }

                fun fromValue(value: Byte): TimeSlot = knownByValue[value] ?: Unknown(value)
            }
        }

        companion object {
            const val MIN_LENGTH = 5

            fun fromByteArray(data: ByteArray): PollingCommand? {
                if (data.size < MIN_LENGTH || FeliCaCommandCode.fromByteArray(data) != POLLING) {
                    return null
                }
                return PollingCommand(
                    systemCode = FeliCaSystemCode.fromByteArray(data.copyOfRange(1, 3)),
                    requestCode = RequestCode.fromValue(data[3]),
                    timeSlot = TimeSlot.fromValue(data[4]),
                )
            }
        }
    }

    /** Polling command of the FeliCa SEAC protocol. */
    class SeacPollingCommand(
        val selector: Byte,
        /** Null if the reader does not send it. */
        val timeSlot: Byte?,
    ) : NfcFFrame(POLLING, "SENSF") {
        override val nameComponents = listOf(displayName, "SEAC")

        override fun toByteArray(): ByteArray =
            code.toByteArray() + HEADER + listOfNotNull(selector, timeSlot).toByteArray()

        companion object {
            const val MIN_LENGTH = 4
            private val HEADER = byteArrayOf(0x01, 0x01)

            fun fromByteArray(data: ByteArray): SeacPollingCommand? {
                if (data.size < MIN_LENGTH || FeliCaCommandCode.fromByteArray(data) != POLLING) {
                    return null
                }
                if (!data.copyOfRange(1, 3).contentEquals(HEADER)) return null
                // A regular Polling has a request code in place of the selector.
                val selector = data[3].toInt() and 0xFF
                if (selector != 0x01 && selector < 0x0F) return null
                return SeacPollingCommand(selector = data[3], timeSlot = data.getOrNull(4))
            }
        }
    }

    /** Command with [data] that is not parsed. */
    class OtherCommand(
        code: FeliCaCommandCode,
        val data: ByteArray,
    ) : NfcFFrame(code, code.name ?: "FELICA") {
        override val nameComponents
            get() = listOfNotNull(displayName, code.toHexString().takeIf { code.name == null })

        override fun toByteArray(): ByteArray = code.toByteArray() + data

        companion object {
            fun fromByteArray(data: ByteArray): OtherCommand {
                val code = FeliCaCommandCode.fromByteArray(data)
                return OtherCommand(code, data.copyOfRange(code.toByteArray().size, data.size))
            }
        }
    }

    companion object {
        private val POLLING = FeliCaCommandCode(0x00)

        fun fromByteArray(data: ByteArray): NfcFFrame? {
            if (data.isEmpty()) return null
            return SeacPollingCommand.fromByteArray(data)
                ?: PollingCommand.fromByteArray(data)
                ?: OtherCommand.fromByteArray(data)
        }
    }
}
