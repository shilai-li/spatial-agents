package com.spatialagents.app.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VibeKanbanEngineTest {

    private fun sampleSlots(): List<OrbitSlotAssignment?> = listOf(
        OrbitSlotAssignment(0, AgentRolePreset.ARCHITECT, AgentRuntimeOption.CLAUDE, boundAgentId = "a-arch"),
        OrbitSlotAssignment(1, AgentRolePreset.BUILDER, AgentRuntimeOption.CLAUDE, boundAgentId = "a-build"),
        OrbitSlotAssignment(2, AgentRolePreset.QA, AgentRuntimeOption.CODEX, boundAgentId = "a-qa"),
        OrbitSlotAssignment(3, AgentRolePreset.REVIEWER, AgentRuntimeOption.AGY, boundAgentId = null),
    )

    private fun sampleAgents(): List<AgentSession> = listOf(
        AgentSession(
            id = "a-arch",
            name = "architect",
            role = "Architect",
            workspace = "~/Projects/spatial-agents",
            branch = "wt/arch-plan",
            model = "claude",
            status = AgentStatus.IDLE,
            currentTask = "Standing by on bench",
        ),
        AgentSession(
            id = "a-build",
            name = "builder",
            role = "Builder",
            workspace = "~/Projects/spatial-agents",
            branch = "wt/tactile-3d",
            model = "claude",
            status = AgentStatus.NEEDS_APPROVAL,
            currentTask = "Per-bot 3D HoverEffect & Spatial Audio",
            pendingApproval = PendingApproval("apr-1", "Merge patch", "git merge wt/tactile-3d"),
        ),
        AgentSession(
            id = "a-qa",
            name = "qa",
            role = "QA Tester",
            workspace = "~/Projects/spatial-agents",
            branch = "wt/ssh-keepalive",
            model = "codex",
            status = AgentStatus.RUNNING,
            currentTask = "Verify SSH reconnect & 130 unit tests",
        ),
    )

    @Test
    fun columnElevationMatchesSpatialDepthHierarchy() {
        assertEquals(0, KanbanColumn.PLAN.zElevationDp)
        assertEquals(12, KanbanColumn.CODING.zElevationDp)
        assertEquals(28, KanbanColumn.REVIEW.zElevationDp)
        assertEquals(0, KanbanColumn.SHIPPED.zElevationDp)
    }

    @Test
    fun seedInitialWorkspaceTicketsPopulatesAllFourLanesInDemoMode() {
        val slots = sampleSlots()
        val tickets = VibeKanbanEngine.seedInitialWorkspaceTickets(
            workspacePath = "~/Projects/spatial-agents",
            slots = slots,
            workspaceAgents = sampleAgents(),
            isDemoMode = true,
            nowMs = 1_000L,
        )
        val counts = VibeKanbanEngine.countStages(tickets)
        assertEquals(1, counts.planCount)
        assertEquals(1, counts.codingCount)
        assertEquals(1, counts.reviewCount)
        assertEquals(1, counts.shippedCount)

        // Architect (IDLE) and Reviewer (unbound) rest on the Top 3D Agent Bench
        val standby = VibeKanbanEngine.standbySlotIndices(slots, tickets)
        assertEquals(listOf(0, 3), standby)
        assertEquals(setOf(1, 2), VibeKanbanEngine.deployedSlotIndices(tickets))
    }

    @Test
    fun assignPromoteApproveLifecycleReturnsBotToBench() {
        val slots = sampleSlots()
        val backlog = VibeKanbanEngine.createBacklogTicket(
            workspacePath = "~/Projects/spatial-agents",
            title = "Add spatial diff hunk navigation",
            existingTickets = emptyList(),
            nowMs = 2_000L,
        )
        assertEquals(KanbanColumn.PLAN, backlog.column)
        assertEquals("wt/add-spatial-diff-hun", backlog.worktreeLabel)
        assertNull(backlog.assignedSlotIndex)

        // 1. Assign standby slot 0 -> moves into In Progress with perched 3D bot
        val codingList = VibeKanbanEngine.assignBotToTicket(
            tickets = listOf(backlog),
            slots = slots,
            slotIndex = 0,
            ticketId = backlog.id,
            nowMs = 3_000L,
        )
        val codingCard = codingList.single()
        assertEquals(KanbanColumn.CODING, codingCard.column)
        assertEquals(0, codingCard.assignedSlotIndex)
        assertEquals(AgentRolePreset.ARCHITECT, codingCard.assignedRole)
        assertTrue(0 in VibeKanbanEngine.deployedSlotIndices(codingList))

        // 2. Promote to Needs Review -> elevates to +28dp with pending command
        val reviewList = VibeKanbanEngine.promoteToReview(codingList, backlog.id, nowMs = 4_000L)
        val reviewCard = reviewList.single()
        assertEquals(KanbanColumn.REVIEW, reviewCard.column)
        assertNotNull(reviewCard.pendingCommand)
        assertEquals(0, reviewCard.assignedSlotIndex)

        // 3. Approve & Ship -> moves to Shipped, frees bot back onto Top 3D Agent Bench
        val (shippedList, releasedSlot) = VibeKanbanEngine.approveAndShip(reviewList, backlog.id, nowMs = 5_000L)
        val shippedCard = shippedList.single()
        assertEquals(0, releasedSlot)
        assertEquals(KanbanColumn.SHIPPED, shippedCard.column)
        assertNull(shippedCard.assignedSlotIndex)
        assertEquals("Merged ✓", shippedCard.diffStatLabel)
        assertFalse(0 in VibeKanbanEngine.deployedSlotIndices(shippedList))
    }

    @Test
    fun syncWithLiveAgentsLiftsNewlyBlockedAgentIntoReview() {
        val slots = sampleSlots()
        val agents = sampleAgents()
        val initial = VibeKanbanEngine.seedInitialWorkspaceTickets(
            workspacePath = "~/Projects/spatial-agents",
            slots = slots,
            workspaceAgents = agents,
            isDemoMode = true,
            nowMs = 1_000L,
        )
        // QA agent hits an ERROR on the next live poll
        val erroredAgents = agents.map {
            if (it.id == "a-qa") it.copy(status = AgentStatus.ERROR, lastError = "SSH timeout") else it
        }
        val synced = VibeKanbanEngine.syncWithLiveAgents(
            currentTickets = initial,
            workspacePath = "~/Projects/spatial-agents",
            slots = slots,
            workspaceAgents = erroredAgents,
            nowMs = 2_000L,
        )
        val qaCard = synced.first { it.boundAgentId == "a-qa" }
        assertEquals(KanbanColumn.REVIEW, qaCard.column)
        assertTrue(qaCard.isError)
        assertEquals("SSH timeout", qaCard.pendingCommand)
    }
}
