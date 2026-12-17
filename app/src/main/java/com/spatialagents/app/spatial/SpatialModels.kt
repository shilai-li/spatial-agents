package com.spatialagents.app.spatial

import com.spatialagents.app.backend.AgentStatus
import kotlin.math.sqrt

/**
 * Pure-Kotlin color and placement helpers for 3D Agent Pods and MR Room Mode.
 * Kept free of native Android/PICO JNI calls so all spatial logic is JVM unit-testable.
 */
data class RgbColor(
    val r: Float,
    val g: Float,
    val b: Float,
    val a: Float = 1.0f,
)

data class Vec3f(
    val x: Float,
    val y: Float,
    val z: Float,
)

enum class PinSurfaceKind(val displayLabel: String) {
    WALL("Wall"),
    TABLE("Desk / Table"),
    SCREEN("Screen"),
    FALLBACK("Space"),
}

data class DetectedSurfaceInfo(
    val uuid: String,
    val surfaceKind: PinSurfaceKind,
    val isHorizontal: Boolean,
    val widthMeters: Float,
    val heightMeters: Float,
    val center: Vec3f,
    val yawDegrees: Float = 0f,
)

object SpatialPodStyle {

    fun ringColorFor(status: AgentStatus): RgbColor = when (status) {
        AgentStatus.RUNNING -> RgbColor(0.20f, 0.83f, 0.60f, 1.0f)        // Emerald
        AgentStatus.NEEDS_APPROVAL -> RgbColor(0.98f, 0.75f, 0.14f, 1.0f) // Amber
        AgentStatus.ERROR -> RgbColor(0.97f, 0.44f, 0.44f, 1.0f)          // Coral Red
        AgentStatus.IDLE -> RgbColor(0.58f, 0.64f, 0.72f, 1.0f)           // Cool Slate
    }

    fun coreColorFor(status: AgentStatus): RgbColor = when (status) {
        AgentStatus.RUNNING -> RgbColor(0.08f, 0.48f, 0.36f, 1.0f)
        AgentStatus.NEEDS_APPROVAL -> RgbColor(0.65f, 0.42f, 0.05f, 1.0f)
        AgentStatus.ERROR -> RgbColor(0.60f, 0.12f, 0.14f, 1.0f)
        AgentStatus.IDLE -> RgbColor(0.18f, 0.24f, 0.34f, 1.0f)
    }

    fun chassisColor(): RgbColor = RgbColor(0.10f, 0.14f, 0.22f, 1.0f)

    fun pulseScaleFor(status: AgentStatus): Float = when (status) {
        AgentStatus.NEEDS_APPROVAL -> 1.12f
        AgentStatus.ERROR -> 1.08f
        AgentStatus.RUNNING -> 1.03f
        AgentStatus.IDLE -> 1.00f
    }
}

object SpatialPlacementHelper {
    const val WALL_SURFACE_OFFSET_METERS = 0.12f
    const val DESK_SURFACE_OFFSET_METERS = 0.18f

    /**
     * Maps PICO `SemanticLabelType` / `PlaneOrientation` names to a supported pin surface,
     * returning `null` for unsupported surfaces (e.g. FLOOR, CEILING).
     */
    fun classifySurface(
        semanticLabelName: String,
        orientationName: String,
    ): PinSurfaceKind? {
        return when (semanticLabelName.uppercase()) {
            "WALL", "VIRTUAL_WALL", "WALL_ART" -> PinSurfaceKind.WALL
            "TABLE" -> PinSurfaceKind.TABLE
            "SCREEN" -> PinSurfaceKind.SCREEN
            "UNKNOWN" -> when (orientationName.uppercase()) {
                "VERTICAL" -> PinSurfaceKind.WALL
                "HORIZONTAL_UPWARD" -> PinSurfaceKind.TABLE
                else -> null
            }
            else -> null
        }
    }

    /**
     * Computes a clean 3D pod anchor position offset from a detected plane's center so the pod
     * rests slightly above a desk or slightly in front of a wall without clipping.
     */
    fun computePinPosition(
        surface: DetectedSurfaceInfo,
        normal: Vec3f = if (surface.isHorizontal) Vec3f(0f, 1f, 0f) else Vec3f(0f, 0f, 1f),
    ): Vec3f {
        val dist = if (surface.isHorizontal) {
            DESK_SURFACE_OFFSET_METERS
        } else {
            WALL_SURFACE_OFFSET_METERS
        }
        val len = sqrt(normal.x * normal.x + normal.y * normal.y + normal.z * normal.z)
        val nx = if (len > 1e-4f) normal.x / len else 0f
        val ny = if (len > 1e-4f) normal.y / len else if (surface.isHorizontal) 1f else 0f
        val nz = if (len > 1e-4f) normal.z / len else if (surface.isHorizontal) 0f else 1f
        return Vec3f(
            x = surface.center.x + nx * dist,
            y = surface.center.y + ny * dist,
            z = surface.center.z + nz * dist,
        )
    }

    /**
     * Computes a comfortable fallback MR anchor pose in front of the user when no room planes
     * have been detected yet (e.g. Demo Mode or unscanned room), staggering multiple pins
     * horizontally so they never overlap.
     */
    fun computeFallbackPosition(existingPinCount: Int): Vec3f {
        val slot = existingPinCount % 5
        val xOffset = (slot - 2) * 0.42f
        val yOffset = 1.38f + (existingPinCount / 5) * 0.36f
        return Vec3f(x = xOffset, y = yOffset, z = -1.65f)
    }
}

/**
 * Standardized PICO OS 6.3 inter-window spatial separation constants so every secondary
 * `WindowContainer` maintains generous breathing room from the main Hub window and bottom Augment:
 * - [SIDE_GAP_DP] (`72.dp`): right-side Terminal & 3D Account Quota, left-side 3D Agent Pods
 * - [TOP_GAP_DP] (`72.dp`): top-anchored secondary panels
 * - [BOTTOM_GAP_DP] (`128.dp`): Desk Orbit below Hub (clears the bottom Augment bar)
 */
object SpatialWindowSpacing {
    const val MIN_PICO_WINDOW_GAP_DP = 56
    const val SIDE_GAP_DP = 72
    const val TOP_GAP_DP = 72
    const val BOTTOM_GAP_DP = 128
    const val MODAL_LIFT_Z_DP = 48
}
