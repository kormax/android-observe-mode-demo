package com.kormax.observemodedemo.nfc.frame

@JvmInline
value class FeliCaSystemCode(val value: Int) {
    /** Whether both bytes are FF, which matches any system code. */
    val isWildcard: Boolean
        get() = value == 0xFFFF

    /** Whether exactly one of the bytes is FF, which matches any value. */
    val isPartialWildcard: Boolean
        get() = (value shr 8 == 0xFF) != (value and 0xFF == 0xFF)

    fun toByteArray(): ByteArray = byteArrayOf((value shr 8).toByte(), value.toByte())

    fun toHexString(): String = toByteArray().toHexString().uppercase()

    companion object {
        fun fromByteArray(data: ByteArray): FeliCaSystemCode {
            require(data.size == 2) { "System code must be exactly 2 bytes, got ${data.size}" }
            return FeliCaSystemCode(
                ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF),
            )
        }
    }
}
