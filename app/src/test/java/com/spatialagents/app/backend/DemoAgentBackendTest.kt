package com.spatialagents.app.backend

import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DemoAgentBackendTest {

    private lateinit var backend: DemoAgentBackend

    @Before
    fun setUp() {
        backend = DemoAgentBackend(autoTick = false, clock = { 1_700_000_000_000L })
    }

    @After
    fun tearDown() {
        backend.close()
    }

    @Test
    fun initialSwarmCoversAllFourStatesAndSeededLogs() {
        val agents = backend.agents.value
        assertEquals(4, agents.size)

        val statuses = agents.map { it.status }.toSet()
        assertEquals(
            setOf(
                AgentStatus.RUNNING,
                AgentStatus.NEEDS_APPROVAL,
                AgentStatus.ERROR,
                AgentStatus.IDLE,
            ),
            statuses,
        )

        for (agent in agents) {
            assertTrue(
                "Expected seeded logs for ${agent.id}",
                backend.observeLogs(agent.id).value.isNotEmpty(),
            )
        }
    }

    @Test
    fun approveTransitionsNeedsApprovalToRunning() = runTest {
        val targetId = "agent-deploy"
        val before = backend.agents.value.first { it.id == targetId }
        assertEquals(AgentStatus.NEEDS_APPROVAL, before.status)
        assertNotNull(before.pendingApproval)

        val result = backend.approve(targetId)
        assertTrue(result.isSuccess)

        val after = backend.agents.value.first { it.id == targetId }
        assertEquals(AgentStatus.RUNNING, after.status)
        assertNull(after.pendingApproval)

        val logs = backend.observeLogs(targetId).value
        assertTrue(logs.any { it.level == LogLevel.USER && it.message.contains("APPROVED") })
    }

    @Test
    fun rejectTransitionsNeedsApprovalToIdle() = runTest {
        val targetId = "agent-deploy"
        val result = backend.reject(targetId, "Wait for backup verification")
        assertTrue(result.isSuccess)

        val after = backend.agents.value.first { it.id == targetId }
        assertEquals(AgentStatus.IDLE, after.status)
        assertNull(after.pendingApproval)

        val logs = backend.observeLogs(targetId).value
        assertTrue(logs.any { it.level == LogLevel.WARN && it.message.contains("Wait for backup verification") })
    }

    @Test
    fun retryClearsErrorAndResumesRunning() = runTest {
        val targetId = "agent-tests"
        val before = backend.agents.value.first { it.id == targetId }
        assertEquals(AgentStatus.ERROR, before.status)
        assertNotNull(before.lastError)

        val result = backend.retry(targetId)
        assertTrue(result.isSuccess)

        val after = backend.agents.value.first { it.id == targetId }
        assertEquals(AgentStatus.RUNNING, after.status)
        assertNull(after.lastError)
    }

    @Test
    fun sendPromptNormalAndRiskyFlows() = runTest {
        val targetId = "agent-docs"

        val blankResult = backend.sendPrompt(targetId, "   ")
        assertTrue(blankResult.isFailure)

        val normalResult = backend.sendPrompt(targetId, "Audit README links")
        assertTrue(normalResult.isSuccess)
        val running = backend.agents.value.first { it.id == targetId }
        assertEquals(AgentStatus.RUNNING, running.status)
        assertEquals("Audit README links", running.currentTask)

        val riskyResult = backend.sendPrompt(targetId, "deploy staging build")
        assertTrue(riskyResult.isSuccess)
        val waiting = backend.agents.value.first { it.id == targetId }
        assertEquals(AgentStatus.NEEDS_APPROVAL, waiting.status)
        assertNotNull(waiting.pendingApproval)
    }

    @Test
    fun stopStartAndTickOnceUpdateRunningLogsOnly() = runTest {
        val runningId = "agent-refactor"
        val idleId = "agent-docs"

        val runningLogsBefore = backend.observeLogs(runningId).value.size
        val idleLogsBefore = backend.observeLogs(idleId).value.size

        backend.tickOnce()

        assertEquals(runningLogsBefore + 1, backend.observeLogs(runningId).value.size)
        assertEquals(idleLogsBefore, backend.observeLogs(idleId).value.size)

        assertTrue(backend.stop(runningId).isSuccess)
        assertEquals(AgentStatus.IDLE, backend.agents.value.first { it.id == runningId }.status)

        assertTrue(backend.start(runningId).isSuccess)
        assertEquals(AgentStatus.RUNNING, backend.agents.value.first { it.id == runningId }.status)
    }

    @Test
    fun triggerDemoErrorAndResetDemoSwarmRestoreCleanState() = runTest {
        val erroredId = backend.triggerDemoError("agent-refactor")
        assertEquals("agent-refactor", erroredId)
        val errored = backend.agents.value.first { it.id == "agent-refactor" }
        assertEquals(AgentStatus.ERROR, errored.status)
        assertNotNull(errored.lastError)

        assertTrue(backend.retry("agent-refactor").isSuccess)
        assertEquals(AgentStatus.RUNNING, backend.agents.value.first { it.id == "agent-refactor" }.status)

        backend.sendPrompt("agent-docs", "模拟故障报错")
        assertEquals(AgentStatus.ERROR, backend.agents.value.first { it.id == "agent-docs" }.status)

        backend.resetDemoSwarm()
        assertEquals(4, backend.agents.value.size)
        assertEquals(AgentStatus.RUNNING, backend.agents.value.first { it.id == "agent-refactor" }.status)
        assertEquals(AgentStatus.IDLE, backend.agents.value.first { it.id == "agent-docs" }.status)
    }
}
