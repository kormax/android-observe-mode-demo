package com.kormax.observemodedemo.device

import android.os.Build

val minorApiLevel: Int?
    get() =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            Build.getMinorSdkVersion(Build.VERSION.SDK_INT_FULL)
        } else {
            null
        }

/** API level, such as "37.2". Preview builds add the previous API level or the raw preview SDK. */
val apiLevelLabel: String
    get() {
        val sdkLevel = listOfNotNull(Build.VERSION.SDK_INT, minorApiLevel).joinToString(".")
        val previewSdk = Build.VERSION.PREVIEW_SDK_INT
        val previewLevel = parsePreviewApiLevel(previewSdk, Build.VERSION.SDK_INT)
        return when {
            previewSdk == 0 -> sdkLevel
            previewLevel != null -> "$previewLevel ($sdkLevel)"
            else -> "$sdkLevel ($previewSdk)"
        }
    }

/** Returns 38 for [previewSdk] 3802, or null if it is not a preview of the level after [sdkInt]. */
internal fun parsePreviewApiLevel(previewSdk: Int, sdkInt: Int): Int? =
    (previewSdk / 100).takeIf { it == sdkInt + 1 }
