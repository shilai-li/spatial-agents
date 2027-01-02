package com.spatialagents.app.spatial

import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.KanbanColumn
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pixel anchor reported by Compose layout (`onGloballyPositioned`) relative to the unified
 * Kanban board overlay container.
 */
data class KanbanAnchorPx(
    val centerX: Float,
    val centerY: Float,
)

/**
 * Dimensions of the unified board overlay container in pixels.
 */
data class KanbanViewportPx(
    val widthPx: Float,
    val heightPx: Float,
)

/**
 * Semantic location of a 3D bot inside the unified Vibe Kanban SpatialView.
 */
enum class KanbanBotPlacement {
    BENCH_ORCHESTRATOR,
    BENCH_STANDBY,
    CARD_CODING,
    CARD_REVIEW,
}

/**
 * Desired 3D target for one bot (`slotIndex == -1` for Center Orchestrator, `0..3` for Specialists).
 */
data class KanbanBotTarget(
    val slotIndex: Int,
    val placement: KanbanBotPlacement,
    val positionMeters: WirePoint3f,
    val status: AgentStatus,
    val assetPath: String,
    val accentHex: Long,
    val isFocused: Boolean = false,
    val isError: Boolean = false,
    val cardId: String? = null,
)

/**
 * Result of evaluating an animated 3D parabolic leap between two spatial anchors (e.g. Top Bench
 * onto a Backlog card, Coding card onto Review card, or 360° celebration flip back to Bench).
 */
data class BotLeapPose(
    val position: WirePoint3f,
    val spinYawDeg: Float,
    val scaleX: Float,
    val scaleY: Float,
    val scaleZ: Float,
)

/**
 * Pure-Kotlin 3D coordinate mapping & parabolic leap choreography for the single-`SpatialView`
 * 3D Spatial Vibe Kanban board. Fully JVM-testable without Android or ECS dependencies.
 */
object VibeKanban3DMath {

    /**
     * Local Z positions inside the unified `Box3D(requiredDepth = 220.dp)` `SpatialView`.
     *
     * Because PICO SpatialUI centers the `SpatialView` origin at `requiredDepth / 2` (`+110.dp`
     * ≈ `+0.08m` in front of the `z = 0.dp` Planar window glass):
     * - `BENCH_Z` rests gracefully above the top shelf ledge (`-0.018m` local -> `+~0.06m` world)
     * - `CODING_CARD_Z` perches right on the `+12dp` In Progress card shoulder (`+0.008m` local)
     * - `REVIEW_CARD_Z` steps forward toward the user in front of the `+28dp` Needs Review card (`+0.068m` local)
     */
    const val BENCH_ORCHESTRATOR_Z_M = 0.004f
    const val BENCH_STANDBY_Z_M = -0.012f
    const val CODING_CARD_Z_M = 0.010f
    const val REVIEW_CARD_Z_M = 0.036f

    /** Minimum 3D distance (meters) between old and new target before triggering a full parabolic leap. */
    const val LEAP_TRIGGER_DIST_M = 0.045f

    /** Duration of a 3D bot leap across the board in seconds. */
    const val LEAP_DURATION_SEC = 0.56f

    /**
     * Converts a 2D Compose pixel anchor inside [viewport] into `SpatialView`-local 3D meters
     * (origin at viewport geometric center, `+X` right, `+Y` up).
     */
    fun pxAnchorToSceneMeters(
        anchor: KanbanAnchorPx,
        viewport: KanbanViewportPx,
        metersPerPx: Float,
        zMeters: Float,
    ): WirePoint3f {
        if (viewport.widthPx <= 1f || viewport.heightPx <= 1f || metersPerPx <= 0f) {
            return WirePoint3f(0f, 0f, zMeters)
        }
        val dxPx = anchor.centerX - viewport.widthPx * 0.5f
        val dyPx = anchor.centerY - viewport.heightPx * 0.5f
        return WirePoint3f(
            x = dxPx * metersPerPx,
            y = -dyPx * metersPerPx,
            z = zMeters,
        )
    }

