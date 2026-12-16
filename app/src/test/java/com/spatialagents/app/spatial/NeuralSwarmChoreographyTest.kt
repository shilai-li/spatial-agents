package com.spatialagents.app.spatial

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class NeuralSwarmChoreographyTest {

    @Test
    fun quadraticBezierMatchesEndpointsAndArchesAboveMidpoint() {
        val p0 = WirePoint3f(0f, 0.04f, 0f)
        val p1 = WirePoint3f(0.13f, 0.02f, 0.06f)
        val ctrl = NeuralSwarmMath.wireControlPoint(p0, p1, archHeight = 0.03f)

        val start = NeuralSwarmMath.evalQuadraticBezier(p0, ctrl, p1, 0f)
        val mid = NeuralSwarmMath.evalQuadraticBezier(p0, ctrl, p1, 0.5f)
        val end = NeuralSwarmMath.evalQuadraticBezier(p0, ctrl, p1, 1f)

        assertEquals(p0.x, start.x, 1e-5f)
        assertEquals(p0.y, start.y, 1e-5f)
        assertEquals(p1.x, end.x, 1e-5f)
        assertEquals(p1.z, end.z, 1e-5f)
        assertTrue("Midpoint should arch above both endpoints", mid.y > p0.y && mid.y > p1.y)
    }

    @Test
    fun segmentTransformHandlesHorizontalVerticalAndAntiparallelVectors() {
        // Horizontal along +X: +Y rotated +90 deg around -Z (axis 0,0,-1)
        val horiz = NeuralSwarmMath.computeSegmentTransform(
            WirePoint3f(0f, 0f, 0f),
            WirePoint3f(0.2f, 0f, 0f),
        )
        assertEquals(0.1f, horiz.midX, 1e-5f)
        assertEquals(0.2f, horiz.length, 1e-5f)
        assertEquals((PI / 2.0).toFloat(), horiz.angleRad, 1e-4f)
        assertEquals(-1f, horiz.axisZ, 1e-4f)

        // Straight +Y: zero angle
        val up = NeuralSwarmMath.computeSegmentTransform(
            WirePoint3f(0f, 0f, 0f),
            WirePoint3f(0f, 0.1f, 0f),
        )
        assertEquals(0f, up.angleRad, 1e-5f)

        // Straight -Y (antiparallel): 180 deg around +X
        val down = NeuralSwarmMath.computeSegmentTransform(
            WirePoint3f(0f, 0.1f, 0f),
            WirePoint3f(0f, 0f, 0f),
        )
        assertEquals(PI.toFloat(), down.angleRad, 1e-4f)
        assertEquals(1f, abs(down.axisX), 1e-4f)
    }

    @Test
    fun yawFacingComputesExpectedDirectionDegrees() {
        val origin = WirePoint3f(0f, 0f, 0f)
        assertEquals(0f, NeuralSwarmMath.yawDegreesFacing(origin, WirePoint3f(0f, 0f, 1f)), 1e-3f)
        assertEquals(90f, NeuralSwarmMath.yawDegreesFacing(origin, WirePoint3f(1f, 0f, 0f)), 1e-3f)
        assertEquals(-90f, NeuralSwarmMath.yawDegreesFacing(origin, WirePoint3f(-1f, 0f, 0f)), 1e-3f)
    }

    @Test
    fun choreographyControllerPublishesPulsesAndIncrementsCelebration() {
        val before = NeuralChoreographyController.celebrationSeq.value
        NeuralChoreographyController.firePulse(
            fromSlot = -1,
            toSlot = 0,
            routeLabel = "Orchestrator ──⚡──▶ Builder",
            message = "implement neural wire",
            accentRgb = RgbColor(0.2f, 0.6f, 1f),
            accentHex = 0xFF2563EBL,
        )
        assertEquals("Orchestrator ──⚡──▶ Builder", NeuralChoreographyController.liveMessage.value?.routeLabel)
        assertEquals(0, NeuralChoreographyController.pulseEvent.value?.toSlot)

        NeuralChoreographyController.triggerCelebration("Approved!")
        assertEquals(before + 1L, NeuralChoreographyController.celebrationSeq.value)
    }
}
