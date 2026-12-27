package com.kormax.observemodedemo.nfc.frame

/** Terminal Capabilities Identifier of an ECP frame. */
data class EcpTci(val value: Int) {
    fun toByteArray(): ByteArray =
        byteArrayOf((value shr 16).toByte(), (value shr 8).toByte(), value.toByte())

    fun toHexString(): String = toByteArray().toHexString().uppercase()

    companion object {
        const val LENGTH = 3

        fun fromByteArray(data: ByteArray): EcpTci {
            require(data.size == LENGTH) { "TCI must be exactly 3 bytes, got ${data.size}" }
            return EcpTci(data.toHexString().hexToInt())
        }
    }
}
