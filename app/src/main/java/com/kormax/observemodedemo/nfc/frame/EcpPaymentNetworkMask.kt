package com.kormax.observemodedemo.nfc.frame

/** Payment networks supported by a transit reader. */
class EcpPaymentNetworkMask(
    val supportsAmex: Boolean,
    val supportsDiscover: Boolean,
    /** Possibly Diners Club. */
    val unknownFlag1: Boolean,
    val supportsMaestro: Boolean,
    val supportsMastercard: Boolean,
    val supportsVisa: Boolean,
    val supportsElectron: Boolean,
    /** Possibly V PAY. */
    val unknownFlag2: Boolean,
    val supportsJcb: Boolean,
    /** Upper 7 bits of the second byte. */
    val unknownBits: Int,
    /** Last 3 bytes. */
    val unknownData: ByteArray,
) {
    init {
        require(unknownData.size == 3) {
            "Unknown data must be exactly 3 bytes, got ${unknownData.size}"
        }
    }

    fun toByteArray(): ByteArray {
        var d0 = 0
        if (supportsAmex) d0 = d0 or 0x01
        if (supportsDiscover) d0 = d0 or 0x02
        if (unknownFlag1) d0 = d0 or 0x04
        if (supportsMaestro) d0 = d0 or 0x08
        if (supportsMastercard) d0 = d0 or 0x10
        if (supportsVisa) d0 = d0 or 0x20
        if (supportsElectron) d0 = d0 or 0x40
        if (unknownFlag2) d0 = d0 or 0x80

        var d1 = unknownBits
        if (supportsJcb) d1 = d1 or 0x01

        return byteArrayOf(d0.toByte(), d1.toByte()) + unknownData
    }

    companion object {
        const val LENGTH = 5

        fun fromByteArray(data: ByteArray): EcpPaymentNetworkMask {
            require(data.size == LENGTH) {
                "Payment network mask must be exactly 5 bytes, got ${data.size}"
            }
            val d0 = data[0].toInt() and 0xFF
            val d1 = data[1].toInt() and 0xFF

            return EcpPaymentNetworkMask(
                supportsAmex = d0 and 0x01 != 0,
                supportsDiscover = d0 and 0x02 != 0,
                unknownFlag1 = d0 and 0x04 != 0,
                supportsMaestro = d0 and 0x08 != 0,
                supportsMastercard = d0 and 0x10 != 0,
                supportsVisa = d0 and 0x20 != 0,
                supportsElectron = d0 and 0x40 != 0,
                unknownFlag2 = d0 and 0x80 != 0,
                supportsJcb = d1 and 0x01 != 0,
                unknownBits = d1 and 0xFE,
                unknownData = data.copyOfRange(2, LENGTH),
            )
        }
    }
}
