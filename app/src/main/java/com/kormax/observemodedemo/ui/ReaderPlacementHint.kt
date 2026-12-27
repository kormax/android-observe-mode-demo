package com.kormax.observemodedemo.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.provider.Settings
import android.view.Surface
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.kormax.observemodedemo.R
import com.kormax.observemodedemo.device.DeviceSchematic
import kotlin.math.cos
import kotlin.math.sin

private const val READER_DIAMETER_MM = 52f
private const val LOGO_FRACTION = 0.5f
private const val SWAY_LIMIT_DP = 10f

/**
 * Shows where on this device to place an NFC reader.
 *
 * The reader is gray and still unless [active]; [readerDetected] makes its outline solid.
 */
@Composable
internal fun ReaderPlacementHint(
    schematic: DeviceSchematic,
    active: Boolean,
    readerDetected: Boolean,
    maxSize: Dp,
    modifier: Modifier = Modifier,
) {
    val target = schematic.placementMm
    val readerRadius = READER_DIAMETER_MM / 2
    val content =
        Rect(
            minOf(0f, target.x - readerRadius),
            minOf(0f, target.y - readerRadius),
            maxOf(schematic.widthMm, target.x + readerRadius),
            maxOf(schematic.heightMm, target.y + readerRadius),
        )
    val dashPhase by
        rememberInfiniteTransition(label = "Reader placement")
            .animateFloat(
                initialValue = 0f,
                targetValue = 14f,
                animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
                label = "Reader dash phase",
            )
    val settle by
        animateFloatAsState(
            targetValue = if (active && readerDetected) 1f else 0f,
            animationSpec = tween(350),
            label = "Reader settle",
        )

    val logo = painterResource(R.drawable.ic_nfc)
    val readerColor by
        animateColorAsState(
            targetValue =
                if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline,
            animationSpec = tween(400),
            label = "Reader color",
        )
    val phoneColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val phoneOutline = MaterialTheme.colorScheme.outline
    val screenColor = MaterialTheme.colorScheme.surfaceContainerLow
    val appAreaColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.035f)

    val degrees =
        when (schematic.rotation) {
            Surface.ROTATION_90 -> -90f
            Surface.ROTATION_180 -> 180f
            Surface.ROTATION_270 -> 90f
            else -> 0f
        }
    val sideways = degrees == 90f || degrees == -90f
    val aspect = if (sideways) content.height / content.width else content.width / content.height
    val width = if (aspect >= 1f) maxSize else maxSize * aspect
    val height = if (aspect >= 1f) maxSize / aspect else maxSize
    val sway = rememberMotionSway(schematic.rotation)

    Canvas(modifier = modifier.size(width = width, height = height)) {
        val drawWidth = if (sideways) size.height else size.width
        val drawHeight = if (sideways) size.width else size.height
        val scale = minOf(drawWidth / content.width, drawHeight / content.height)
        val origin =
            center -
                Offset(content.width * scale / 2, content.height * scale / 2) -
                content.topLeft * scale
        val stroke = 1.5.dp.toPx()
        val swayX = sway.offset.value.x.dp.toPx()
        val swayY = sway.offset.value.y.dp.toPx()
        val radians = Math.toRadians(-degrees.toDouble())
        val phoneOrigin =
            origin +
                Offset(
                    (swayX * cos(radians) - swayY * sin(radians)).toFloat(),
                    (swayX * sin(radians) + swayY * cos(radians)).toFloat(),
                )
        val readerCenter = origin + target * scale
        val pathEffect =
            if (settle >= 1f) null
            else
                PathEffect.dashPathEffect(
                    floatArrayOf(8.dp.toPx(), 6.dp.toPx()),
                    if (active) dashPhase.dp.toPx() else 0f,
                )

        fun DrawScope.drawReader(fillAlpha: Float, outlineAlpha: Float, logoAlpha: Float) {
            drawCircle(
                color = readerColor,
                radius = readerRadius * scale,
                center = readerCenter,
                alpha = fillAlpha,
            )
            drawCircle(
                color = readerColor,
                radius = readerRadius * scale,
                center = readerCenter,
                alpha = outlineAlpha,
                style = Stroke(width = stroke, pathEffect = pathEffect),
            )
            val logoSize = READER_DIAMETER_MM * LOGO_FRACTION * scale
            rotate(-degrees, readerCenter) {
                translate(readerCenter.x - logoSize / 2, readerCenter.y - logoSize / 2) {
                    with(logo) {
                        draw(
                            size = Size(logoSize, logoSize),
                            alpha = logoAlpha,
                            colorFilter = ColorFilter.tint(readerColor),
                        )
                    }
                }
            }
        }

        rotate(degrees) {
            drawReader(
                fillAlpha = 0.06f + 0.22f * settle,
                outlineAlpha = 0.55f + 0.45f * settle,
                logoAlpha = 1f,
            )
            drawPhone(
                schematic = schematic,
                phoneOrigin = phoneOrigin,
                scale = scale,
                tilt = sway.tilt.value,
                stroke = stroke,
                phoneColor = phoneColor,
                phoneOutline = phoneOutline,
                screenColor = screenColor,
                appAreaColor = appAreaColor,
            ) {
                drawReader(
                    fillAlpha = 0.06f + 0.1f * settle,
                    outlineAlpha = 0.6f + 0.4f * settle,
                    logoAlpha = 0.8f + 0.2f * settle,
                )
            }
        }
    }
}

