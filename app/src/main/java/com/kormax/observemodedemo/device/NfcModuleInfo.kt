package com.kormax.observemodedemo.device

import android.content.Context
import android.content.pm.PackageManager
import org.json.JSONObject

private val nfcModulePackages = listOf("com.google.android.nfcservices", "com.android.nfcservices")

/** The updatable NFC module (APEX). */
data class NfcModuleInfo(val packageName: String, val versionCode: Long)

/** Returns null if NFC is not provided by an updatable module. */
fun findNfcModuleInfo(context: Context): NfcModuleInfo? =
    nfcModulePackages.firstNotNullOfOrNull { packageName ->
        try {
            val flags = PackageManager.PackageInfoFlags.of(PackageManager.MATCH_APEX.toLong())
            NfcModuleInfo(
                packageName,
                context.packageManager.getPackageInfo(packageName, flags).longVersionCode,
            )
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

fun NfcModuleInfo.toJson(): JSONObject =
    JSONObject().put("packageName", packageName).put("versionCode", versionCode)
