package com.spatialagents.app.spatial

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Live 3D free-placement pose of the Swarm Orbit entity relative to its home anchor inside the Hub.
 * All offsets are in meters in ECS local space (`+X` right, `+Y` up, `+Z` toward user).
 *
 * Offsets are strictly bounded inside the Hub Planar `WindowContainer` volume so PICO OS 6.3's
 * compositor container boundary never clips or fades the 3D orbit's outer edges. Continuing to pull
 * beyond the safe edge accumulates [pullBeyondMeters]; releasing once [wantsDetach] is true
 * seamlessly detaches the orbit into the freestanding Volumetric Desk Window.
 */
data class OrbitFreePose(
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val offsetZ: Float = 0f,
    val isDragging: Boolean = false,
    val overX: Float = 0f,
    val overY: Float = 0f,
    val overZ: Float = 0f,
    val pullBeyondMeters: Float = 0f,
) {
    /** True when the 3D Orbit has been moved more than 2 cm away from its home position. */
    val isDisplaced: Boolean
        get() = (offsetX * offsetX + offsetY * offsetY + offsetZ * offsetZ) > DISPLACED_THRESHOLD_SQ

    /** True when the user has dragged past the safe Hub boundary far enough to detach into the room. */
    val wantsDetach: Boolean
        get() = isDragging && pullBeyondMeters >= OrbitFreeDragMath.DETACH_OVERDRAG_METERS

    companion object {
        const val DISPLACED_THRESHOLD_SQ = 0.0004f // (0.02 m)^2
    }
}

/**
 * Pure-Kotlin 3D free-dragging math for grabbing and positioning the live Swarm Orbit smoothly
 * within the Hub Planar `WindowContainer` with zero compositor edge clipping/fading, plus
 * pull-past-edge detach detection for popping out into the freestanding Volumetric Desk Orbit.
 */
object OrbitFreeDragMath {
    // Safe Hub Planar bounds (accounts for SwarmOrbit3DScene half-extents ~0.18m X / ~0.095m Y / ~0.11m Z,
    // orbitRootZ = 0.025m, center-column offset ~0.025m, max ~1.12x scale, and 4.5-8cm edge-fade margin).
    const val MIN_X = -0.19f
    const val MAX_X = 0.19f
    const val MIN_Y = -0.11f
    const val MAX_Y = 0.11f
    const val MIN_Z = -0.01f
    const val MAX_Z = 0.19f

    /** Distance dragged past the safe Hub boundary before releasing detaches into the room. */
    const val DETACH_OVERDRAG_METERS = 0.12f

    /** Maximum stored per-axis overdrag so pulling back inside immediately cancels detach. */
    const val MAX_OVERDRAG_METERS = 0.20f

    const val HUB_PITCH_DEG = 18f
    const val DESK_PITCH_DEG = 4f

    private fun updateAxis(
        clampedPos: Float,
        over: Float,
        delta: Float,
        minVal: Float,
        maxVal: Float,
    ): Pair<Float, Float> {
        val virtual = clampedPos + over + delta
        return when {
            virtual > maxVal -> maxVal to (virtual - maxVal).coerceAtMost(MAX_OVERDRAG_METERS)
            virtual < minVal -> minVal to (virtual - minVal).coerceAtLeast(-MAX_OVERDRAG_METERS)
            else -> virtual to 0f
        }
    }

    fun applySpatialDeltaMeters(
        current: OrbitFreePose,
        dxMeters: Float,
        dyMeters: Float,
        dzMeters: Float,
    ): OrbitFreePose {
        val (nx, ox) = updateAxis(current.offsetX, current.overX, dxMeters, MIN_X, MAX_X)
        val (ny, oy) = updateAxis(current.offsetY, current.overY, dyMeters, MIN_Y, MAX_Y)
        val (nz, oz) = updateAxis(current.offsetZ, current.overZ, dzMeters, MIN_Z, MAX_Z)
        val pullBeyond = sqrt(ox * ox + oy * oy + oz * oz)
        return current.copy(
            offsetX = nx,
            offsetY = ny,
            offsetZ = nz,
            overX = ox,
            overY = oy,
            overZ = oz,
            pullBeyondMeters = pullBeyond,
        )
    }

    /**
     * Smoothly tilts the 3D Orbit from its Hub viewing angle (`18°` at `y >= -0.02m`)
     * down to a flatter `4°` tabletop presentation as it reaches `MIN_Y (-0.11m)`.
     */
    fun computeAdaptivePitchDeg(offsetY: Float): Float {
        if (offsetY >= -0.02f) return HUB_PITCH_DEG
        if (offsetY <= MIN_Y) return DESK_PITCH_DEG
        val u = ((-0.02f - offsetY) / (-0.02f - MIN_Y)).coerceIn(0f, 1f)
        val smooth = u * u * (3f - 2f * u)
        return HUB_PITCH_DEG + (DESK_PITCH_DEG - HUB_PITCH_DEG) * smooth
    }

    /**
     * Gentle tactile lift (`1.03x`) while actively pinched/dragged, plus modest spatial
     * presence (up to `1.12x`) when pulled forward so the orbit never expands into window walls.
     */
    fun computeAdaptiveScale(offsetZ: Float, isDragging: Boolean): Float {
        val pullT = (offsetZ / MAX_Z).coerceIn(0f, 1f)
        val basePresence = 1.0f + 0.12f * pullT
        val dragBoost = if (isDragging) 1.03f else 1.0f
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
