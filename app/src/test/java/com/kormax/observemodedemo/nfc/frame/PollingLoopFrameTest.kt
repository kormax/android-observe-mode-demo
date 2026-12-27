package com.kormax.observemodedemo.nfc.frame

import android.nfc.cardemulation.PollingFrame
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PollingLoopFrameTest {
    @Test
    fun namesKnownFrames() {
        assertNames(A, "26" to "REQA", "52" to "WUPA", "35" to "REQA_T", "5000" to "HLTA")
        assertNames(B, "050000" to "REQB", "05200a" to "WUPB", "5001020304" to "HLTB")
        assertNames(
            F,
            "0000030000" to "SENSF_CJRC",
            "0004d10000" to "SENSF_ID",
            "00ffff0103" to "SENSF_WILDCARD",
            "0080ff0000" to "SENSF_PARTIAL_WILDCARD",
            "00ff0c0000" to "SENSF_PARTIAL_WILDCARD",
            "00010101" to "SENSF_SEAC",
            "0001010f00" to "SENSF_SEAC",
            "0001010000" to "SENSF_0101",
            "0c0102030405060708" to "REQUEST_SYSTEM_CODE",
            "f000aabbcc" to "ECHO",
            "c899" to "FELICA_C899",
            // ECP is not used with Type F
            "6a01000002" to "FELICA_6A",
            "6a02c30200" to "FELICA_6A",
            // Reported by Pixel 7 Pro with the middle part missing
            "08010203040506070801090001eeff" to "WRITE_WITHOUT_ENCRYPTION",
        )
        assertNames(
            U,
            "40" to "WUPC1",
            "43" to "WUPC2",
            "20" to "WUPC1_GDM",
            "23" to "WUPC2_GDM",
            "7a" to "MAGSAFE_WUPA_1",
            "7e" to "PLA",
            "4a" to "LTO_REQ_ALL",
            "0a" to "ACTALL",
            "0c" to "IDENTIFY",
            "0600" to "INITIATE",
            "10" to "REQT",
            "0d3721" to "XEROX_WUP1",
            "010b3f80" to "APGEN",
            "020b3f" to "APGEN",
            "6a01000002" to "ECP1_VAS_ONLY",
            "6a01820000" to "ECP1_SEOS",
            "6a02c8010003095a0000000000" to "ECP2_TRANSIT_IDFM",
            "6a02c80100030c990000000000" to "ECP2_TRANSIT_030C99",
            "6a02c501000300027900" to "ECP2_TRANSIT_TFL",
            "6a02ca0100030002790000000099aa" to "ECP2_TRANSIT_TFL",
            "6a02c3020002ffff" to "ECP2_ACCESS_UNIVERSITY_PLACEHOLDER",
            "6a02cb0206021100deadbeefdeadbeef" to "ECP2_ACCESS_HOME_HOMEKEY",
            // Reported by Pixel 7 Pro with one byte missing
            "6a02cb0206021100deadbeefdebeef" to "ECP2_ACCESS_HOME_HOMEKEY",
            "6a02cb0205010291deadbeefdeadbeef" to "ECP2_ACCESS_AUTOMOTIVE_VOLVO",
            "6a02c30209010291" to "ECP2_ACCESS_AUTOMOTIVE_PAIRING_VOLVO",
            "6a02c80209010291aabbccddee" to "ECP2_ACCESS_AUTOMOTIVE_PAIRING_VOLVO",
            "6a0281030000" to "ECP2_IDENTITY",
            "6a02890500010001deadbeef6969" to "ECP2_NAMEDROP",
            "6a02830500010099" to "ECP2_HANDOVER_010099",
            "6a02c00002" to "ECP2_IGNORE",
            "6a03112233" to "PLA",
            "6a010000" to "PLA",
            "a5c3" to "PLA",
            // Data is too short for a TCI
            "6a02c1010099" to "ECP2_UNKNOWN_01",
            "6a02c1020099" to "ECP2_UNKNOWN_02",
        )
    }

    @Test
    fun namesStandardRequestsOnlyForTheirType() {
        assertNames(A, "050000" to "PLA")
        assertNames(B, "26" to "PLA", "52" to "PLA")
        assertNames(U, "26" to "PLA", "52" to "PLA", "050000" to "PLA", "050008" to "PLA")
    }

    @Test
    fun namesTcisByFrameType() {
        assertNames(
            U,
            "6a01c30000" to "ECP1_GYMKIT",
            "6a01030002" to "ECP1_TFL",
            "6a01021100" to "ECP1_HOME_HOMEKEY",
            "6a02c801000300020000000000" to "ECP2_TRANSIT_TFL",
            "6a02c30100030002" to "ECP2_TRANSIT_TFL",
            "6a02c801000211000000000000" to "ECP2_TRANSIT_021100",
            "6a02c30202820000" to "ECP2_ACCESS_SEOS",
            "6a02c30200030002" to "ECP2_ACCESS_UNIVERSITY_030002",
            "6a02c30200c30000" to "ECP2_ACCESS_UNIVERSITY_C30000",
        )
    }

    @Test
    fun parsesFields() {
        val wupb = parse(B, "05203a") as NfcBFrame.Wupb
        assertEquals(0x20.toByte(), wupb.afi)
        assertEquals(NfcBFrame.Request.SlotCount.Slot4, wupb.slotCount)
        assertTrue(wupb.supportsExtendedAtqb)
        assertEquals(0x20, wupb.reservedBits)

        val sensf = parse(F, "0000030199") as NfcFFrame.PollingCommand
        assertEquals(
            NfcFFrame.PollingCommand.RequestCode.SystemCodeRequest,
            sensf.requestCode,
        )
        assertEquals(
            NfcFFrame.PollingCommand.TimeSlot.Unknown(0x99.toByte()),
            sensf.timeSlot,
        )

        val read = parse(F, "060102030405060708010b00018000") as NfcFFrame.OtherCommand
        assertEquals("0102030405060708010b00018000", read.data.toHexString())

        val transit = parse(U, "6a02c801000300027904000000") as Ecp2Frame.Transit
        val mask = checkNotNull(transit.openLoopPaymentMask)
        assertTrue(
            mask.supportsAmex &&
                mask.supportsMaestro &&
                mask.supportsMastercard &&
                mask.supportsVisa,
        )
        assertTrue(mask.supportsElectron)
        assertFalse(mask.supportsDiscover || mask.supportsJcb)
        assertEquals(0x04, mask.unknownBits)
        assertEquals("000000", mask.unknownData.toHexString())
        assertEquals("", transit.data.toHexString())

        val partialMask = parse(U, "6a02c501000300027900") as Ecp2Frame.Transit
        assertEquals(null, partialMask.openLoopPaymentMask)
        assertEquals("7900", partialMask.data.toHexString())

        val dataAfterMask = parse(U, "6a02ca0100030002790000000099aa") as Ecp2Frame.Transit
        assertTrue(dataAfterMask.openLoopPaymentMask != null)
        assertEquals("99aa", dataAfterMask.data.toHexString())

        val home = parse(U, "6a02cb0206021100deadbeefdeadbeef") as Ecp2Frame.Access
        assertEquals(
            Ecp2Frame.Access.Subtype.Unknown(0x06, usesReaderId = true),
            home.accessSubtype,
        )
        assertEquals(EcpTci(0x021100), home.tci)
        assertTrue(home.isReaderIdPresent)
        assertEquals("deadbeefdeadbeef", home.readerGroupIdentifier?.toHexString())

        val car = parse(U, "6a02c30209010291") as Ecp2Frame.Access
        assertFalse(car.isReaderIdPresent)
        val carWithData = parse(U, "6a02cb0209010291deadbeefdeadbeef") as Ecp2Frame.Access
        assertFalse(carWithData.isReaderIdPresent)
        assertEquals("deadbeefdeadbeef", carWithData.data.toHexString())
        assertEquals(
            Ecp2Frame.Access.Subtype.Automotive(
                0x09,
                isPairing = true,
                usesReaderId = false,
            ),
            car.accessSubtype,
        )
    }

    @Test
    fun dropsCorruptedExtraBytes() {
        assertEquals("26", parse(A, "26ff01").toByteArray().toHexString())
        assertEquals("52", parse(A, "52ff01").toByteArray().toHexString())
        assertEquals("05ff00", parse(B, "05ff00aa").toByteArray().toHexString())
        assertEquals("0a", parse(U, "010a").toByteArray().toHexString())
        assertEquals("ff0a", parse(U, "ff0a").toByteArray().toHexString())
        assertEquals("00ffff0000", parse(F, "00ffff0000aa").toByteArray().toHexString())
        assertEquals("6a02c00799", parse(U, "6a02c00799beef").toByteArray().toHexString())
    }

    @Test
    fun keepsDataOfUnknownFrames() {
        // Reported by Pixel 7 Pro instead of some short frames
        val data = "5200083973ffff0003085558328fbe"
        val frame = parse(U, data)
        assertEquals("PLA", frame.displayName)
        assertEquals(data, frame.toByteArray().toHexString())
    }

    private fun assertNames(type: Int, vararg frames: Pair<String, String>) {
        for ((data, name) in frames) {
            val components = registry.getNameComponents(parse(type, data))
            assertEquals(data, name, components.joinToString("_"))
            assertEquals(data, parse(type, data).toByteArray().toHexString())
        }
    }

    private fun parse(type: Int, data: String) = PollingLoopFrame.parse(type, data.hexToByteArray())

    private val registry =
        PollingFrameNameRegistry(
            ecpTcis =
                EcpTciNameRegistry.fromJson(File("src/main/res/raw/ecp_tcis.json").readText()),
            feliCaSystemCodes =
                FeliCaSystemCodeNameRegistry.fromJson(
                    File("src/main/res/raw/felica_system_codes.json").readText(),
                ),
        )

    private companion object {
        const val A = PollingFrame.POLLING_LOOP_TYPE_A
        const val B = PollingFrame.POLLING_LOOP_TYPE_B
        const val F = PollingFrame.POLLING_LOOP_TYPE_F
        const val U = PollingFrame.POLLING_LOOP_TYPE_UNKNOWN
    }
}
