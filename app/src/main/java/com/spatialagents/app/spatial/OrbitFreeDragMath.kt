package com.spatialagents.app.spatial

import kotlin.math.abs

/**
 * Live 3D free-placement pose of the Swarm Orbit entity relative to its home anchor inside the Hub.
 * All offsets are in meters in ECS local space (`+X` right, `+Y` up, `+Z` toward user).
 */
data class OrbitFreePose(
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val offsetZ: Float = 0f,
    val isDragging: Boolean = false,
) {
    /** True when the 3D Orbit has been moved more than 2 cm away from its home position. */
    val isDisplaced: Boolean
        get() = (offsetX * offsetX + offsetY * offsetY + offsetZ * offsetZ) > DISPLACED_THRESHOLD_SQ

    companion object {
        const val DISPLACED_THRESHOLD_SQ = 0.0004f // (0.02 m)^2
    }
}

/**
 * Pure-Kotlin 3D free-dragging math for grabbing and positioning the live Swarm Orbit anywhere
 * in 3D space (left, right, closer, or lowered flat onto a physical desk surface).
 */
object OrbitFreeDragMath {
    const val MIN_X = -1.2f
    const val MAX_X = 1.2f
    const val MIN_Y = -0.85f
    const val MAX_Y = 0.75f
    const val MIN_Z = -0.25f
    const val MAX_Z = 0.95f

    const val HUB_PITCH_DEG = 18f
    const val DESK_PITCH_DEG = 0f

    fun applySpatialDeltaMeters(
        current: OrbitFreePose,
        dxMeters: Float,
        dyMeters: Float,
        dzMeters: Float,
    ): OrbitFreePose = current.copy(
        offsetX = (current.offsetX + dxMeters).coerceIn(MIN_X, MAX_X),
        offsetY = (current.offsetY + dyMeters).coerceIn(MIN_Y, MAX_Y),
        offsetZ = (current.offsetZ + dzMeters).coerceIn(MIN_Z, MAX_Z),
    )

    /**
     * Smoothly levels the 3D Orbit from its tilted Hub viewing angle (`18°` at `y >= -0.04m`)
     * down to flat horizontal tabletop orientation (`0°` when lowered toward a desk `y <= -0.20m`).
     */
    fun computeAdaptivePitchDeg(offsetY: Float): Float {
        if (offsetY >= -0.04f) return HUB_PITCH_DEG
        if (offsetY <= -0.20f) return DESK_PITCH_DEG
        val u = ((-0.04f - offsetY) / (-0.04f - (-0.20f))).coerceIn(0f, 1f)
        val smooth = u * u * (3f - 2f * u)
        return HUB_PITCH_DEG + (DESK_PITCH_DEG - HUB_PITCH_DEG) * smooth
    }

    /**
     * Subtle tactile lift (`1.04x`) while actively pinched/dragged, plus slightly larger spatial
     * presence (up to `1.28x`) when pulled forward into open room space.
     */
    fun computeAdaptiveScale(offsetZ: Float, isDragging: Boolean): Float {
        val pullT = (offsetZ / 0.55f).coerceIn(0f, 1f)
        val basePresence = 1.0f + 0.28f * pullT
        val dragBoost = if (isDragging) 1.04f else 1.0f
        return basePresence * dragBoost
    }

    /**
     * Smooth spring-glide step back toward home `(0, 0, 0)` when the user taps **Dock Orbit**.
     */
    fun stepTowardHome(current: OrbitFreePose, factor: Float): OrbitFreePose {
        val f = factor.coerceIn(0f, 1f)
        val nx = current.offsetX * (1f - f)
        val ny = current.offsetY * (1f - f)
        val nz = current.offsetZ * (1f - f)
        return if (abs(nx) < 0.002f && abs(ny) < 0.002f && abs(nz) < 0.002f) {
            OrbitFreePose(0f, 0f, 0f, isDragging = false)
        } else {
            OrbitFreePose(nx, ny, nz, isDragging = false)
        }
    }
}
