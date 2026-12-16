package com.spatialagents.app.spatial

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbitFreeDragMathTest {

    @Test
    fun spatialDeltaAccumulatesAndClampsToSafeRoomBounds() {
        val start = OrbitFreePose()
        val moved = OrbitFreeDragMath.applySpatialDeltaMeters(start, 0.35f, -0.25f, 0.40f)
        assertEquals(0.35f, moved.offsetX, 0.0001f)
        assertEquals(-0.25f, moved.offsetY, 0.0001f)
        assertEquals(0.40f, moved.offsetZ, 0.0001f)

        val clampedHigh = OrbitFreeDragMath.applySpatialDeltaMeters(moved, 5.0f, 5.0f, 5.0f)
        assertEquals(OrbitFreeDragMath.MAX_X, clampedHigh.offsetX, 0f)
        assertEquals(OrbitFreeDragMath.MAX_Y, clampedHigh.offsetY, 0f)
        assertEquals(OrbitFreeDragMath.MAX_Z, clampedHigh.offsetZ, 0f)

        val clampedLow = OrbitFreeDragMath.applySpatialDeltaMeters(moved, -5.0f, -5.0f, -5.0f)
        assertEquals(OrbitFreeDragMath.MIN_X, clampedLow.offsetX, 0f)
        assertEquals(OrbitFreeDragMath.MIN_Y, clampedLow.offsetY, 0f)
        assertEquals(OrbitFreeDragMath.MIN_Z, clampedLow.offsetZ, 0f)
    }

    @Test
    fun displacementDetectsMovementBeyondTwoCentimeters() {
        assertFalse(OrbitFreePose(0f, 0f, 0f).isDisplaced)
        assertFalse(OrbitFreePose(0.01f, 0.01f, 0.01f).isDisplaced)
        assertTrue(OrbitFreePose(0.03f, 0f, 0f).isDisplaced)
        assertTrue(OrbitFreePose(0f, -0.15f, 0.25f).isDisplaced)
    }

    @Test
    fun adaptivePitchLevelsSmoothlyToFlatTabletopWhenLowered() {
        assertEquals(18f, OrbitFreeDragMath.computeAdaptivePitchDeg(0.10f), 0.0001f)
        assertEquals(18f, OrbitFreeDragMath.computeAdaptivePitchDeg(-0.04f), 0.0001f)
        val mid = OrbitFreeDragMath.computeAdaptivePitchDeg(-0.12f)
        assertEquals(9f, mid, 0.01f)
        assertEquals(0f, OrbitFreeDragMath.computeAdaptivePitchDeg(-0.20f), 0.0001f)
        assertEquals(0f, OrbitFreeDragMath.computeAdaptivePitchDeg(-0.50f), 0.0001f)
    }

    @Test
    fun adaptiveScaleLiftsWhileDraggingAndGrowsWhenPulledForward() {
        assertEquals(1.0f, OrbitFreeDragMath.computeAdaptiveScale(0f, isDragging = false), 0.0001f)
        assertEquals(1.04f, OrbitFreeDragMath.computeAdaptiveScale(0f, isDragging = true), 0.0001f)
        val pulled = OrbitFreeDragMath.computeAdaptiveScale(0.60f, isDragging = false)
        assertEquals(1.28f, pulled, 0.0001f)
        assertTrue(
            "Actively dragging while pulled forward should apply tactile lift",
            OrbitFreeDragMath.computeAdaptiveScale(0.60f, isDragging = true) > pulled,
        )
    }

    @Test
    fun stepTowardHomeGlidesSmoothlyAndSnapsToExactZero() {
        var pose = OrbitFreePose(offsetX = 0.45f, offsetY = -0.30f, offsetZ = 0.50f, isDragging = true)
        val firstStep = OrbitFreeDragMath.stepTowardHome(pose, factor = 0.2f)
        assertFalse(firstStep.isDragging)
        assertEquals(0.36f, firstStep.offsetX, 0.0001f)
        assertEquals(-0.24f, firstStep.offsetY, 0.0001f)
        assertEquals(0.40f, firstStep.offsetZ, 0.0001f)

        pose = firstStep
        repeat(40) {
            pose = OrbitFreeDragMath.stepTowardHome(pose, factor = 0.2f)
        }
        assertFalse(pose.isDisplaced)
        assertEquals(0f, pose.offsetX, 0f)
        assertEquals(0f, pose.offsetY, 0f)
        assertEquals(0f, pose.offsetZ, 0f)
    }
}
