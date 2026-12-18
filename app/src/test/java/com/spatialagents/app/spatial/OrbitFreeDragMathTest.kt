package com.spatialagents.app.spatial

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbitFreeDragMathTest {

    @Test
    fun spatialDeltaAccumulatesAndClampsToSafeZeroClippingHubBounds() {
        assertEquals(-0.19f, OrbitFreeDragMath.MIN_X, 0.0001f)
        assertEquals(0.19f, OrbitFreeDragMath.MAX_X, 0.0001f)
        assertEquals(-0.11f, OrbitFreeDragMath.MIN_Y, 0.0001f)
        assertEquals(0.11f, OrbitFreeDragMath.MAX_Y, 0.0001f)
        assertEquals(-0.01f, OrbitFreeDragMath.MIN_Z, 0.0001f)
        assertEquals(0.19f, OrbitFreeDragMath.MAX_Z, 0.0001f)

        val start = OrbitFreePose(isDragging = true)
        val moved = OrbitFreeDragMath.applySpatialDeltaMeters(start, 0.12f, -0.06f, 0.10f)
        assertEquals(0.12f, moved.offsetX, 0.0001f)
        assertEquals(-0.06f, moved.offsetY, 0.0001f)
        assertEquals(0.10f, moved.offsetZ, 0.0001f)
        assertEquals(0f, moved.pullBeyondMeters, 0.0001f)
        assertFalse(moved.wantsDetach)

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
    fun pullPastEdgeTriggersDetachAndCancelsImmediatelyWhenPulledBackInside() {
        var pose = OrbitFreePose(isDragging = true)
        // Reach right edge without exceeding it
        pose = OrbitFreeDragMath.applySpatialDeltaMeters(pose, 0.19f, 0f, 0f)
        assertEquals(OrbitFreeDragMath.MAX_X, pose.offsetX, 0.0001f)
        assertEquals(0f, pose.pullBeyondMeters, 0.0001f)
        assertFalse(pose.wantsDetach)

        // Small overdrag (0.06 m < 0.12 m) stays strictly clamped without detach
        pose = OrbitFreeDragMath.applySpatialDeltaMeters(pose, 0.06f, 0f, 0f)
        assertEquals(OrbitFreeDragMath.MAX_X, pose.offsetX, 0.0001f)
        assertEquals(0.06f, pose.pullBeyondMeters, 0.0001f)
        assertFalse(pose.wantsDetach)

        // Additional overdrag (+0.08 m -> 0.14 m >= 0.12 m) triggers detach while staying clamped
        pose = OrbitFreeDragMath.applySpatialDeltaMeters(pose, 0.08f, 0f, 0f)
        assertEquals(OrbitFreeDragMath.MAX_X, pose.offsetX, 0.0001f)
        assertEquals(0.14f, pose.pullBeyondMeters, 0.0001f)
        assertTrue(pose.wantsDetach)

        // Pulling back by 0.06 m drops overdrag to 0.08 m -> immediately cancels detach
        pose = OrbitFreeDragMath.applySpatialDeltaMeters(pose, -0.06f, 0f, 0f)
        assertEquals(OrbitFreeDragMath.MAX_X, pose.offsetX, 0.0001f)
        assertEquals(0.08f, pose.pullBeyondMeters, 0.0001f)
        assertFalse(pose.wantsDetach)

        // Pulling further back returns smoothly inside bounds with zero overdrag
        pose = OrbitFreeDragMath.applySpatialDeltaMeters(pose, -0.12f, 0f, 0f)
        assertEquals(0.15f, pose.offsetX, 0.0001f)
        assertEquals(0f, pose.pullBeyondMeters, 0.0001f)
        assertFalse(pose.wantsDetach)
    }

    @Test
    fun displacementDetectsMovementBeyondTwoCentimeters() {
        assertFalse(OrbitFreePose(0f, 0f, 0f).isDisplaced)
        assertFalse(OrbitFreePose(0.01f, 0.01f, 0.01f).isDisplaced)
        assertTrue(OrbitFreePose(0.03f, 0f, 0f).isDisplaced)
        assertTrue(OrbitFreePose(0f, -0.08f, 0.12f).isDisplaced)
    }

    @Test
    fun adaptivePitchLevelsSmoothlyWithinSafeHubYBounds() {
        assertEquals(18f, OrbitFreeDragMath.computeAdaptivePitchDeg(0.10f), 0.0001f)
        assertEquals(18f, OrbitFreeDragMath.computeAdaptivePitchDeg(-0.02f), 0.0001f)
        val mid = OrbitFreeDragMath.computeAdaptivePitchDeg(-0.065f)
        assertEquals(11f, mid, 0.01f)
        assertEquals(4f, OrbitFreeDragMath.computeAdaptivePitchDeg(OrbitFreeDragMath.MIN_Y), 0.0001f)
        assertEquals(4f, OrbitFreeDragMath.computeAdaptivePitchDeg(-0.50f), 0.0001f)
    }

    @Test
    fun adaptiveScaleStaysCompactSoOrbitNeverExpandsIntoWindowWalls() {
        assertEquals(1.0f, OrbitFreeDragMath.computeAdaptiveScale(0f, isDragging = false), 0.0001f)
        assertEquals(1.03f, OrbitFreeDragMath.computeAdaptiveScale(0f, isDragging = true), 0.0001f)
        val pulled = OrbitFreeDragMath.computeAdaptiveScale(OrbitFreeDragMath.MAX_Z, isDragging = false)
        assertEquals(1.12f, pulled, 0.0001f)
        val pulledDragging = OrbitFreeDragMath.computeAdaptiveScale(OrbitFreeDragMath.MAX_Z, isDragging = true)
        assertTrue("Actively dragging should apply subtle lift", pulledDragging > pulled)
        assertTrue("Max adaptive scale must stay <= 1.16x to prevent edge clipping", pulledDragging <= 1.16f)
    }

    @Test
    fun stepTowardHomeGlidesSmoothlyClearsOverdragAndSnapsToExactZero() {
        var pose = OrbitFreePose(
            offsetX = 0.18f,
            offsetY = -0.10f,
            offsetZ = 0.16f,
            isDragging = true,
            overX = 0.15f,
            pullBeyondMeters = 0.15f,
        )
        val firstStep = OrbitFreeDragMath.stepTowardHome(pose, factor = 0.2f)
        assertFalse(firstStep.isDragging)
        assertFalse(firstStep.wantsDetach)
        assertEquals(0f, firstStep.pullBeyondMeters, 0f)
        assertEquals(0.144f, firstStep.offsetX, 0.0001f)
        assertEquals(-0.08f, firstStep.offsetY, 0.0001f)
        assertEquals(0.128f, firstStep.offsetZ, 0.0001f)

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
