package com.kormax.observemodedemo.device

import android.content.Context
import android.nfc.NfcAdapter
import android.view.RoundedCorner
import android.view.Surface
import android.view.WindowManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

internal data class DeviceSchematic(
    val widthMm: Float,
    val heightMm: Float,
    val cornerRadiusMm: Float,
    val screenMm: Rect,
    val screenCornerRadiusMm: Float,
    val cutoutsMm: List<Rect>,
    val appAreaMm: Rect?,
    val antennasMm: List<Offset>,
    val rotation: Int,
) {
    val placementMm: Offset
        get() = antennasMm.firstOrNull() ?: Offset(widthMm / 2, heightMm * 0.75f / 2)
}

private const val MM_PER_INCH = 25.4f
private const val GENERIC_WIDTH_MM = 72f
private const val GENERIC_HEIGHT_MM = 150f
private const val BEZEL_MM = 2f
private const val MIN_BEZEL_MM = 1.2f
private const val DEFAULT_SCREEN_CORNER_MM = 4f

internal fun findDeviceSchematic(context: Context): DeviceSchematic {
    val display = context.display
    val windowManager = context.getSystemService(WindowManager::class.java)
    val metrics = context.resources.displayMetrics
    val rotation = runCatching { display.rotation }.getOrNull() ?: Surface.ROTATION_0
    val rotated = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
    val current = windowManager?.maximumWindowMetrics?.bounds?.takeIf { !it.isEmpty }
    val naturalWidthPx = current?.let { if (rotated) it.height() else it.width() }
    val naturalHeightPx = current?.let { if (rotated) it.width() else it.height() }
    val densities = listOf(metrics.xdpi, metrics.ydpi).filter { it > 0 }
    val pxPerMm = densities.takeIf { it.isNotEmpty() }?.average()?.toFloat()?.div(MM_PER_INCH)
    val screenWidthMm =
        if (naturalWidthPx != null && pxPerMm != null) naturalWidthPx / pxPerMm else null
    val screenHeightMm =
        if (naturalHeightPx != null && pxPerMm != null) naturalHeightPx / pxPerMm else null
    val cornerPx = runCatching {
        display.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius
    }
        .getOrNull()
        ?.takeIf { it > 0 }
    val screenCornerMm = if (cornerPx != null && pxPerMm != null) cornerPx / pxPerMm else null

    val antennaInfo = runCatching {
        NfcAdapter.getDefaultAdapter(context)?.nfcAntennaInfo
    }
        .getOrNull()
    val declaredWidth = antennaInfo?.deviceWidth?.takeIf { it > 0 }?.toFloat()
    val declaredHeight = antennaInfo?.deviceHeight?.takeIf { it > 0 }?.toFloat()

    val (width, height) =
        when {
            declaredWidth != null && declaredHeight != null -> declaredWidth to declaredHeight
            screenWidthMm != null && screenHeightMm != null ->
                screenWidthMm + 2 * BEZEL_MM to screenHeightMm + 2 * BEZEL_MM
            else -> GENERIC_WIDTH_MM to GENERIC_HEIGHT_MM
        }

    val screenWidth =
        (screenWidthMm ?: (width - 2 * BEZEL_MM)).coerceAtMost(width - 2 * MIN_BEZEL_MM)
    val screenHeight =
        (screenHeightMm ?: (height - 2 * BEZEL_MM)).coerceAtMost(height - 2 * MIN_BEZEL_MM)
    val screenLeft = (width - screenWidth) / 2
    val screenTop = (height - screenHeight) / 2
    val screen = Rect(screenLeft, screenTop, screenLeft + screenWidth, screenTop + screenHeight)

    fun toScreenMm(rect: android.graphics.Rect): Rect? {
        if (current == null || naturalWidthPx == null || naturalHeightPx == null) return null
        val natural = rotateToNatural(rect, rotation, current.width(), current.height())
        val xScale = screen.width / naturalWidthPx
        val yScale = screen.height / naturalHeightPx
        return Rect(
            screen.left + natural.left * xScale,
            screen.top + natural.top * yScale,
            screen.left + natural.right * xScale,
            screen.top + natural.bottom * yScale,
        )
    }

    val cutout = runCatching { display.cutout }.getOrNull()
    val cutoutPathBounds =
        cutout?.cutoutPath?.let { path ->
            android.graphics.RectF().also { path.computeBounds(it, true) }
        }
    val cutouts =
        if (cutoutPathBounds != null && !cutoutPathBounds.isEmpty) {
            listOfNotNull(
                toScreenMm(
                    android.graphics.Rect().also { cutoutPathBounds.roundOut(it) },
                ),
            )
        } else {
            cutout?.boundingRects.orEmpty().mapNotNull { toScreenMm(it) }
        }
    val appArea = windowManager?.currentWindowMetrics?.bounds?.let { toScreenMm(it) }

    val antennas =
        antennaInfo
            ?.availableNfcAntennas
            .orEmpty()
            .map { Offset(it.locationX.toFloat(), it.locationY.toFloat()) }
            .filter { it.x in 0f..width && it.y in 0f..height }

    return DeviceSchematic(
        widthMm = width,
        heightMm = height,
        cornerRadiusMm =
            (screenCornerMm ?: DEFAULT_SCREEN_CORNER_MM) + minOf(screenLeft, screenTop),
        screenMm = screen,
        screenCornerRadiusMm = screenCornerMm ?: DEFAULT_SCREEN_CORNER_MM,
        cutoutsMm = cutouts,
        appAreaMm = appArea,
        antennasMm = antennas,
        rotation = rotation,
    )
}

private fun rotateToNatural(
    rect: android.graphics.Rect,
    rotation: Int,
    width: Int,
    height: Int,
): android.graphics.Rect =
    when (rotation) {
        Surface.ROTATION_90 ->
            android.graphics.Rect(height - rect.bottom, rect.left, height - rect.top, rect.right)
        Surface.ROTATION_180 ->
            android.graphics.Rect(
                width - rect.right,
                height - rect.bottom,
                width - rect.left,
                height - rect.top,
            )
        Surface.ROTATION_270 ->
            android.graphics.Rect(rect.top, width - rect.right, rect.bottom, width - rect.left)
        else -> android.graphics.Rect(rect)
    }
