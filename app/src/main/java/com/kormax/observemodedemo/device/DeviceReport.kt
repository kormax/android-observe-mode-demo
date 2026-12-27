package com.kormax.observemodedemo.device

import android.content.Context
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.nfc.NfcAntennaInfo
import android.os.Build
import com.kormax.observemodedemo.settings.AppSettings
import com.kormax.observemodedemo.settings.toJson
import com.kormax.observemodedemo.util.orJsonNull
import org.json.JSONArray
import org.json.JSONObject

/** Returns a JSON report about this app and the device. */
fun buildDeviceReport(
    context: Context,
    nfcInfo: NfcInfo,
    secureElements: List<SecureElementInfo>?,
    defaultWalletInfo: DefaultWalletInfo,
    settings: AppSettings,
): String {
    val nfcAdapter = NfcAdapter.getDefaultAdapter(context)
    val packageInfo =
        context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(0),
        )
    val report =
        JSONObject()
            .put(
                "app",
                JSONObject()
                    .put("packageName", context.packageName)
                    .put("versionName", packageInfo.versionName.orJsonNull())
                    .put("versionCode", packageInfo.longVersionCode),
            )
            .put(
                "device",
                JSONObject()
                    .put("manufacturer", Build.MANUFACTURER)
                    .put("brand", Build.BRAND)
                    .put("model", Build.MODEL)
                    .put("device", Build.DEVICE)
                    .put("product", Build.PRODUCT)
                    .put("socManufacturer", Build.SOC_MANUFACTURER)
                    .put("socModel", Build.SOC_MODEL),
            )
            .put(
                "android",
                JSONObject()
                    .put("release", Build.VERSION.RELEASE)
                    .put("codename", Build.VERSION.CODENAME)
                    .put("sdkInt", Build.VERSION.SDK_INT)
                    .put("sdkIntMinor", minorApiLevel.orJsonNull())
                    .put("previewSdkInt", Build.VERSION.PREVIEW_SDK_INT)
                    .put(
                        "previewApiLevel",
                        parsePreviewApiLevel(Build.VERSION.PREVIEW_SDK_INT, Build.VERSION.SDK_INT)
                            .orJsonNull(),
                    )
                    .put("build", Build.DISPLAY)
                    .put("securityPatch", Build.VERSION.SECURITY_PATCH),
            )
            .put(
                "nfc",
                nfcInfo
                    .toJson()
                    .put(
                        "secureNfcSupported",
                        queryNfcAdapter(nfcAdapter) { isSecureNfcSupported }.orJsonNull(),
                    )
                    .put(
                        "secureNfcEnabled",
                        queryNfcAdapter(nfcAdapter) { isSecureNfcEnabled }.orJsonNull(),
                    )
                    .put("cardEmulation", findCardEmulationInfo(context).toJson())
                    .put(
                        "antenna",
                        queryNfcAdapter(nfcAdapter) { nfcAntennaInfo }
                            ?.let(::buildAntennaJson)
                            .orJsonNull(),
                    ),
            )
            .put(
                "secureElements",
                secureElements?.let { JSONArray(it.map(SecureElementInfo::toJson)) }.orJsonNull(),
            )
            .put("defaultWallet", defaultWalletInfo.toJson())
            .put("settings", settings.toJson())
    return report.toString(2)
}

private fun buildAntennaJson(antennaInfo: NfcAntennaInfo) =
    JSONObject()
        .put("deviceWidthMm", antennaInfo.deviceWidth)
        .put("deviceHeightMm", antennaInfo.deviceHeight)
        .put(
            "positions",
            JSONArray(
                antennaInfo.availableNfcAntennas.map {
                    JSONObject().put("xMm", it.locationX).put("yMm", it.locationY)
                },
            ),
        )
