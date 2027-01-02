package com.spatialagents.app.spatial

/**
 * Pure-Kotlin timing choreography for the snappy ~1.20s Spatial Launch Animation on PICO OS 6.3
 * Planar windows (`materialbackground = 1`):
 * - `0.00s..0.40s`: 2D Cloud Crystal panels start immediately visible (`>= 0.25f` alpha, never a
 *   blank window) and settle smoothly to `1.0f` with a crisp `8dp -> 0dp` slide-up.
 * - `0.00s..0.45s`: 3D Center Orchestrator springs in (`0.12f -> 1.08f -> 1.0f`) over the ripple pedestal.
 * - `0.18s..0.80s`: Emerald neural wires grow sequentially outward from the Orchestrator.
 * - `0.35s..0.95s`: Outer specialist bots spring into orbit right as their wires connect.
 * - `>= 1.20s`: Exact steady state (`1f` scales/alphas, `0f` offsets, `isComplete = true`).
 */
data class LaunchChoreographyFrame(
    val rippleScale: Float,
    val orchestratorScale: Float,
    val orchestratorRiseY: Float,
    val windowExpandX: Float,
    val windowExpandY: Float,
    val windowGlassAlpha: Float,
    val wakeShockwaveProgress: Float,
    val headerAlpha: Float,
    val sidebarAlpha: Float,
    val sidebarOffsetDp: Float,
    val rightColAlpha: Float,
    val rightColOffsetDp: Float,
    val bottomAlpha: Float,
    val bottomOffsetDp: Float,
    val augmentAlpha: Float,
    val brandCurtainAlpha: Float,
    val isComplete: Boolean,
)

object SpatialLaunchAnimator {
    const val LAUNCH_DURATION_SEC = 1.20f

    private const val UI_SLIDE_DP = 8f
    private const val ORCH_RISE_START_Y = -0.022f

    fun evaluate(elapsedSec: Float): LaunchChoreographyFrame {
        if (elapsedSec >= LAUNCH_DURATION_SEC) {
            return LaunchChoreographyFrame(
                rippleScale = 1f,
                orchestratorScale = 1f,
                orchestratorRiseY = 0f,
                windowExpandX = 1f,
                windowExpandY = 1f,
                windowGlassAlpha = 1f,
                wakeShockwaveProgress = 1f,
                headerAlpha = 1f,
                sidebarAlpha = 1f,
                sidebarOffsetDp = 0f,
                rightColAlpha = 1f,
                rightColOffsetDp = 0f,
                bottomAlpha = 1f,
                bottomOffsetDp = 0f,
                augmentAlpha = 1f,
                brandCurtainAlpha = 0f,
                isComplete = true,
            )
        }

        val t = elapsedSec.coerceAtLeast(0f)

        // 0.00s..0.45s: 3D Center Orchestrator & ripple pedestal spring awake
        val orchU = windowProgress(t, 0.00f, 0.45f)
        val orchEase = easeOutCubic(orchU)
        val rippleScale = 0.20f + (1.0f - 0.20f) * orchEase
        val orchestratorScale = springOvershoot(orchU, startScale = 0.12f, overshootPeak = 1.08f)
        val orchestratorRiseY = ORCH_RISE_START_Y * (1f - orchEase)

        // 0.00s..0.40s: 2D panels start visibly (>= 0.25f alpha, zero blank-window flash) and settle to 1.0f
        val headerEase = easeOutCubic(windowProgress(t, 0.00f, 0.32f))
        val sidebarEase = easeOutCubic(windowProgress(t, 0.00f, 0.36f))
        val rightColEase = easeOutCubic(windowProgress(t, 0.00f, 0.38f))
        val bottomEase = easeOutCubic(windowProgress(t, 0.00f, 0.40f))
        val augmentEase = easeOutCubic(windowProgress(t, 0.00f, 0.40f))

        val headerAlpha = 0.35f + 0.65f * headerEase
        val sidebarAlpha = 0.28f + 0.72f * sidebarEase
        val sidebarOffsetDp = UI_SLIDE_DP * (1f - sidebarEase)
        val rightColAlpha = 0.28f + 0.72f * rightColEase
        val rightColOffsetDp = UI_SLIDE_DP * (1f - rightColEase)
        val bottomAlpha = 0.28f + 0.72f * bottomEase
        val bottomOffsetDp = UI_SLIDE_DP * (1f - bottomEase)
        val augmentAlpha = 0.30f + 0.70f * augmentEase

        // Subtle wake-up whisper fades out cleanly by 0.60s
        val brandCurtainAlpha = when {
            t <= 0f || t >= 0.60f -> 0f
            t < 0.14f -> easeOutCubic(t / 0.14f)
            t <= 0.35f -> 1f
            else -> 1f - easeOutCubic((t - 0.35f) / (0.60f - 0.35f))
        }

        // Single emerald wake-up shockwave sweeping across the 3D stage (0.72s..1.20s)
        val wakeShockwaveProgress = easeOutCubic(windowProgress(t, 0.72f, LAUNCH_DURATION_SEC))

        return LaunchChoreographyFrame(
            rippleScale = rippleScale,
            orchestratorScale = orchestratorScale,
            orchestratorRiseY = orchestratorRiseY,
            windowExpandX = 1f,
            windowExpandY = 1f,
            windowGlassAlpha = 1f,
            wakeShockwaveProgress = wakeShockwaveProgress,
            headerAlpha = headerAlpha,
            sidebarAlpha = sidebarAlpha,
            sidebarOffsetDp = sidebarOffsetDp,
            rightColAlpha = rightColAlpha,
            rightColOffsetDp = rightColOffsetDp,
            bottomAlpha = bottomAlpha,
            bottomOffsetDp = bottomOffsetDp,
            augmentAlpha = augmentAlpha,
            brandCurtainAlpha = brandCurtainAlpha,
            isComplete = false,
        )
    }