private fun DrawScope.drawPhone(
    schematic: DeviceSchematic,
    phoneOrigin: Offset,
    scale: Float,
    tilt: Float,
    stroke: Float,
    phoneColor: Color,
    phoneOutline: Color,
    screenColor: Color,
    appAreaColor: Color,
    readerBehind: DrawScope.() -> Unit,
) {
    val bodySize = Size(schematic.widthMm * scale, schematic.heightMm * scale)
    val bodyCorner = CornerRadius(schematic.cornerRadiusMm * scale)
    val phoneCenter = phoneOrigin + Offset(bodySize.width / 2, bodySize.height / 2)
    rotate(tilt, phoneCenter) {
        drawRoundRect(
            color = phoneColor,
            topLeft = phoneOrigin,
            size = bodySize,
            cornerRadius = bodyCorner,
        )
        drawRoundRect(
            color = phoneOutline,
            topLeft = phoneOrigin,
            size = bodySize,
            cornerRadius = bodyCorner,
            style = Stroke(width = stroke),
        )
        val screen = schematic.screenMm
        val screenShape =
            Path().apply {
                addRoundRect(
                    RoundRect(
                        rect = Rect(phoneOrigin + screen.topLeft * scale, screen.size * scale),
                        cornerRadius = CornerRadius(schematic.screenCornerRadiusMm * scale),
                    ),
                )
            }
        drawPath(path = screenShape, color = screenColor)
        schematic.appAreaMm?.let { area ->
            clipPath(screenShape) {
                drawRect(
                    color = appAreaColor,
                    topLeft = phoneOrigin + area.topLeft * scale,
                    size = area.size * scale,
                )
            }
        }
        schematic.cutoutsMm.forEach { cutout ->
            drawRoundRect(
                color = phoneColor,
                topLeft = phoneOrigin + cutout.topLeft * scale,
                size = cutout.size * scale,
                cornerRadius = CornerRadius(cutout.minDimension * scale / 2),
            )
        }
        val bodyShape =
            Path().apply { addRoundRect(RoundRect(Rect(phoneOrigin, bodySize), bodyCorner)) }
        clipPath(bodyShape) { rotate(-tilt, phoneCenter) { readerBehind() } }
    }
}

private class MotionSway(val offset: State<Offset>, val tilt: State<Float>)

@Composable
private fun rememberMotionSway(rotation: Int): MotionSway {
    val context = LocalContext.current
    var target by remember { mutableStateOf(Offset.Zero) }
    var tiltTarget by remember { mutableStateOf(0f) }
    val enabled =
        remember(context) {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) > 0f
        }
    LifecycleResumeEffect(context, rotation, enabled) {
        val manager = context.getSystemService(SensorManager::class.java)
        val gyroscope = manager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        if (!enabled || manager == null || gyroscope == null) {
            return@LifecycleResumeEffect onPauseOrDispose {}
        }
        val lean = MotionLean()
        val listener =
            object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    lean.onRotationRate(
                        event.timestamp,
                        event.values[0].toDouble(),
                        event.values[1].toDouble(),
                        event.values[2].toDouble(),
                    )
                    val leanX = lean.leanX.toFloat()
                    val leanY = lean.leanY.toFloat()
                    val (x, y) =
                        when (rotation) {
                            Surface.ROTATION_90 -> -leanY to -leanX
                            Surface.ROTATION_180 -> -leanX to leanY
                            Surface.ROTATION_270 -> leanY to leanX
                            else -> leanX to -leanY
                        }
                    target = Offset(x, y) * SWAY_LIMIT_DP
                    tiltTarget = -lean.turnDegrees.toFloat()
                }

                override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
            }
        manager.registerListener(listener, gyroscope, SensorManager.SENSOR_DELAY_GAME)
        onPauseOrDispose { manager.unregisterListener(listener) }
    }
    val returnSpring = spring<Float>(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow)
    return MotionSway(
        offset =
            animateOffsetAsState(
                targetValue = target,
                animationSpec =
                    spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                label = "Preview sway",
            ),
        tilt = animateFloatAsState(tiltTarget, returnSpring, label = "Preview tilt"),
    )
}
