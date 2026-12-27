package com.kormax.observemodedemo.nfc.frame

sealed class NfcAFrame(
    override val displayName: String,
    private val command: ByteArray,
) : PollingLoopFrame() {
    override fun toByteArray(): ByteArray = command

    data object Reqa : NfcAFrame("REQA", byteArrayOf(0x26))

    data object Wupa : NfcAFrame("WUPA", byteArrayOf(0x52))

    /** ISO14443-3A request for the timeslot method. */
    data object ReqaT : NfcAFrame("REQA_T", byteArrayOf(0x35))

    // SLP_REQ shouldn't be sent at discovery if nothing was found, but some readers do nonetheless
    data object Hlta : NfcAFrame("HLTA", byteArrayOf(0x50, 0x00))

    sealed class MagSafe(
        displayName: String,
        command: Byte,
    ) : NfcAFrame(displayName, byteArrayOf(command)) {
        data object Wupa1 : MagSafe("MAGSAFE_WUPA_1", 0x7A)

        data object Wupa2 : MagSafe("MAGSAFE_WUPA_2", 0x7B)

        data object Wupa3 : MagSafe("MAGSAFE_WUPA_3", 0x7C)

        data object Wupa4 : MagSafe("MAGSAFE_WUPA_4", 0x7D)
    }

    /** Mifare magic card wakeup. */
    sealed class MagicCard(
        displayName: String,
        command: Byte,
    ) : NfcAFrame(displayName, byteArrayOf(command)) {
        data object Wupc1 : MagicCard("WUPC1", 0x40)

        data object Wupc2 : MagicCard("WUPC2", 0x43)

        data object GdmWupc1 : MagicCard("WUPC1", 0x20) {
            override val nameComponents = listOf(displayName, "GDM")
        }

        data object GdmWupc2 : MagicCard("WUPC2", 0x23) {
            override val nameComponents = listOf(displayName, "GDM")
        }
    }

    /** LTO cartridge memory request. */
    sealed class Lto(
        displayName: String,
        command: Byte,
    ) : NfcAFrame(displayName, byteArrayOf(command)) {
        data object ReqStandard : Lto("LTO_REQ_STANDARD", 0x45)

        data object ReqAll : Lto("LTO_REQ_ALL", 0x4A)
    }

    companion object {
        private val known: List<NfcAFrame> by lazy {
            listOf(
                Reqa,
                Wupa,
                ReqaT,
                Hlta,
                MagSafe.Wupa1,
                MagSafe.Wupa2,
                MagSafe.Wupa3,
                MagSafe.Wupa4,
                MagicCard.Wupc1,
                MagicCard.Wupc2,
                MagicCard.GdmWupc1,
                MagicCard.GdmWupc2,
                Lto.ReqStandard,
                Lto.ReqAll,
            )
        }

        fun fromByteArray(data: ByteArray): NfcAFrame? = known.find {
            it.command.contentEquals(data)
        }
    }
}
