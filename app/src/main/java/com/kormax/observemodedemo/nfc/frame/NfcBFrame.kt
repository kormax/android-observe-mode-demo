package com.kormax.observemodedemo.nfc.frame

sealed class NfcBFrame(
    override val displayName: String,
) : PollingLoopFrame() {
    /** ISO14443-3B request. */
    sealed class Request(
        displayName: String,
        private val isWakeUp: Boolean,
        /** Application Family Identifier, 0 for all families. */
        val afi: Byte,
        val slotCount: SlotCount,
        val supportsExtendedAtqb: Boolean,
        /** Upper 3 bits of the PARAM byte. */
        val reservedBits: Int,
    ) : NfcBFrame(displayName) {
        override fun toByteArray(): ByteArray {
            var param = slotCount.value or reservedBits
            if (isWakeUp) param = param or 0x08
            if (supportsExtendedAtqb) param = param or 0x10
            return byteArrayOf(COMMAND, afi, param.toByte())
        }

        /** [numberOfSlots] is null if the value is unknown. */
        sealed class SlotCount(open val value: Int, val numberOfSlots: Int?) {
            data object Slot1 : SlotCount(0, 1)

            data object Slot2 : SlotCount(1, 2)

            data object Slot4 : SlotCount(2, 4)

            data object Slot8 : SlotCount(3, 8)

            data object Slot16 : SlotCount(4, 16)

            data class Unknown(override val value: Int) : SlotCount(value, null)

            companion object {
                val entries: List<SlotCount> by lazy { listOf(Slot1, Slot2, Slot4, Slot8, Slot16) }

                private val knownByValue: Map<Int, SlotCount> by lazy {
                    entries.associateBy { it.value }
                }

                fun fromValue(value: Int): SlotCount = knownByValue[value] ?: Unknown(value)
            }
        }

        companion object {
            internal const val LENGTH = 3
            private const val COMMAND: Byte = 0x05

            fun fromByteArray(data: ByteArray): Request? {
                if (data.size != LENGTH || data[0] != COMMAND) return null
                val afi = data[1]
                val param = data[2].toInt() and 0xFF
                val slotCount = SlotCount.fromValue(param and 0x07)
                val supportsExtendedAtqb = param and 0x10 != 0
                val reservedBits = param and 0xE0
                return if (param and 0x08 != 0) {
                    Wupb(afi, slotCount, supportsExtendedAtqb, reservedBits)
                } else {
                    Reqb(afi, slotCount, supportsExtendedAtqb, reservedBits)
                }
            }
        }
    }

    class Reqb(
        afi: Byte,
        slotCount: Request.SlotCount,
        supportsExtendedAtqb: Boolean,
        reservedBits: Int,
    ) :
        Request(
            displayName = "REQB",
            isWakeUp = false,
            afi,
            slotCount,
            supportsExtendedAtqb,
            reservedBits,
        )

    class Wupb(
        afi: Byte,
        slotCount: Request.SlotCount,
        supportsExtendedAtqb: Boolean,
        reservedBits: Int,
    ) :
        Request(
            displayName = "WUPB",
            isWakeUp = true,
            afi,
            slotCount,
            supportsExtendedAtqb,
            reservedBits,
        )

    class Hltb(val pupi: ByteArray) : NfcBFrame("HLTB") {
        init {
            require(pupi.size == 4) { "PUPI must be exactly 4 bytes, got ${pupi.size}" }
        }

        override fun toByteArray(): ByteArray = byteArrayOf(COMMAND) + pupi

        companion object {
            private const val COMMAND: Byte = 0x50
            private const val LENGTH = 5

            fun fromByteArray(data: ByteArray): Hltb? =
                if (data.size == LENGTH && data[0] == COMMAND) Hltb(data.copyOfRange(1, LENGTH))
                else null
        }
    }

    /** Innovatron (Type B'). */
    class Apgen(
        /** Lower 4 bits of the V&T address byte. */
        val couplerAddress: Int,
        /** Lower 6 bits of the OccuPar byte. */
        val occupancyParameter: Int,
        val isShortApgen: Boolean,
        val isBpsk: Boolean,
        /** Null if the reader does not send it. */
        val configuration: Configuration?,
    ) : NfcBFrame("APGEN") {
        override fun toByteArray(): ByteArray {
            var occuPar = occupancyParameter
            if (isShortApgen) occuPar = occuPar or 0x40
            if (isBpsk) occuPar = occuPar or 0x80
            val content = byteArrayOf(couplerAddress.toByte(), COMMAND, occuPar.toByte())
            return configuration?.let { content + it.toByte() } ?: content
        }

        data class Configuration(
            val isAtrRequested: Boolean,
            /** Lower 7 bits. */
            val reservedBits: Int,
        ) {
            fun toByte(): Byte =
                (if (isAtrRequested) reservedBits or 0x80 else reservedBits).toByte()

            companion object {
                fun fromByte(value: Byte): Configuration {
                    val bits = value.toInt() and 0xFF
                    return Configuration(
                        isAtrRequested = bits and 0x80 != 0,
                        reservedBits = bits and 0x7F,
                    )
                }
            }
        }

        companion object {
            private const val COMMAND: Byte = 0x0B

            fun fromByteArray(data: ByteArray): Apgen? {
                // Card address in the upper 4 bits is always 0 in APGEN.
                if (data.size !in 3..4 || data[0] !in 0x00..0x0F || data[1] != COMMAND) return null
                val occuPar = data[2].toInt() and 0xFF
                return Apgen(
                    couplerAddress = data[0].toInt(),
                    occupancyParameter = occuPar and 0x3F,
                    isShortApgen = occuPar and 0x40 != 0,
                    isBpsk = occuPar and 0x80 != 0,
                    configuration = data.getOrNull(3)?.let(Configuration::fromByte),
                )
            }
        }
    }

    /** ST SRX. */
    data object Initiate : NfcBFrame("INITIATE") {
        override fun toByteArray(): ByteArray = byteArrayOf(0x06, 0x00)
    }

    /** ASK CTX. */
    data object Reqt : NfcBFrame("REQT") {
        override fun toByteArray(): ByteArray = byteArrayOf(0x10)
    }

    sealed class Xerox(displayName: String, private val command: Byte) : NfcBFrame(displayName) {
        override fun toByteArray(): ByteArray = byteArrayOf(command, 0x37, 0x21)

        data object Wup1 : Xerox("XEROX_WUP1", 0x0D)

        data object Wup2 : Xerox("XEROX_WUP2", 0x5D)
    }

    /** Picopass, based on Type B (legacy) and V. Does not use proper CRC. */
    sealed class Picopass(
        displayName: String,
        private val command: Byte,
    ) : NfcBFrame(displayName) {
        override fun toByteArray(): ByteArray = byteArrayOf(command)

        /** Wakeup command. */
        data object Actall : Picopass("ACTALL", ACTALL)

        /** Anticollision command. */
        data object Identify : Picopass("IDENTIFY", IDENTIFY)

        companion object {
            private const val ACTALL: Byte = 0x0A
            private const val IDENTIFY: Byte = 0x0C

            fun fromByteArray(data: ByteArray): Picopass? =
                when (data.singleOrNull()) {
                    ACTALL -> Actall
                    IDENTIFY -> Identify
                    else -> null
                }
        }
    }

    companion object {
        private val known: List<NfcBFrame> by lazy {
            listOf(Initiate, Reqt, Xerox.Wup1, Xerox.Wup2)
        }

        fun fromByteArray(data: ByteArray): NfcBFrame? =
            known.find { it.toByteArray().contentEquals(data) }
                ?: Request.fromByteArray(data)
                ?: Hltb.fromByteArray(data)
                ?: Apgen.fromByteArray(data)
                ?: Picopass.fromByteArray(data)
    }
}
