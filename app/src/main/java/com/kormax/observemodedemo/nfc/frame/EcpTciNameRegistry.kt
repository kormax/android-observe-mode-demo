package com.kormax.observemodedemo.nfc.frame

import org.json.JSONArray

/** Names of known TCIs, grouped by frame type. */
class EcpTciNameRegistry private constructor(private val names: Map<Type, Map<String, String>>) {
    enum class Type {
        ALL,
        ECP1,
        TRANSIT,
        ACCESS,
    }

    /** Searches [types] in order, then [Type.ALL]. Returns null if the TCI is unknown. */
    fun find(tci: EcpTci, vararg types: Type): String? =
        listOf(*types, Type.ALL).firstNotNullOfOrNull { type ->
            names[type]?.let { findLongestMatch(it, tci) }
        }

    private fun findLongestMatch(names: Map<String, String>, tci: EcpTci): String? {
        val value = tci.toHexString()
        return (value.length downTo 1).firstNotNullOfOrNull { names[value.take(it)] }
    }

    companion object {
        /**
         * Parses a list of names. A shorter value stands for all TCIs that start with it, and a
         * missing type stands for [Type.ALL].
         */
        fun fromJson(json: String): EcpTciNameRegistry {
            val names = Type.entries.associateWith { mutableMapOf<String, String>() }
            val entries = JSONArray(json)
            for (index in 0 until entries.length()) {
                val entry = entries.getJSONObject(index)
                val type = Type.valueOf(entry.optString("type", Type.ALL.name).uppercase())
                names.getValue(type)[entry.getString("value").uppercase()] = entry.getString("name")
            }
            return EcpTciNameRegistry(names)
        }
    }
}
