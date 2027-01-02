package com.spatialagents.app.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorAutoLinkerTest {

    private fun slot(idx: Int, role: AgentRolePreset, runtime: AgentRuntimeOption = AgentRuntimeOption.CLAUDE) =
        OrbitSlotAssignment(
            slotIndex = idx,
            role = role,
            runtime = runtime,
            botName = role.displayName,
        )

    @Test
    fun `detectIntent classifies English and Chinese goals accurately`() {
        assertEquals(GraphMissionIntent.DEBUG, OrchestratorAutoLinker.detectIntent("Fix SSH keepalive timeout crash"))
        assertEquals(GraphMissionIntent.DEBUG, OrchestratorAutoLinker.detectIntent("排查并修复网络崩溃"))
        assertEquals(GraphMissionIntent.RESEARCH, OrchestratorAutoLinker.detectIntent("Research spatial UI & write RFC"))
        assertEquals(GraphMissionIntent.RESEARCH, OrchestratorAutoLinker.detectIntent("调研 2026 交互方案"))
        assertEquals(GraphMissionIntent.AUDIT, OrchestratorAutoLinker.detectIntent("Parallel PR security audit"))
        assertEquals(GraphMissionIntent.AUDIT, OrchestratorAutoLinker.detectIntent("安全审计与代码审查"))
        assertEquals(GraphMissionIntent.FEATURE, OrchestratorAutoLinker.detectIntent("Build OAuth2 login & unit tests"))
    }

    @Test
    fun `buildCanvasNodes always includes Root Orchestrator and unlinked STANDBY chosen specialists`() {
        val slots = listOf(
            slot(0, AgentRolePreset.RESEARCHER, AgentRuntimeOption.HERMES),
            slot(1, AgentRolePreset.BUILDER, AgentRuntimeOption.CLAUDE),
            null,
            null,
        )
        val nodes = OrchestratorAutoLinker.buildCanvasNodes(
            existingNodes = emptyList(),
            slots = slots,
            agentsById = emptyMap(),
            orchestratorRuntime = AgentRuntimeOption.AGY,
            isChinese = false,
        )
        assertEquals(3, nodes.size)
        assertTrue(nodes.first().isOrchestrator)
        assertEquals(OrchestratorAutoLinker.ORCHESTRATOR_NODE_ID, nodes.first().id)

        val specs = nodes.filterNot { it.isOrchestrator }
        assertEquals(2, specs.size)
        assertTrue(specs.all { it.state == GraphNodeState.STANDBY })
        assertEquals(AgentCapability.EXPLORE, specs[0].capability)
        assertEquals(AgentCapability.BUILD, specs[1].capability)
    }

    @Test
    fun `autoLinkChosenAgents guards empty team gracefully`() {
        val nodes = OrchestratorAutoLinker.buildCanvasNodes(
            existingNodes = emptyList(),
            slots = listOf(null, null, null, null),
            agentsById = emptyMap(),
            orchestratorRuntime = AgentRuntimeOption.AGY,
        )
        val plan = OrchestratorAutoLinker.autoLinkChosenAgents(nodes, "Build OAuth2")
        assertEquals(1, plan.nodes.size)
        assertTrue(plan.edges.isEmpty())
    }

    @Test
    fun `autoLinkChosenAgents wires single chosen specialist directly from Orchestrator to Review Gate`() {
        val nodes = OrchestratorAutoLinker.buildCanvasNodes(
            existingNodes = emptyList(),
            slots = listOf(slot(0, AgentRolePreset.BUILDER), null, null, null),
            agentsById = emptyMap(),
            orchestratorRuntime = AgentRuntimeOption.AGY,
        )
        val plan = OrchestratorAutoLinker.autoLinkChosenAgents(nodes, "Build settings screen")
        assertEquals(GraphMissionIntent.FEATURE, plan.intent)
        assertEquals(2, plan.nodes.size)
        assertEquals(1, plan.edges.size)
        assertEquals(OrchestratorAutoLinker.ORCHESTRATOR_NODE_ID, plan.edges.single().fromNodeId)
        assertEquals("n_slot_0", plan.edges.single().toNodeId)
        assertEquals(GraphEdgeKind.ORCHESTRATOR, plan.edges.single().kind)
        assertEquals(GraphNodeState.REVIEW, plan.nodes.last().state)
    }

    @Test
    fun `autoLinkChosenAgents wires 3-agent feature pipeline with automatic self-heal feedback loop`() {
        val nodes = OrchestratorAutoLinker.buildCanvasNodes(
            existingNodes = emptyList(),
            slots = listOf(
                slot(0, AgentRolePreset.RESEARCHER),
                slot(1, AgentRolePreset.BUILDER),
                slot(2, AgentRolePreset.QA),
                null,
            ),
            agentsById = emptyMap(),
            orchestratorRuntime = AgentRuntimeOption.AGY,
        )
        val plan = OrchestratorAutoLinker.autoLinkChosenAgents(nodes, "Build OAuth2 login & pass unit tests")
        assertEquals(GraphMissionIntent.FEATURE, plan.intent)
        assertEquals(4, plan.nodes.size)
        // Orch -> Researcher -> Builder -> QA + Feedback Loop (QA -> Builder)
        assertEquals(4, plan.edges.size)
        val loop = plan.edges.firstOrNull { it.kind == GraphEdgeKind.FEEDBACK_LOOP }
        assertTrue("Expected automatic QA -> Builder feedback loop", loop != null)
        assertEquals("n_slot_2", loop!!.fromNodeId)
        assertEquals("n_slot_1", loop.toNodeId)
        assertEquals(GraphNodeState.REVIEW, plan.nodes.first { it.id == "n_slot_2" }.state)
    }

    @Test
    fun `autoLinkChosenAgents wires 4-agent full pipeline cleanly without overlapping X columns`() {
        val nodes = OrchestratorAutoLinker.buildCanvasNodes(
            existingNodes = emptyList(),
            slots = listOf(
                slot(0, AgentRolePreset.RESEARCHER),
                slot(1, AgentRolePreset.BUILDER),
                slot(2, AgentRolePreset.QA),
                slot(3, AgentRolePreset.REVIEWER),
            ),
            agentsById = emptyMap(),
            orchestratorRuntime = AgentRuntimeOption.AGY,
        )
        val plan = OrchestratorAutoLinker.autoLinkChosenAgents(nodes, "Implement spatial graph & verify")
        assertEquals(5, plan.nodes.size)
        val xs = plan.nodes.map { it.normX }
        for (i in 0 until xs.lastIndex) {
            assertTrue("Expected strictly increasing X column spacing: $xs", xs[i + 1] - xs[i] >= 0.18f)
        }
        assertTrue(plan.edges.any { it.kind == GraphEdgeKind.FEEDBACK_LOOP })
        assertTrue(plan.edges.any { it.kind == GraphEdgeKind.REVIEW_GATE && it.toNodeId == "n_slot_3" })
        assertEquals(GraphNodeState.REVIEW, plan.nodes.first { it.id == "n_slot_3" }.state)
    }

    @Test
    fun `autoLinkChosenAgents creates parallel fan-out for AUDIT and RESEARCH intents`() {
        val nodes = OrchestratorAutoLinker.buildCanvasNodes(
            existingNodes = emptyList(),
            slots = listOf(
                slot(0, AgentRolePreset.RESEARCHER),
                slot(1, AgentRolePreset.BUILDER),
                slot(2, AgentRolePreset.REVIEWER),
                null,
            ),
            agentsById = emptyMap(),
            orchestratorRuntime = AgentRuntimeOption.AGY,
        )
        val auditPlan = OrchestratorAutoLinker.autoLinkChosenAgents(nodes, "Parallel PR security audit")
        assertEquals(GraphMissionIntent.AUDIT, auditPlan.intent)
        // Orch fans out to Researcher + Builder, both converge into Reviewer gate
        val orchOutgoing = auditPlan.edges.filter { it.fromNodeId == OrchestratorAutoLinker.ORCHESTRATOR_NODE_ID }
        val gateIncoming = auditPlan.edges.filter { it.toNodeId == "n_slot_2" }
        assertEquals(2, orchOutgoing.size)
        assertEquals(2, gateIncoming.size)
        assertTrue(gateIncoming.all { it.kind == GraphEdgeKind.REVIEW_GATE })
        assertEquals(GraphNodeState.REVIEW, auditPlan.nodes.first { it.id == "n_slot_2" }.state)

        val researchPlan = OrchestratorAutoLinker.autoLinkChosenAgents(nodes, "Research 2026 spatial UX RFC")
        assertEquals(GraphMissionIntent.RESEARCH, researchPlan.intent)
        assertEquals(2, researchPlan.edges.count { it.fromNodeId == OrchestratorAutoLinker.ORCHESTRATOR_NODE_ID })
    }

    @Test
    fun `approveNode marks target DONE and unlinkToStandby resets all specialists`() {
        val nodes = OrchestratorAutoLinker.buildCanvasNodes(
            existingNodes = emptyList(),
            slots = listOf(slot(0, AgentRolePreset.BUILDER), slot(1, AgentRolePreset.QA), null, null),
            agentsById = emptyMap(),
            orchestratorRuntime = AgentRuntimeOption.AGY,
        )
        val linked = OrchestratorAutoLinker.autoLinkChosenAgents(nodes, "Fix timeout bug")
        val gate = linked.nodes.first { it.state == GraphNodeState.REVIEW }
        val approved = OrchestratorAutoLinker.approveNode(linked.nodes, gate.id)
        val approvedGate = approved.first { it.id == gate.id }
        assertEquals(GraphNodeState.DONE, approvedGate.state)
        assertEquals(100, approvedGate.progressPercent)
        assertFalse(approvedGate.isError)

        val unlinked = OrchestratorAutoLinker.unlinkToStandby(approved)
        assertTrue(unlinked.filterNot { it.isOrchestrator }.all { it.state == GraphNodeState.STANDBY && it.progressPercent == 0 })
    }

    @Test
    fun `cockpitYawDegrees angles left cards positively inward and right cards negatively inward`() {
        val leftYaw = OrchestratorAutoLinker.cockpitYawDegrees(0.10f)
        val centerYaw = OrchestratorAutoLinker.cockpitYawDegrees(0.50f)
        val rightYaw = OrchestratorAutoLinker.cockpitYawDegrees(0.90f)
        assertTrue("Expected positive inward yaw on left: $leftYaw", leftYaw in 4.0f..5.5f)
        assertEquals(0f, centerYaw, 0.001f)
        assertTrue("Expected negative inward yaw on right: $rightYaw", rightYaw in -5.5f..-4.0f)
    }

    @Test
    fun `parallel 3-branch audit staggers into diamond with zero bot-to-card overlap`() {
        val nodes = OrchestratorAutoLinker.buildCanvasNodes(
            existingNodes = emptyList(),
            slots = listOf(
                slot(0, AgentRolePreset.RESEARCHER, AgentRuntimeOption.HERMES),
                slot(1, AgentRolePreset.BUILDER, AgentRuntimeOption.CLAUDE),
                slot(2, AgentRolePreset.QA, AgentRuntimeOption.CODEX),
                slot(3, AgentRolePreset.REVIEWER, AgentRuntimeOption.AGY),
            ),
            agentsById = emptyMap(),
            orchestratorRuntime = AgentRuntimeOption.AGY,
        )
        val plan = OrchestratorAutoLinker.autoLinkChosenAgents(nodes, "Parallel PR security & 90 FPS audit")
        assertEquals(GraphMissionIntent.AUDIT, plan.intent)
        val specs = plan.nodes.filterNot { it.isOrchestrator }
        val fanNodes = specs.filter { it.state != GraphNodeState.REVIEW }
        assertEquals(3, fanNodes.size)

        // Every pair of nodes on a 1240x512dp canvas (186dp wide x 150dp tall incl. 42dp roof bot)
        // must remain completely disjoint without any horizontal+vertical bounding-box collision.
        val canvasW = 1240f
        val canvasH = 512f
        val minClearX = 204f
        val minClearY = 152f
        for (i in plan.nodes.indices) {
            for (j in i + 1 until plan.nodes.size) {
                val a = plan.nodes[i]
                val b = plan.nodes[j]
                val dx = kotlin.math.abs(a.normX - b.normX) * canvasW
                val dy = kotlin.math.abs(a.normY - b.normY) * canvasH
                assertTrue(
                    "Nodes ${a.id}(${a.normX},${a.normY}) and ${b.id}(${b.normX},${b.normY}) overlap: dx=$dx dy=$dy",
                    dx >= minClearX || dy >= minClearY,
                )
            }
        }
    }

    @Test
    fun `buildCanvasNodes preserves bilingual summaries across language toggles`() {
        val slots = listOf(
            slot(0, AgentRolePreset.RESEARCHER, AgentRuntimeOption.HERMES),
            slot(1, AgentRolePreset.BUILDER, AgentRuntimeOption.CLAUDE),
            null,
            null,
        )
        val zhNodes = OrchestratorAutoLinker.buildCanvasNodes(
            existingNodes = emptyList(),
            slots = slots,
            agentsById = emptyMap(),
            orchestratorRuntime = AgentRuntimeOption.AGY,
            isChinese = true,
        )
        assertTrue(zhNodes.first().taskSummary.contains("自动连线"))
        assertTrue(zhNodes[1].taskSummary.contains("等待"))

        // Switch immediately to English without re-linking
        val enNodes = OrchestratorAutoLinker.buildCanvasNodes(
            existingNodes = zhNodes,
            slots = slots,
            agentsById = emptyMap(),
            orchestratorRuntime = AgentRuntimeOption.AGY,
            isChinese = false,
        )
        assertFalse("Orchestrator summary stayed Chinese: ${enNodes.first().taskSummary}", enNodes.first().taskSummary.contains("自动连线"))
        assertFalse("Specialist summary stayed Chinese: ${enNodes[1].taskSummary}", enNodes[1].taskSummary.contains("等待"))
        assertTrue(enNodes.first().taskSummaryEn.contains("Watching"))
        assertTrue(enNodes[1].taskSummaryEn.contains("awaiting"))
    }

    @Test
    fun `buildCanvasNodes recovers cleanly when bound agent clears ERROR back to RUNNING`() {
        val slots = listOf(
            OrbitSlotAssignment(
                slotIndex = 0,
                role = AgentRolePreset.BUILDER,
                runtime = AgentRuntimeOption.CLAUDE,
                boundAgentId = "agent-tests",
                botName = "Mint Heart",
            ),
            null,
            null,
            null,
        )
        val erroredSession = AgentSession(
            id = "agent-tests",
            name = "Integration QA",
            role = "Builder",
            workspace = "~/Projects/spatial-agents",
            branch = "main",
            model = "claude",
            status = AgentStatus.ERROR,
            currentTask = "Failed",
            lastError = "TimeoutException: mock sshd did not respond within 5000ms",
            updatedAtMs = 1L,
        )
        val erroredNodes = OrchestratorAutoLinker.buildCanvasNodes(
            existingNodes = emptyList(),
            slots = slots,
            agentsById = mapOf("agent-tests" to erroredSession),
            orchestratorRuntime = AgentRuntimeOption.AGY,
            respectLiveAlertStates = true,
        )
        val errNode = erroredNodes.first { !it.isOrchestrator }
        assertEquals(GraphNodeState.REVIEW, errNode.state)
        assertTrue(errNode.isError)
        assertTrue(errNode.taskSummary.contains("TimeoutException"))

        // Bound agent recovers to RUNNING with cleared error -> card must NOT stay stuck in REVIEW/TimeoutException
        val recoveredSession = erroredSession.copy(status = AgentStatus.RUNNING, lastError = null)
        val recoveredNodes = OrchestratorAutoLinker.buildCanvasNodes(
            existingNodes = erroredNodes,
            slots = slots,
            agentsById = mapOf("agent-tests" to recoveredSession),
            orchestratorRuntime = AgentRuntimeOption.AGY,
            respectLiveAlertStates = true,
        )
        val okNode = recoveredNodes.first { !it.isOrchestrator }
        assertEquals(GraphNodeState.RUNNING, okNode.state)
        assertFalse(okNode.isError)
        assertFalse("Stale TimeoutException leaked after recovery: ${okNode.taskSummary}", okNode.taskSummary.contains("TimeoutException"))
    }
}
