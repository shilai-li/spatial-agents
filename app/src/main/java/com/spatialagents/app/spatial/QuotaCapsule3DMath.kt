package com.spatialagents.app.spatial

import com.spatialagents.app.backend.QuotaHealth

/**
 * Physical dimensions (in meters) for a single minimal rounded 3D glass quota capsule embedded
 * flush inside a 2D provider row slot.
 */
data class CapsuleDimensions(
    val outerHeightM: Float,
    val outerRadiusM: Float,
    val innerMaxHeightM: Float,
    val innerRadiusM: Float,
)

/**
 * Pure-Kotlin geometry & color helpers for [com.spatialagents.app.ui.QuotaCapsule3DView].
 * Guarantees every capsule strictly fits within its host `(slotWidthM, slotHeightM, slotDepthM)`
 * box with zero overflow or clipping.
 */
object QuotaCapsule3DMath {

    fun computeDimensions(
        slotWidthM: Float,
        slotHeightM: Float,
        slotDepthM: Float,
    ): CapsuleDimensions {
        val safeW = slotWidthM.coerceAtLeast(0.004f)
        val safeH = slotHeightM.coerceAtLeast(0.008f)
        val safeD = slotDepthM.coerceAtLeast(0.004f)

        val outerHeightM = safeH * 0.78f
        val outerRadiusM = minOf(safeW * 0.24f, safeD * 0.34f, outerHeightM * 0.24f)
        val innerMaxHeightM = outerHeightM * 0.86f
        val innerRadiusM = outerRadiusM * 0.78f

        return CapsuleDimensions(
            outerHeightM = outerHeightM,
            outerRadiusM = outerRadiusM,
            innerMaxHeightM = innerMaxHeightM,
            innerRadiusM = innerRadiusM,
        )
    }

    /**
     * Computes `(scaleY, centerY)` for the inner liquid capsule mesh (built at height
     * `dims.innerMaxHeightM`). Returns `(0f, -dims.innerMaxHeightM * 0.5f)` when empty (`<= 0.5%`),
     * and preserves at least `0.10f` height for tiny non-zero quotas so it stays a smooth drop.
     */
    fun fillTransform(
        percent: Float,
        dims: CapsuleDimensions,
    ): Pair<Float, Float> {
        if (percent <= 0.5f) {
            return 0f to (-dims.innerMaxHeightM * 0.5f)
        }
        val scaleY = (percent / 100f).coerceIn(0f, 1f).coerceAtLeast(0.10f)
        val centerY = -dims.innerMaxHeightM * 0.5f + (dims.innerMaxHeightM * scaleY) * 0.5f
        return scaleY to centerY
    }

    fun capsuleColorRgb(health: QuotaHealth): RgbColor = when (health) {
        QuotaHealth.HEALTHY -> RgbColor(0.14f, 0.86f, 0.54f, 1f)
        QuotaHealth.WARNING -> RgbColor(0.95f, 0.64f, 0.14f, 1f)
        QuotaHealth.CRITICAL, QuotaHealth.EXHAUSTED -> RgbColor(0.94f, 0.32f, 0.38f, 1f)
    }
}
