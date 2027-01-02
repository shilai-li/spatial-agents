package com.spatialagents.app.spatial

import com.spatialagents.app.backend.QuotaHealth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaCapsule3DMathTest {

    @Test
    fun computeDimensionsStrictlyFitsInsidePhysicalSlotBounds() {
        // 40.dp x 56.dp x 26.dp at ~0.000735 m/dp
        val slotW = 40f * 0.000735f
        val slotH = 56f * 0.000735f
        val slotD = 26f * 0.000735f

        val dims = QuotaCapsule3DMath.computeDimensions(slotW, slotH, slotD)

        assertTrue("Outer height must stay inside slotHeightM", dims.outerHeightM < slotH)
        assertTrue("Outer diameter must stay inside slotWidthM", dims.outerRadiusM * 2f < slotW)
        assertTrue("Outer diameter must stay inside slotDepthM", dims.outerRadiusM * 2f < slotD)
        assertTrue("Outer capsule height must exceed diameter (valid capsule)", dims.outerHeightM > dims.outerRadiusM * 2f)

        assertTrue("Inner height must fit inside outer glass shell", dims.innerMaxHeightM < dims.outerHeightM)
        assertTrue("Inner radius must fit inside outer glass shell", dims.innerRadiusM < dims.outerRadiusM)
        assertTrue("Inner capsule height must exceed inner diameter", dims.innerMaxHeightM > dims.innerRadiusM * 2f)
    }

    @Test
    fun fillTransformScalesAndAnchorsLiquidAtBottomOfCapsule() {
        val dims = QuotaCapsule3DMath.computeDimensions(0.030f, 0.042f, 0.020f)
        val bottomY = -dims.innerMaxHeightM * 0.5f

        val (scale0, center0) = QuotaCapsule3DMath.fillTransform(0f, dims)
        assertEquals(0f, scale0, 0f)
        assertEquals(bottomY, center0, 1e-5f)

        val (scaleTiny, centerTiny) = QuotaCapsule3DMath.fillTransform(2f, dims)
        assertEquals(0.10f, scaleTiny, 1e-5f)
        assertEquals(bottomY + dims.innerMaxHeightM * 0.05f, centerTiny, 1e-5f)

        val (scale10, center10) = QuotaCapsule3DMath.fillTransform(10f, dims)
        assertEquals(0.10f, scale10, 1e-5f)
        assertEquals(bottomY + dims.innerMaxHeightM * 0.05f, center10, 1e-5f)

        val (scale50, center50) = QuotaCapsule3DMath.fillTransform(50f, dims)
        assertEquals(0.50f, scale50, 1e-5f)
        assertEquals(bottomY + dims.innerMaxHeightM * 0.25f, center50, 1e-5f)

        val (scale100, center100) = QuotaCapsule3DMath.fillTransform(100f, dims)
        assertEquals(1.0f, scale100, 1e-5f)
        assertEquals(0f, center100, 1e-5f)
    }

    @Test
    fun capsuleColorRgbDistinguishesHealthStates() {
        val healthy = QuotaCapsule3DMath.capsuleColorRgb(QuotaHealth.HEALTHY)
        val warning = QuotaCapsule3DMath.capsuleColorRgb(QuotaHealth.WARNING)
        val critical = QuotaCapsule3DMath.capsuleColorRgb(QuotaHealth.CRITICAL)
        val exhausted = QuotaCapsule3DMath.capsuleColorRgb(QuotaHealth.EXHAUSTED)

        assertTrue("Healthy should be emerald-dominant", healthy.g > healthy.r && healthy.g > healthy.b)
        assertTrue("Warning should be warm amber", warning.r > warning.b && warning.g > warning.b)
        assertTrue("Critical should be coral-red dominant", critical.r > critical.g && critical.r > critical.b)
        assertEquals(critical, exhausted)
    }

    @Test
    fun spatialWindowSpacingExceedsPicoMinimumAndClearsBottomAugment() {
        assertEquals(56, SpatialWindowSpacing.MIN_PICO_WINDOW_GAP_DP)
        assertTrue("SIDE_GAP_DP must be >= 56dp", SpatialWindowSpacing.SIDE_GAP_DP >= SpatialWindowSpacing.MIN_PICO_WINDOW_GAP_DP)
        assertTrue("TOP_GAP_DP must be >= 56dp", SpatialWindowSpacing.TOP_GAP_DP >= SpatialWindowSpacing.MIN_PICO_WINDOW_GAP_DP)
        assertTrue("BOTTOM_GAP_DP must be >= 112dp to clear bottom Augment bar", SpatialWindowSpacing.BOTTOM_GAP_DP >= 112)
        assertTrue("MODAL_LIFT_Z_DP must float overlays forward in +Z", SpatialWindowSpacing.MODAL_LIFT_Z_DP > 0)
    }
}
