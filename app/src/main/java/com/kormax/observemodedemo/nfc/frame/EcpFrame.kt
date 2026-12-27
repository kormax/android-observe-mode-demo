package com.kormax.observemodedemo.nfc.frame

/** Apple Enhanced Contactless Polling (ECP) frame. */
sealed class EcpFrame : PollingLoopFrame() {
    companion object {
        protected const val HEADER: Byte = 0x6A

        fun fromByteArray(data: ByteArray): EcpFrame? =
            Ecp1Frame.fromByteArray(data) ?: Ecp2Frame.fromByteArray(data)
    }
}
