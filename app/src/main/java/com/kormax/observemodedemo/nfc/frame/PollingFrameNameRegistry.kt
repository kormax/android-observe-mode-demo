package com.kormax.observemodedemo.nfc.frame

import android.content.res.Resources
import androidx.annotation.RawRes
import com.kormax.observemodedemo.R
import com.kormax.observemodedemo.nfc.frame.EcpTciNameRegistry.Type.ACCESS
import com.kormax.observemodedemo.nfc.frame.EcpTciNameRegistry.Type.ECP1
import com.kormax.observemodedemo.nfc.frame.EcpTciNameRegistry.Type.TRANSIT

/** Names of known ECP TCIs and FeliCa system codes. */
class PollingFrameNameRegistry(
    private val ecpTcis: EcpTciNameRegistry,
    private val feliCaSystemCodes: FeliCaSystemCodeNameRegistry,
) {
    /** Returns name components of the [frame] followed by the name of the value it carries. */
    fun getNameComponents(frame: PollingLoopFrame): List<String> {
        val valueName =
            when (frame) {
                is Ecp1Frame -> getTciName(frame.tci, ECP1, TRANSIT, ACCESS)
                is Ecp2Frame.Transit -> getTciName(frame.tci, TRANSIT)
                is Ecp2Frame.Access -> getTciName(frame.tci, ACCESS)
                is NfcFFrame.PollingCommand ->
                    feliCaSystemCodes.find(frame.systemCode) ?: frame.systemCode.toHexString()
                else -> null
            }
        return frame.nameComponents + listOfNotNull(valueName)
    }

    private fun getTciName(tci: EcpTci, vararg types: EcpTciNameRegistry.Type): String =
        ecpTcis.find(tci, *types) ?: tci.toHexString()

    companion object {
        fun load(resources: Resources): PollingFrameNameRegistry =
            PollingFrameNameRegistry(
                ecpTcis = EcpTciNameRegistry.fromJson(readText(resources, R.raw.ecp_tcis)),
                feliCaSystemCodes =
                    FeliCaSystemCodeNameRegistry.fromJson(
                        readText(resources, R.raw.felica_system_codes),
                    ),
            )

        private fun readText(resources: Resources, @RawRes id: Int): String =
            resources.openRawResource(id).bufferedReader().use { it.readText() }
    }
}
