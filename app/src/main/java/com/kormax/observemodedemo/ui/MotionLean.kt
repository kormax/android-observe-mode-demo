package com.kormax.observemodedemo.ui

import kotlin.math.PI
import kotlin.math.exp

private const val RETURN_SECONDS = 0.4
private const val MAX_STEP_SECONDS = 0.05
private const val FULL_LEAN_RADIANS = 0.35
private const val TURN_GAIN = 0.25
private const val TURN_LIMIT_DEGREES = 4.0

class MotionLean {
    var leanX = 0.0
        private set

    var leanY = 0.0
        private set

    var turnDegrees = 0.0
        private set

    private var lastTimestampNanos = 0L
    private var pitch = 0.0
    private var roll = 0.0
    private var yaw = 0.0

    fun onRotationRate(timestampNanos: Long, x: Double, y: Double, z: Double) {
        if (lastTimestampNanos == 0L) {
            lastTimestampNanos = timestampNanos
            return
        }
        val step = ((timestampNanos - lastTimestampNanos) / 1e9).coerceIn(0.0, MAX_STEP_SECONDS)
        lastTimestampNanos = timestampNanos
        val decay = exp(-step / RETURN_SECONDS)
        pitch = (pitch + x * step) * decay
        roll = (roll + y * step) * decay
        yaw = (yaw + z * step) * decay
        leanX = (-roll / FULL_LEAN_RADIANS).coerceIn(-1.0, 1.0)
        leanY = (pitch / FULL_LEAN_RADIANS).coerceIn(-1.0, 1.0)
        turnDegrees = (yaw * 180 / PI * TURN_GAIN).coerceIn(-TURN_LIMIT_DEGREES, TURN_LIMIT_DEGREES)
    }
}
