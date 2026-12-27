package com.kormax.observemodedemo.device

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Drawable
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import android.nfc.cardemulation.CardEmulation.CATEGORY_PAYMENT
import android.nfc.cardemulation.HostApduService
import android.nfc.cardemulation.OffHostApduService
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.kormax.observemodedemo.util.orJsonNull
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser

private const val TAG = "DefaultWalletInfo"
private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"
private const val PROPERTY_WALLET_PREFERRED_BANNER_AND_LABEL =
    "android.nfc.cardemulation.PROPERTY_WALLET_PREFERRED_BANNER_AND_LABEL"

/**
 * The app holding the wallet role. Its details are null if none can be determined.
 *
 * @property displayName name that Android shows for the wallet
 * @property description description of the wallet's NFC service, or null if it has none
 */
data class DefaultWalletInfo(
    val packageName: String?,
    val displayName: String?,
    val label: String?,
    val description: String?,
    val icon: ImageBitmap?,
    val isThisApp: Boolean,
)

/** Returns the default wallet app. Must not be called on the main thread. */
fun findDefaultWalletInfo(context: Context): DefaultWalletInfo =
    try {
        findDefaultWalletPackage(context)?.let { readWalletInfo(context, it) }
    } catch (e: Exception) {
        // CardEmulation methods throw while the NFC service is restarting.
        Log.e(TAG, "Unable to find the default wallet", e)
        null
    }
        ?: DefaultWalletInfo(
            packageName = null,
            displayName = null,
            label = null,
            description = null,
            icon = null,
            isThisApp = false,
        )

private fun findDefaultWalletPackage(context: Context): String? {
    val roleManager = context.getSystemService(RoleManager::class.java)
    return if (roleManager.isRoleHeld(RoleManager.ROLE_WALLET)) {
        context.packageName
    } else {
        findDefaultPaymentPackage(context)
    }
}

private fun readWalletInfo(context: Context, packageName: String): DefaultWalletInfo {
    val packageManager = context.packageManager
    val application = packageManager.getApplicationInfo(packageName, 0)
    val services = findNfcServices(packageManager, packageName)
    val brandedService =
        if (application.flags and ApplicationInfo.FLAG_SYSTEM != 0) {
            findBrandedService(packageManager, services)
        } else {
            null
        }
    val service = brandedService ?: services.firstOrNull { CATEGORY_PAYMENT in it.categories }
    val label = application.loadLabel(packageManager).toString()
    val displayName =
        brandedService?.info?.loadLabel(packageManager) ?: service?.description ?: label
    val icon = brandedService?.banner ?: application.loadIcon(packageManager)
    return DefaultWalletInfo(
        packageName = packageName,
        displayName = displayName.toString(),
        label = label,
        description = service?.description,
        icon = icon.toBitmap().asImageBitmap(),
        isThisApp = packageName == context.packageName,
    )
}

/** Returns the package of the default payment service, or null if there is none. */
private fun findDefaultPaymentPackage(context: Context): String? {
    val nfcAdapter = NfcAdapter.getDefaultAdapter(context) ?: return null
    val cardEmulation = CardEmulation.getInstance(nfcAdapter)
    return listOf(HostApduService.SERVICE_INTERFACE, OffHostApduService.SERVICE_INTERFACE)
        .flatMap { context.packageManager.queryIntentServices(Intent(it), 0) }
        .map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }
        .firstOrNull {
            cardEmulation.isDefaultServiceForCategory(it, CATEGORY_PAYMENT)
        }
        ?.packageName
}

private class NfcService(
    val info: ServiceInfo,
    val description: String?,
    val banner: Drawable?,
    val categories: Set<String>,
)

/** Returns the service whose label and banner Android shows for a system wallet app. */
private fun findBrandedService(
    packageManager: PackageManager,
    services: List<NfcService>,
): NfcService? {
    val branded = services.filter { it.banner != null }
    return branded.firstOrNull {
        try {
            packageManager
                .getProperty(
                    PROPERTY_WALLET_PREFERRED_BANNER_AND_LABEL,
                    ComponentName(it.info.packageName, it.info.name),
                )
                .boolean
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    } ?: branded.firstOrNull { it.categories != setOf(CATEGORY_PAYMENT) }
}

private fun findNfcServices(packageManager: PackageManager, packageName: String): List<NfcService> =
    listOf(
            HostApduService.SERVICE_INTERFACE to HostApduService.SERVICE_META_DATA,
            OffHostApduService.SERVICE_INTERFACE to OffHostApduService.SERVICE_META_DATA,
        )
        .flatMap { (action, metaData) ->
            packageManager
                .queryIntentServices(
                    Intent(action).setPackage(packageName),
                    PackageManager.GET_META_DATA,
                )
                .mapNotNull { readNfcService(packageManager, it.serviceInfo, metaData) }
        }

private fun readNfcService(
    packageManager: PackageManager,
    info: ServiceInfo,
    metaData: String,
): NfcService? {
    val parser = info.loadXmlMetaData(packageManager, metaData) ?: return null
    var description: String? = null
    var banner: Drawable? = null
    val categories = mutableSetOf<String>()
    parser.use {
        while (it.next() != XmlPullParser.END_DOCUMENT) {
            if (it.eventType != XmlPullParser.START_TAG) continue
            when (it.name) {
                "host-apdu-service",
                "offhost-apdu-service" -> {
                    val application = info.applicationInfo
                    val text = it.getAttributeResourceValue(ANDROID_NAMESPACE, "description", 0)
                    val image =
                        it.getAttributeResourceValue(ANDROID_NAMESPACE, "apduServiceBanner", 0)
                    description =
                        packageManager.getText(info.packageName, text, application)?.toString()
                    banner = packageManager.getDrawable(info.packageName, image, application)
                }
                "aid-group" ->
                    it.getAttributeValue(ANDROID_NAMESPACE, "category")?.let(categories::add)
            }
        }
    }
    return NfcService(info, description?.ifBlank { null }, banner, categories)
}

fun DefaultWalletInfo.toJson(): JSONObject =
    JSONObject()
        .put("packageName", packageName.orJsonNull())
        .put("displayName", displayName.orJsonNull())
        .put("label", label.orJsonNull())
        .put("description", description.orJsonNull())
        .put("thisApp", isThisApp)
