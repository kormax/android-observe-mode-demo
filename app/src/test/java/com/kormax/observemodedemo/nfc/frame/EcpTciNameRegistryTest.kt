package com.kormax.observemodedemo.nfc.frame

import com.kormax.observemodedemo.nfc.frame.EcpTciNameRegistry.Type
import org.junit.Assert.assertEquals
import org.junit.Test

class EcpTciNameRegistryTest {
    @Test
    fun prefersOwnTypeAndLongerValue() {
        val registry =
            EcpTciNameRegistry.fromJson(
                """
                [
                  {"value": "030002", "name": "IMPLIED"},
                  {"type": "all", "value": "0400", "name": "EXPLICIT"},
                  {"value": "040011", "name": "LONGER"},
                  {"type": "access", "value": "030002", "name": "ACCESS_ONLY"}
                ]
                """,
            )

        assertEquals("IMPLIED", registry.find(EcpTci(0x030002), Type.ECP1))
        assertEquals("IMPLIED", registry.find(EcpTci(0x030002), Type.TRANSIT))
        assertEquals("ACCESS_ONLY", registry.find(EcpTci(0x030002), Type.ACCESS))
        assertEquals("EXPLICIT", registry.find(EcpTci(0x040099), Type.TRANSIT))
        assertEquals("LONGER", registry.find(EcpTci(0x040011), Type.TRANSIT))
        assertEquals(null, registry.find(EcpTci(0x050000), Type.ACCESS))
    }
}
