package com.kormax.observemodedemo.nfc.frame

import org.json.JSONArray

class FeliCaSystemCodeNameRegistry private constructor(private val names: Map<String, String>) {
    /** Returns null if the system code is unknown. */
    fun find(systemCode: FeliCaSystemCode): String? =
        when {
            systemCode.isWildcard -> "WILDCARD"
            systemCode.isPartialWildcard -> "PARTIAL_WILDCARD"
            else -> names[systemCode.toHexString()]
        }

    companion object {
        fun fromJson(json: String): FeliCaSystemCodeNameRegistry {
            val names = mutableMapOf<String, String>()
            val entries = JSONArray(json)
            for (index in 0 until entries.length()) {
                val entry = entries.getJSONObject(index)
                names[entry.getString("value").uppercase()] = entry.getString("name")
            }
            return FeliCaSystemCodeNameRegistry(names)
        }
    }
}
