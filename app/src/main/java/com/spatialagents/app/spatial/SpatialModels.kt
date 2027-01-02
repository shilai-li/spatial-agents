package com.spatialagents.app.spatial

import com.spatialagents.app.backend.AgentStatus

/**
 * Pure-Kotlin color and spacing helpers for Shared Space Mixed Reality windows and 3D Agent Pods.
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

/**
 * Standardized PICO OS 6.3 inter-window spatial separation constants so every secondary
 * `WindowContainer` maintains generous breathing room from the main Hub window and bottom Augment:
 * - [SIDE_GAP_DP] (`72.dp`): right-side Terminal, left-side 3D Account Quota & 3D Agent Pods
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
