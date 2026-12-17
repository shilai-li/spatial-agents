package com.spatialagents.app.backend

import com.spatialagents.app.spatial.PodInspectorGazeState
import com.spatialagents.app.spatial.SwarmOrbitStateController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidedDemoDirectorTest {

    @Test
    fun guidedDemoScriptCoversAllSevenOrderedPhasesWithValidDurationsAndCaptions() {
        val steps = GuidedDemoScript.steps
        assertEquals(7, steps.size)
        assertEquals(
            listOf(
                DemoTourPhase.LAUNCH_AND_DELEGATE,
                DemoTourPhase.TRIGGER_APPROVAL,
                DemoTourPhase.OPEN_QUOTA_LOW,
                DemoTourPhase.OPEN_TERMINAL,
                DemoTourPhase.APPROVE_CELEBRATE,
                DemoTourPhase.OPEN_DESK_ORBIT,
                DemoTourPhase.COMPLETE,
            ),
            steps.map { it.phase },
        )
        steps.forEachIndexed { idx, step ->
            assertEquals(idx + 1, step.index)
            assertEquals(6, step.total)
            assertTrue("Caption must be non-blank for ${step.phase}", step.caption.isNotBlank())
            assertTrue("holdMs must be positive for ${step.phase}", step.holdMs > 0L)
        }
    }

    @Test
    fun demoBackendTriggerDemoApprovalTransitionsTargetWithoutDuplicatingAgents() {
        val demo = DemoAgentBackend(autoTick = false)
        try {
            val beforeCount = demo.agents.value.size
            val triggeredId = demo.triggerDemoApproval("agent-refactor")
            assertEquals("agent-refactor", triggeredId)
            assertEquals(beforeCount, demo.agents.value.size)

            val updated = demo.agents.value.firstOrNull { it.id == "agent-refactor" }
            assertNotNull(updated)
            assertEquals(AgentStatus.NEEDS_APPROVAL, updated?.status)
            assertNotNull(updated?.pendingApproval)
        } finally {
            demo.close()
        }
    }

    @Test
    fun podInspectorAutoHideRemainingFractionShrinksLinearlyToZero() {
        var state = PodInspectorGazeState(
            isOpen = true,
            autoHideTimeoutMs = 4_000L,
        )
        assertEquals(1.0f, state.autoHideRemainingFraction, 0.0001f)

        state = state.tick(1_000L)
        assertEquals(0.75f, state.autoHideRemainingFraction, 0.0001f)

        state = state.tick(2_000L)
        assertEquals(0.25f, state.autoHideRemainingFraction, 0.0001f)

        state = state.tick(1_000L)
        assertEquals(false, state.isOpen)
    }

    @Test
    fun runtimeMigrationMigratesAllMatchingSlotsAtomically() {
        val slots = listOf(
            OrbitSlotAssignment(0, AgentRolePreset.ARCHITECT, AgentRuntimeOption.CODEX, "a0"),
            OrbitSlotAssignment(1, AgentRolePreset.BUILDER, AgentRuntimeOption.CLAUDE, "a1"),
            OrbitSlotAssignment(2, AgentRolePreset.QA, AgentRuntimeOption.CLAUDE, "a2"),
            null,
        )
        SwarmOrbitStateController.publish(
            workspacePath = "~/Projects/test-ws",
            workspaceName = "test-ws",
            slots = slots,
            focusedSlotIndex = 1,
            isTeamRunning = true,
        )
        val count = SwarmOrbitStateController.requestRuntimeMigration(
            fromRuntime = AgentRuntimeOption.CLAUDE,
            toRuntime = AgentRuntimeOption.CODEX,
        )
        assertEquals(2, count)
        val after = SwarmOrbitStateController.snapshot.value.slots
        assertEquals(AgentRuntimeOption.CODEX, after[1]?.runtime)
        assertEquals(AgentRuntimeOption.CODEX, after[2]?.runtime)
        assertEquals(AgentRuntimeOption.CLAUDE, SwarmOrbitStateController.runtimeSwitchRequest.value?.fromRuntime)
        assertEquals(AgentRuntimeOption.CODEX, SwarmOrbitStateController.runtimeSwitchRequest.value?.newRuntime)
    }
}
