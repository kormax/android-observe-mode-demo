package com.kormax.observemodedemo.nfc.frame

sealed class Ecp2Frame(
    val configuration: Configuration,
    val type: Byte,
    val subtype: Byte,
) : EcpFrame() {
    override val displayName
        get() = "ECP2"

    override val nameComponents
        get() = listOf(displayName) + contentNameComponents

    protected abstract val contentNameComponents: List<String>

    protected abstract fun dataToByteArray(): ByteArray

    override fun toByteArray(): ByteArray =
        byteArrayOf(HEADER, VERSION, configuration.toByte(), type, subtype) + dataToByteArray()

    /** Tells Apple devices to ignore the field. */
    class Ignore(
        configuration: Configuration,
        val data: ByteArray,
    ) : Ecp2Frame(configuration, SPECIAL, IGNORE) {
        override val contentNameComponents = listOf("IGNORE")

        override fun dataToByteArray(): ByteArray = data
    }

    class Transit(
        configuration: Configuration,
        subtype: Byte,
        val tci: EcpTci,
        /** Null if the data is too short for it. */
        val openLoopPaymentMask: EcpPaymentNetworkMask?,
        /** Data after the mask, or after the TCI if there is no mask. */
        val data: ByteArray,
    ) : Ecp2Frame(configuration, TRANSIT, subtype) {
        override val contentNameComponents = listOf("TRANSIT")

        override fun dataToByteArray(): ByteArray =
            tci.toByteArray() + (openLoopPaymentMask?.toByteArray() ?: ByteArray(0)) + data

        companion object {
            private const val MASK_END = EcpTci.LENGTH + EcpPaymentNetworkMask.LENGTH

            fun fromByteArray(
                configuration: Configuration,
                subtype: Byte,
                data: ByteArray,
            ): Transit? {
                if (data.size < EcpTci.LENGTH) return null
                val hasMask = data.size >= MASK_END
                return Transit(
                    configuration = configuration,
                    subtype = subtype,
                    tci = EcpTci.fromByteArray(data.copyOf(EcpTci.LENGTH)),
                    openLoopPaymentMask =
                        if (hasMask) {
                            EcpPaymentNetworkMask.fromByteArray(
                                data.copyOfRange(EcpTci.LENGTH, MASK_END),
                            )
                        } else {
                            null
                        },
                    data = data.copyOfRange(if (hasMask) MASK_END else EcpTci.LENGTH, data.size),
                )
            }
        }
    }

    class Access(
        configuration: Configuration,
        val accessSubtype: Subtype,
        val tci: EcpTci,
        /** Data after the TCI. */
        val data: ByteArray,
    ) : Ecp2Frame(configuration, ACCESS, accessSubtype.value) {
        /** Null if the subtype does not use it or the reader does not send it. */
        val readerGroupIdentifier: ByteArray?
            get() = data.takeIf { accessSubtype.usesReaderId && it.isNotEmpty() }

        val isReaderIdPresent: Boolean
            get() = readerGroupIdentifier != null

        override val contentNameComponents
            get() = listOf("ACCESS") + accessSubtype.nameComponents

        override fun dataToByteArray(): ByteArray = tci.toByteArray() + data

        sealed class Subtype(
            open val value: Byte,
            /** Whether Apple devices read the data after the TCI as a reader ID. */
            open val usesReaderId: Boolean,
            val nameComponents: List<String>,
        ) {
            data object University : Subtype(0x00, false, listOf("UNIVERSITY"))

            data class Automotive(
                override val value: Byte,
                val isPairing: Boolean,
                override val usesReaderId: Boolean,
            ) :
                Subtype(
                    value,
                    usesReaderId,
                    listOfNotNull("AUTOMOTIVE", "PAIRING".takeIf { isPairing }),
                )

            data class Unknown(
                override val value: Byte,
                override val usesReaderId: Boolean = false,
            ) : Subtype(value, usesReaderId, emptyList())

            companion object {
                val entries: List<Subtype> by lazy {
                    listOf(
                        University,
                        Automotive(0x01, isPairing = false, usesReaderId = false),
                        Unknown(0x04, usesReaderId = true),
                        Automotive(0x05, isPairing = false, usesReaderId = true),
                        // Currently used for home keys (HomeKey and Aliro).
                        Unknown(0x06, usesReaderId = true),
                        Unknown(0x07, usesReaderId = true),
                        Automotive(0x08, isPairing = false, usesReaderId = false),
                        Automotive(0x09, isPairing = true, usesReaderId = false),
                        Automotive(0x0A, isPairing = false, usesReaderId = true),
                        Automotive(0x0B, isPairing = true, usesReaderId = true),
                    )
                }

                private val knownByValue: Map<Byte, Subtype> by lazy {
                    entries.associateBy { it.value }
                }

                fun fromValue(value: Byte): Subtype = knownByValue[value] ?: Unknown(value)
            }
        }

        companion object {
            fun fromByteArray(
                configuration: Configuration,
                subtype: Byte,
                data: ByteArray,
            ): Access? {
                if (data.size < EcpTci.LENGTH) return null
                return Access(
                    configuration = configuration,
                    accessSubtype = Subtype.fromValue(subtype),
                    tci = EcpTci.fromByteArray(data.copyOf(EcpTci.LENGTH)),
                    data = data.copyOfRange(EcpTci.LENGTH, data.size),
                )
            }
        }
    }

    class Identity(
        configuration: Configuration,
        subtype: Byte,
        val data: ByteArray,
    ) : Ecp2Frame(configuration, IDENTITY, subtype) {
        override val contentNameComponents = listOf("IDENTITY")

        override fun dataToByteArray(): ByteArray = data
    }

    sealed class Handover(
        configuration: Configuration,
        subtype: Byte,
    ) : Ecp2Frame(configuration, HANDOVER, subtype) {
        /** [data] is filled with zeroes. */
        class AirDrop(
            configuration: Configuration,
            subtype: Byte,
            val data: ByteArray,
        ) : Handover(configuration, subtype) {
            override val contentNameComponents = listOf("AIRDROP")

            override fun dataToByteArray(): ByteArray = AIRDROP_TCI.toByteArray() + data
        }

        class NameDrop(
            configuration: Configuration,
            subtype: Byte,
            val bleMacAddress: ByteArray,
        ) : Handover(configuration, subtype) {
            override val contentNameComponents = listOf("NAMEDROP")

            override fun dataToByteArray(): ByteArray = NAMEDROP_TCI.toByteArray() + bleMacAddress
        }

        class Unknown(
            configuration: Configuration,
            subtype: Byte,
            val tci: EcpTci,
            val data: ByteArray,
        ) : Handover(configuration, subtype) {
            override val contentNameComponents
                get() = listOf("HANDOVER", tci.toHexString())

            override fun dataToByteArray(): ByteArray = tci.toByteArray() + data
        }

        companion object {
            private val AIRDROP_TCI = EcpTci(0x010000)
            private val NAMEDROP_TCI = EcpTci(0x010001)

            fun fromByteArray(
                configuration: Configuration,
                subtype: Byte,
                data: ByteArray,
            ): Handover? {
                if (data.size < EcpTci.LENGTH) return null
                val tci = EcpTci.fromByteArray(data.copyOf(EcpTci.LENGTH))
                val rest = data.copyOfRange(EcpTci.LENGTH, data.size)
                return when (tci) {
                    AIRDROP_TCI -> AirDrop(configuration, subtype, rest)
                    NAMEDROP_TCI -> NameDrop(configuration, subtype, rest)
                    else -> Unknown(configuration, subtype, tci, rest)
                }
            }
        }
    }

    /** Frame with an unknown type or format. */
    class Unknown(
        configuration: Configuration,
        type: Byte,
        subtype: Byte,
        val data: ByteArray,
    ) : Ecp2Frame(configuration, type, subtype) {
        override val contentNameComponents
            get() = listOf("UNKNOWN", type.toHexString().uppercase())

        override fun dataToByteArray(): ByteArray = data
    }

    data class Configuration(
        val isAutomaticPassPresentment: Boolean,
        val isAuthenticationNotRequired: Boolean,
        val unknownFlag1: Boolean,
        val unknownFlag2: Boolean,
        /** Declared length of the data. */
        val dataLength: Int,
    ) {
        fun toByte(): Byte {
            var value = dataLength
            if (isAutomaticPassPresentment) value = value or 0x80
            if (isAuthenticationNotRequired) value = value or 0x40
            if (unknownFlag1) value = value or 0x20
            if (unknownFlag2) value = value or 0x10
            return value.toByte()
        }

        companion object {
            fun fromByte(value: Byte): Configuration {
                val bits = value.toInt() and 0xFF
                return Configuration(
                    isAutomaticPassPresentment = bits and 0x80 != 0,
                    isAuthenticationNotRequired = bits and 0x40 != 0,
                    unknownFlag1 = bits and 0x20 != 0,
                    unknownFlag2 = bits and 0x10 != 0,
                    dataLength = bits and 0x0F,
                )
            }
        }
    }

    companion object {
        private const val VERSION: Byte = 0x02
        private const val HEADER_LENGTH = 5

        private const val SPECIAL: Byte = 0x00
        private const val TRANSIT: Byte = 0x01
        private const val ACCESS: Byte = 0x02
        private const val IDENTITY: Byte = 0x03
        private const val HANDOVER: Byte = 0x05

        private const val IGNORE: Byte = 0x02

        /** Returns null if the length does not match the declared one. */
        fun fromByteArray(data: ByteArray): Ecp2Frame? {
            if (!hasHeader(data)) return null
            val dataLength = Configuration.fromByte(data[2]).dataLength
            return if (data.size == HEADER_LENGTH + dataLength) parse(data) else null
        }

        /** Ignores the length because some phones may cut the data or add extra bytes. */
        fun fromCorruptedByteArray(data: ByteArray): Ecp2Frame? =
            if (hasHeader(data)) parse(data) else null

        private fun hasHeader(data: ByteArray): Boolean =
            data.size >= HEADER_LENGTH && data[0] == HEADER && data[1] == VERSION

        private fun parse(frame: ByteArray): Ecp2Frame {
            val configuration = Configuration.fromByte(frame[2])
            val type = frame[3]
            val subtype = frame[4]
            val end = minOf(HEADER_LENGTH + configuration.dataLength, frame.size)
            val data = frame.copyOfRange(HEADER_LENGTH, end)
            return when (type) {
                SPECIAL if subtype == IGNORE -> Ignore(configuration, data)
                TRANSIT -> Transit.fromByteArray(configuration, subtype, data)
                ACCESS -> Access.fromByteArray(configuration, subtype, data)
                IDENTITY -> Identity(configuration, subtype, data)
                HANDOVER -> Handover.fromByteArray(configuration, subtype, data)
                else -> null
            } ?: Unknown(configuration, type, subtype, data)
        }
    }
}
