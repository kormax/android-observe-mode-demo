package com.kormax.observemodedemo.nfc.frame

/** Polling Loop Annotation or another unknown polling frame. */
class UnknownFrame(val data: ByteArray) : PollingLoopFrame() {
    override val displayName = "PLA"

    override fun toByteArray(): ByteArray = data
}
