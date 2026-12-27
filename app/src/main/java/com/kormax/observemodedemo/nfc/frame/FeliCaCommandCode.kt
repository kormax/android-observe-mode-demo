package com.kormax.observemodedemo.nfc.frame

/** FeliCa command code, two bytes long if it starts with C0 or above. */
@JvmInline
value class FeliCaCommandCode(val value: Int) {
    /** Null if the value is unknown. */
    val name: String?
        get() = names[value]

    fun toByteArray(): ByteArray =
        if (value > 0xFF) {
            byteArrayOf((value shr 8).toByte(), value.toByte())
        } else {
            byteArrayOf(value.toByte())
        }

    fun toHexString(): String = toByteArray().toHexString().uppercase()

    companion object {
        /** Reads the code from the start of [data]. */
        fun fromByteArray(data: ByteArray): FeliCaCommandCode {
            require(data.isNotEmpty()) { "Command must contain at least 1 byte" }
            val first = data[0].toInt() and 0xFF
            if (first < 0xC0 || data.size == 1) return FeliCaCommandCode(first)
            return FeliCaCommandCode((first shl 8) or (data[1].toInt() and 0xFF))
        }

        private val names =
            mapOf(
                0x02 to "REQUEST_SERVICE",
                0x04 to "REQUEST_RESPONSE",
                0x06 to "READ_WITHOUT_ENCRYPTION",
                0x08 to "WRITE_WITHOUT_ENCRYPTION",
                0x0A to "SEARCH_SERVICE_CODE",
                0x0C to "REQUEST_SYSTEM_CODE",
                0x0E to "REQUEST_BLOCK_INFORMATION",
                0x10 to "AUTHENTICATION1",
                0x12 to "AUTHENTICATION2",
                0x14 to "READ_SECURE",
                0x16 to "WRITE_SECURE",
                0x1A to "REQUEST_CODE_LIST",
                0x1E to "REQUEST_BLOCK_INFORMATION_EX",
                0x20 to "SET_PARAMETER",
                0x22 to "GET_CONTAINER_ISSUE_INFORMATION",
                0x24 to "GET_AREA_INFORMATION",
                0x28 to "GET_NODE_PROPERTY",
                0x2E to "GET_CONTAINER_PROPERTY",
                0x32 to "REQUEST_SERVICE_V2",
                0x34 to "INTERNAL_AUTHENTICATE_AND_READ",
                0x36 to "EXTERNAL_AUTHENTICATE_AND_WRITE",
                0x38 to "GET_SYSTEM_STATUS",
                0x3A to "REQUEST_PRODUCT_INFORMATION",
                0x3C to "REQUEST_SPECIFICATION_VERSION",
                0x3E to "RESET_MODE",
                0x40 to "AUTHENTICATION1_V2",
                0x42 to "AUTHENTICATION2_V2",
                0x44 to "READ_SECURE_V2",
                0x46 to "WRITE_SECURE_V2",
                0x48 to "DELETE_KEY",
                0x4C to "UPDATE_RANDOM_ID",
                0x52 to "REGISTER_AREA_V2",
                0x54 to "REGISTER_SERVICE_V2",
                0x56 to "REGISTER_ISSUE_ID_EX_V2",
                0x58 to "SEPARATE_SYSTEM_V2",
                0x5C to "DELETE_NODE_V2",
                0x5E to "CHANGE_SYSTEM_BLOCK_V2",
                0x70 to "GET_CONTAINER_ID",
                0x78 to "SET_NODE_PROPERTY",
                0x80 to "REGISTER_ISSUE_ID",
                0x82 to "REGISTER_AREA",
                0x84 to "REGISTER_SERVICE",
                0x86 to "REGISTER_ISSUE_ID_EX",
                0x88 to "SEPARATE_SYSTEM",
                0x8E to "CHANGE_SYSTEM_BLOCK",
                0x90 to "REGISTER_MANUFACTURE_ID",
                0x92 to "SELF_DIAGNOSIS",
                // Mobile devices
                0xA4 to "CHANGE_ACTIVE_INTERFACE",
                0xA8 to "RESET_INTERFACE",
                // FeliCa Ad-hoc Link Protocol (FALP)
                0xAA to "PROPOSE_ADHOC",
                0xAC to "START_ADHOC_MODE",
                0xAE to "FALP_TERMINATE_ADHOC",
                0xB0 to "PUSH",
                0xBC to "FALP_TRANSMIT_DATA",
                // DCK encapsulation
                0xC200 to "DCK_ENCAPSULATION_CAPDU_DATA",
                0xC201 to "DCK_ENCAPSULATION_CAPDU_DATA_CHAINED",
                0xC210 to "DCK_ENCAPSULATION_RW_ACK",
                0xC220 to "DCK_ENCAPSULATION_NACK",
                // Mobile FeliCa secure session
                0xC811 to "MOBILE_SECURE_SESSION_CONFIGURE",
                0xC812 to "MOBILE_SECURE_SESSION_READ",
                0xC817 to "MOBILE_SECURE_SESSION_GET_STATUS",
                0xC819 to "MOBILE_SECURE_SESSION_START",
                // Mobile FeliCa Client, wired interface
                0xCC01 to "SET_PRIVACY_FLAG",
                0xCC02 to "REQUEST_MASKED_CODE_LIST",
                0xCC12 to "TURN_OFF_RF_POWER",
                0xCC13 to "SET_BAUD_RATE",
                0xF803 to "SET_RF_CHIP_REGISTER",
                0xF804 to "GET_RF_CHIP_REGISTER",
                // NFC-DEP
                0xD400 to "NFC_DEP_ATR",
                0xD404 to "NFC_DEP_PSL",
                0xD406 to "NFC_DEP_DEP",
                0xD408 to "NFC_DEP_DSL",
                0xD40A to "NFC_DEP_RLS",
                // JIS X 6319-4
                0xD600 to "ATTR",
                0xD602 to "HLT",
                0xD604 to "WUP",
                // Other
                0xF000 to "ECHO",
                0xFE05 to "GET_FILESYSTEM_DATA",
            )
    }
}
