package com.kormax.observemodedemo.nfc.frame

class Ecp1Frame(val tci: EcpTci) : EcpFrame() {
    override val displayName = "ECP1"

    override fun toByteArray(): ByteArray = byteArrayOf(HEADER, VERSION) + tci.toByteArray()

    companion object {
        private const val VERSION: Byte = 0x01
        private const val MIN_LENGTH = 5

        fun fromByteArray(data: ByteArray): Ecp1Frame? {
            if (data.size < MIN_LENGTH || data[0] != HEADER || data[1] != VERSION) return null
            return Ecp1Frame(EcpTci.fromByteArray(data.copyOfRange(2, MIN_LENGTH)))
        }
    }
}