    /**
     * Staggered emerald neural wire growth cap (`0f..1f`) per outer slot (`0.18s..0.80s`).
     */
    fun slotWireCap(elapsedSec: Float, slotIndex: Int): Float {
        if (elapsedSec >= LAUNCH_DURATION_SEC) return 1f
        val t = elapsedSec.coerceAtLeast(0f)
        val start = 0.18f + slotIndex.coerceAtLeast(0) * 0.10f
        return easeOutCubic(windowProgress(t, start, start + 0.32f))
    }

    /**
     * Staggered elastic spring scale (`0.01f -> 1.08f -> 1f`) per outer specialist bot (`0.35s..0.95s`).
     */
    fun slotBotSpringScale(elapsedSec: Float, slotIndex: Int): Float {
        if (elapsedSec >= LAUNCH_DURATION_SEC) return 1f
        val t = elapsedSec.coerceAtLeast(0f)
        val start = 0.35f + slotIndex.coerceAtLeast(0) * 0.10f
        val u = windowProgress(t, start, start + 0.30f)
        return springOvershoot(u, startScale = 0.01f, overshootPeak = 1.08f)
    }

    private fun windowProgress(t: Float, start: Float, end: Float): Float {
        if (t <= start) return 0f
        if (t >= end) return 1f
        return ((t - start) / (end - start)).coerceIn(0f, 1f)
    }

    private fun easeOutCubic(u: Float): Float {
        val x = u.coerceIn(0f, 1f)
        val inv = 1f - x
        return 1f - inv * inv * inv
    }

    private fun springOvershoot(
        u: Float,
        startScale: Float,
        overshootPeak: Float = 1.08f,
    ): Float {
        if (u <= 0f) return startScale
        if (u >= 1f) return 1f
        val peakU = 0.62f
        return if (u <= peakU) {
            val p = u / peakU
            startScale + (overshootPeak - startScale) * easeOutCubic(p)
        } else {
            val p = (u - peakU) / (1f - peakU)
            val smooth = p * p * (3f - 2f * p)
            overshootPeak + (1f - overshootPeak) * smooth
        }
    }
}
