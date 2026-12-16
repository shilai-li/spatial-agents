package com.spatialagents.app.spatial

import com.spatialagents.app.backend.AgentStatus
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

    @Test
    fun stuckApproachPoseBringsBotCloserWhileStayingInside640dpPlanarClipPlane() {
        val hubSub = NeuralSwarmMath.computeStuckApproachPose(tabletopMode = false, isOrchestrator = false)
        assertTrue("Hub approach Z should be in safe 0.20..0.24m headroom (was ${hubSub.targetZ})", hubSub.targetZ in 0.20f..0.24f)
        assertEquals(NeuralSwarmMath.HUB_APPROACH_Z, hubSub.targetZ, 1e-4f)
        assertTrue("Hub liftY must be positive", hubSub.liftY > 0f)
        assertTrue("Hub scaleBonus must be positive", hubSub.scaleBonus > 0.15f)
        assertEquals(-3f, hubSub.lookPitchDeg, 1e-4f)

        val hubOrch = NeuralSwarmMath.computeStuckApproachPose(tabletopMode = false, isOrchestrator = true)
        assertEquals(0.20f, hubOrch.scaleBonus, 1e-4f)

        val deskSub = NeuralSwarmMath.computeStuckApproachPose(tabletopMode = true, isOrchestrator = false)
        assertTrue("Tabletop approach Z should be in safe 0.14..0.18m headroom (was ${deskSub.targetZ})", deskSub.targetZ in 0.14f..0.18f)
        assertEquals(NeuralSwarmMath.TABLETOP_APPROACH_Z, deskSub.targetZ, 1e-4f)
        assertTrue("Tabletop liftY must be positive", deskSub.liftY > 0f)
        assertTrue("Tabletop scaleBonus must be positive", deskSub.scaleBonus > 0.15f)
        assertEquals(-2f, deskSub.lookPitchDeg, 1e-4f)

        // Clamping when the user has dragged the 3D Orbit forward in +Z keeps total Z safely inside 640dp
        assertEquals(0.22f, NeuralSwarmMath.clampHubApproachZ(0.22f, orbitOffsetZ = 0f), 1e-4f)
        assertEquals(0.22f, NeuralSwarmMath.clampHubApproachZ(0.22f, orbitOffsetZ = -0.10f), 1e-4f)
        assertEquals(0.12f, NeuralSwarmMath.clampHubApproachZ(0.22f, orbitOffsetZ = 0.10f), 1e-4f)
        assertEquals(0.04f, NeuralSwarmMath.clampHubApproachZ(0.22f, orbitOffsetZ = 0.30f), 1e-4f)
    }

    @Test
    fun selectAttentionSlotFollowsStrictPriorityOrder() {
        // 1. Focused stuck slot (ERROR) beats earlier NEEDS_APPROVAL slot
        val statuses1 = listOf(AgentStatus.NEEDS_APPROVAL, AgentStatus.RUNNING, AgentStatus.ERROR, AgentStatus.IDLE)
        assertEquals(
            2,
            NeuralSwarmMath.selectAttentionSlot(
                slotStatuses = statuses1,
                focusedSlotIndex = 2,
                hasWorkers = true,
                anyApproval = true,
                anyError = true,
                lowQuotaSlotIndex = 1,
            ),
        )

        // 2. When focused slot is healthy, NEEDS_APPROVAL beats ERROR
        assertEquals(
            0,
            NeuralSwarmMath.selectAttentionSlot(
                slotStatuses = statuses1,
                focusedSlotIndex = 1,
                hasWorkers = true,
                anyApproval = true,
                anyError = true,
                lowQuotaSlotIndex = 1,
            ),
        )

        // 3. When no approval, ERROR beats lowQuota
        val statusesErrorOnly = listOf(AgentStatus.RUNNING, AgentStatus.IDLE, AgentStatus.ERROR, null)
        assertEquals(
            2,
            NeuralSwarmMath.selectAttentionSlot(
                slotStatuses = statusesErrorOnly,
                focusedSlotIndex = 0,
                hasWorkers = true,
                anyApproval = false,
                anyError = true,
                lowQuotaSlotIndex = 0,
            ),
        )

        // 4. Solo orchestrator (-1) approaches when no workers exist and an agent needs approval or errored
        assertEquals(
            -1,
            NeuralSwarmMath.selectAttentionSlot(
                slotStatuses = listOf(null, null, null, null),
                focusedSlotIndex = null,
                hasWorkers = false,
                anyApproval = false,
                anyError = true,
                lowQuotaSlotIndex = -2,
            ),
        )

        // 5. Low-quota slot approaches when all slots are otherwise healthy
        val statusesHealthy = listOf(AgentStatus.RUNNING, AgentStatus.IDLE, null, null)
        assertEquals(
            1,
            NeuralSwarmMath.selectAttentionSlot(
                slotStatuses = statusesHealthy,
                focusedSlotIndex = 0,
                hasWorkers = true,
                anyApproval = false,
                anyError = false,
                lowQuotaSlotIndex = 1,
            ),
        )

        // 6. None (-2) when everything is healthy and no low-quota slot
        assertEquals(
            -2,
            NeuralSwarmMath.selectAttentionSlot(
                slotStatuses = statusesHealthy,
                focusedSlotIndex = 0,
                hasWorkers = true,
                anyApproval = false,
                anyError = false,
                lowQuotaSlotIndex = -2,
            ),
        )
    }
}
