package com.spatialagents.app.spatial

import com.spatialagents.app.backend.AgentStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialAlertTrackerTest {

    @Test
    fun firesOnlyOnTransitionsIntoApprovalOrError() {
        var now = 10_000L
        val tracker = SpatialAlertTracker(
            minCooldownMs = 3_000L,
            alertOnInitialState = false,
            clock = { now },
        )

        // Initial seed does not fire when alertOnInitialState = false
        assertNull(tracker.onAgentStatus("a1", AgentStatus.NEEDS_APPROVAL))
        // Repeated same state does not fire
        assertNull(tracker.onAgentStatus("a1", AgentStatus.NEEDS_APPROVAL))

        // Transition RUNNING -> NEEDS_APPROVAL fires APPROVAL_REQUIRED
        assertNull(tracker.onAgentStatus("a1", AgentStatus.RUNNING))
        assertEquals(
            AlertCue.APPROVAL_REQUIRED,
            tracker.onAgentStatus("a1", AgentStatus.NEEDS_APPROVAL),
        )

        // Transition NEEDS_APPROVAL -> ERROR within cooldown is suppressed
        now += 1_000L
        assertNull(tracker.onAgentStatus("a1", AgentStatus.ERROR))

        // After cooldown expires, transition IDLE -> ERROR fires ERROR_DETECTED
        now += 3_500L
        assertNull(tracker.onAgentStatus("a1", AgentStatus.IDLE))
        assertEquals(
            AlertCue.ERROR_DETECTED,
            tracker.onAgentStatus("a1", AgentStatus.ERROR),
        )
    }

    @Test
    fun alertsOnInitialStateWhenConfiguredAndRespectsMute() {
        var now = 20_000L
        val tracker = SpatialAlertTracker(
            minCooldownMs = 2_000L,
            alertOnInitialState = true,
            clock = { now },
        )

        assertEquals(
            AlertCue.APPROVAL_REQUIRED,
            tracker.onAgentStatus("pod-1", AgentStatus.NEEDS_APPROVAL),
        )

        tracker.muted = true
        now += 5_000L
        assertNull(tracker.onAgentStatus("pod-2", AgentStatus.ERROR))

        tracker.muted = false
        now += 5_000L
        assertEquals(
            AlertCue.ERROR_DETECTED,
            tracker.onAgentStatus("pod-3", AgentStatus.ERROR),
        )
    }

    @Test
    fun evaluateAllAndForgetWorkAcrossMultipleAgents() {
        var now = 30_000L
        val tracker = SpatialAlertTracker(
            minCooldownMs = 1_000L,
            alertOnInitialState = true,
            clock = { now },
        )

        val fired = tracker.evaluateAll(
            mapOf(
                "a1" to AgentStatus.RUNNING,
                "a2" to AgentStatus.NEEDS_APPROVAL,
                "a3" to AgentStatus.ERROR,
                "a4" to AgentStatus.IDLE,
            )
        )
        assertEquals(2, fired.size)
        assertTrue(fired.contains("a2" to AlertCue.APPROVAL_REQUIRED))
        assertTrue(fired.contains("a3" to AlertCue.ERROR_DETECTED))

        // After forget, re-observing triggers again
        tracker.forget("a2")
        now += 2_000L
        assertEquals(
            AlertCue.APPROVAL_REQUIRED,
            tracker.onAgentStatus("a2", AgentStatus.NEEDS_APPROVAL),
        )
    }

    @Test
    fun glbRendererDefinesExpectedBlenderNodeNames() {
        assertEquals("models/agent_pod.glb", AgentPod3D.DEFAULT_GLB_ASSET_PATH)
        assertTrue(GlbAgentPod3DRenderer.STATUS_RING_NODE_NAMES.contains("pod_status_ring"))
        assertTrue(GlbAgentPod3DRenderer.STATUS_RING_NODE_NAMES.contains("pod_eye_left"))
        assertTrue(GlbAgentPod3DRenderer.STATUS_RING_NODE_NAMES.contains("pod_eye_right"))
        assertTrue(GlbAgentPod3DRenderer.STATUS_RING_NODE_NAMES.contains("pod_beacon"))
        assertEquals("pod_core_orb", GlbAgentPod3DRenderer.CORE_ORB_NODE_NAME)
    }
}