    /**
     * Fallback normalized positions when Compose has not yet reported layout bounds on frame 1.
     */
    fun fallbackBenchAnchor(
        slotIndex: Int,
        viewport: KanbanViewportPx,
    ): KanbanAnchorPx {
        val fracX = when (slotIndex) {
            -1 -> 0.50f
            0 -> 0.16f
            1 -> 0.32f
            2 -> 0.68f
            3 -> 0.84f
            else -> 0.50f
        }
        val fracY = if (slotIndex == -1) 0.095f else 0.102f
        return KanbanAnchorPx(
            centerX = viewport.widthPx * fracX,
            centerY = viewport.heightPx * fracY,
        )
    }

    fun targetZForPlacement(placement: KanbanBotPlacement): Float = when (placement) {
        KanbanBotPlacement.BENCH_ORCHESTRATOR -> BENCH_ORCHESTRATOR_Z_M
        KanbanBotPlacement.BENCH_STANDBY -> BENCH_STANDBY_Z_M
        KanbanBotPlacement.CARD_CODING -> CODING_CARD_Z_M
        KanbanBotPlacement.CARD_REVIEW -> REVIEW_CARD_Z_M
    }

    fun placementForColumn(column: KanbanColumn): KanbanBotPlacement = when (column) {
        KanbanColumn.CODING -> KanbanBotPlacement.CARD_CODING
        KanbanColumn.REVIEW -> KanbanBotPlacement.CARD_REVIEW
        KanbanColumn.PLAN,
        KanbanColumn.SHIPPED,
        -> KanbanBotPlacement.BENCH_STANDBY
    }

    fun distanceMeters(a: WirePoint3f, b: WirePoint3f): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        val dz = a.z - b.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    /**
     * Evaluates a juicy 3D parabolic leap from [from] to [to] over normalized progress `u in 0..1`.
     * Adds both `+Y` height and `+Z` stereo pop-out so the bot physically leaps out over the
     * glass Kanban columns, with squash-and-stretch and an optional 360° celebration spin!
     */
    fun evaluateParabolicLeap(
        from: WirePoint3f,
        to: WirePoint3f,
        progress: Float,
        arcHeightY: Float = 0.055f,
        arcPopZ: Float = 0.062f,
        celebrateFlip: Boolean = false,
    ): BotLeapPose {
        val u = progress.coerceIn(0f, 1f)
        // Cubic ease-in-out for horizontal travel
        val eased = if (u < 0.5f) {
            4f * u * u * u
        } else {
            val inv = -2f * u + 2f
            1f - (inv * inv * inv) * 0.5f
        }
        val parabola = 4f * u * (1f - u) // 0 at ends, 1 at midpoint

        val x = from.x + (to.x - from.x) * eased
        val y = from.y + (to.y - from.y) * eased + parabola * arcHeightY
        val z = from.z + (to.z - from.z) * eased + parabola * arcPopZ

        // Subtle anticipation stretch mid-air and landing squash near u = 0.9
        val stretch = sin(u * PI.toFloat()) * 0.14f
        val landingSquash = if (u > 0.82f) {
            sin(((u - 0.82f) / 0.18f) * PI.toFloat()) * 0.15f
        } else {
            0f
        }
        val scaleY = (1f + stretch - landingSquash).coerceIn(0.80f, 1.24f)
        val scaleXZ = (1f - stretch * 0.45f + landingSquash * 0.65f).coerceIn(0.85f, 1.18f)

        val spin = if (celebrateFlip) {
            eased * 360f
        } else {
            sin(u * PI.toFloat()) * 18f
        }

        return BotLeapPose(
            position = WirePoint3f(x, y, z),
            spinYawDeg = spin,
            scaleX = scaleXZ,
            scaleY = scaleY,
            scaleZ = scaleXZ,
        )
    }

    /**
     * Elevated `+Z` Bezier control point for neural handoff arcs arching cleanly over the
     * 2D Kanban columns toward the user so arcs never clip behind card glass.
     */
    fun neuralArcControlPoint(
        from: WirePoint3f,
        to: WirePoint3f,
        archY: Float = 0.028f,
        archZ: Float = 0.048f,
    ): WirePoint3f = WirePoint3f(
        x = (from.x + to.x) * 0.5f,
        y = maxOf(from.y, to.y) + archY,
        z = maxOf(from.z, to.z) + archZ,
    )
}
