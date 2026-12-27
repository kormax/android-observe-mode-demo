package com.kormax.observemodedemo.device

import android.content.Context
import android.content.pm.PackageManager.FEATURE_NFC_HOST_CARD_EMULATION
import android.content.pm.PackageManager.FEATURE_NFC_HOST_CARD_EMULATION_NFCF
import android.content.pm.PackageManager.FEATURE_NFC_OFF_HOST_CARD_EMULATION_ESE
import android.content.pm.PackageManager.FEATURE_NFC_OFF_HOST_CARD_EMULATION_UICC
import org.json.JSONObject

/** Card emulation types and secure elements declared by the device. */
data class CardEmulationInfo(
    val isoDep: Boolean,
    val nfcF: Boolean,
    val ese: Boolean,
    val uicc: Boolean,
)

fun findCardEmulationInfo(context: Context) =
    CardEmulationInfo(
        isoDep = context.packageManager.hasSystemFeature(FEATURE_NFC_HOST_CARD_EMULATION),
        nfcF = context.packageManager.hasSystemFeature(FEATURE_NFC_HOST_CARD_EMULATION_NFCF),
        ese = context.packageManager.hasSystemFeature(FEATURE_NFC_OFF_HOST_CARD_EMULATION_ESE),
        uicc = context.packageManager.hasSystemFeature(FEATURE_NFC_OFF_HOST_CARD_EMULATION_UICC),
    )

fun CardEmulationInfo.toJson(): JSONObject =
    JSONObject().put("isoDep", isoDep).put("nfcF", nfcF).put("ese", ese).put("uicc", uicc)
