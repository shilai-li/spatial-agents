package com.spatialagents.app.backend

import com.spatialagents.app.ssh.HostProfile
import com.spatialagents.app.ssh.SshClient
import com.spatialagents.app.ssh.SshClientFactory
import com.spatialagents.app.ssh.SshExecResult
import com.spatialagents.app.ssh.SshLineListener
import com.spatialagents.app.ssh.SshPtyHandle
import com.spatialagents.app.ssh.SshPtyListener
import com.spatialagents.app.ssh.SshStreamHandle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TeamOrbitTest {

    @Test
    fun groupByWorkspaceGroupsAgentsAndPreservesCustomPaths() {
        val agents = listOf(
            AgentSession(
                id = "t1",
                name = "Architect",
                role = "Architect",
                workspace = "/srv/dev/spatial-agents/",
                branch = "main",
                model = "agy",
                status = AgentStatus.RUNNING,
                currentTask = "Planning",
            ),
            AgentSession(
                id = "t2",
                name = "QA",
                role = "QA",
                workspace = "/srv/dev/spatial-agents",
                branch = "main",
                model = "claude",
                status = AgentStatus.NEEDS_APPROVAL,
                currentTask = "Gate",
            ),
            AgentSession(
                id = "t3",
                name = "Deploy",
                role = "Release",
                workspace = "~/Projects/herdr-core",
                branch = "main",
                model = "codex",
                status = AgentStatus.IDLE,
                currentTask = "Idle",
            ),
        )

        val groups = TeamOrbitHelper.groupByWorkspace(
            agents = agents,
            customPaths = listOf("~/Projects/new-project/"),
        )

        assertEquals(3, groups.size)
        assertEquals("~/Projects/new-project", groups[0].path)
        assertEquals("new-project", groups[0].name)
        assertEquals(0, groups[0].agents.size)

        assertEquals("/srv/dev/spatial-agents", groups[1].path)
        assertEquals("spatial-agents", groups[1].name)
        assertEquals(2, groups[1].agents.size)
        assertEquals(1, groups[1].needsApprovalCount)

        assertEquals("~/Projects/herdr-core", groups[2].path)
        assertEquals("herdr-core", groups[2].name)
        assertEquals(1, groups[2].agents.size)
    }

    @Test
    fun assignAutoFillAndRemoveOrbitSlotsRespectDeduplicationAndCapacity() {
        var slots: List<OrbitSlotAssignment?> = List(TeamOrbitHelper.ORBIT_CAPACITY) { null }

        val (afterFirst, idx1) = TeamOrbitHelper.assignRoleToOrbit(
            slots,
            AgentRolePreset.ARCHITECT,
            AgentRuntimeOption.CLAUDE,
        )
        assertEquals(0, idx1)
        slots = afterFirst

        // Duplicate role returns existing slot index without consuming a second slot
        val (afterDup, idxDup) = TeamOrbitHelper.assignRoleToOrbit(
            slots,
            AgentRolePreset.ARCHITECT,
            AgentRuntimeOption.AGY,
        )
        assertEquals(0, idxDup)
        assertEquals(1, afterDup.count { it != null })

        // Auto-fill fills remaining 3 default roles to reach 4
        slots = TeamOrbitHelper.autoFillFourTeam(slots, AgentRuntimeOption.AGY)
        assertEquals(4, slots.count { it != null })
        assertEquals(
            listOf(
                AgentRolePreset.ARCHITECT,
                AgentRolePreset.BUILDER,
                AgentRolePreset.QA,
                AgentRolePreset.REVIEWER,
            ),
            slots.map { it?.role },
        )

        // Adding a 5th role fails gracefully when full
        val (_, idxFull) = TeamOrbitHelper.assignRoleToOrbit(
            slots,
            AgentRolePreset.RESEARCHER,
            AgentRuntimeOption.CODEX,
        )
        assertEquals(-1, idxFull)

        // Removing slot 2 opens it up for Researcher
        val afterRemove = TeamOrbitHelper.removeSlot(slots, 2)
        assertNull(afterRemove[2])
        val (afterFifth, idxFifth) = TeamOrbitHelper.assignRoleToOrbit(
            afterRemove,
            AgentRolePreset.RESEARCHER,
            AgentRuntimeOption.CODEX,
        )
        assertEquals(2, idxFifth)
        assertEquals(AgentRolePreset.RESEARCHER, afterFifth[2]?.role)
    }

    @Test
    fun orbitCoordinatesAndTerminalNameSanitizationAreDeterministic() {
        val p0 = TeamOrbitHelper.computeOrbitLocalPosition(
            slotIndex = 0,
            totalSlots = 4,
            angleRad = 0f,
            radiusX = 0.12f,
            radiusZ = 0.06f,
            bobY = 0.01f,
        )
        val p2 = TeamOrbitHelper.computeOrbitLocalPosition(
            slotIndex = 2,
            totalSlots = 4,
            angleRad = 0f,
            radiusX = 0.12f,
            radiusZ = 0.06f,
            bobY = 0.01f,
        )
        assertTrue(abs(p0.x - 0.12f) < 1e-4f)
        assertTrue(abs(p2.x + 0.12f) < 1e-4f)
        assertTrue(abs(p0.y - 0.01f) < 1e-4f)

        val sanitized = TeamOrbitHelper.sanitizeTerminalName("My Spatial App!", "qa", "42")
        assertEquals("my-spatial-app-_qa_42", sanitized)

        val prompt = TeamOrbitHelper.buildCollaborativePrompt(
            role = AgentRolePreset.BUILDER,
            sharedGoal = "Ship 3D orbit view",
            workspacePath = "~/Projects/spatial-agents",
            teammateSummary = "Architect=t1, Builder=t2",
        )
        assertTrue(prompt.contains("[Team Role: Builder]"))
        assertTrue(prompt.contains("~/Projects/spatial-agents"))
        assertTrue(prompt.contains("Architect=t1, Builder=t2"))
        assertTrue(prompt.contains("Ship 3D orbit view"))
    }

    @Test
    fun demoBackendLaunchTeamSpawnsFourOrbitingAgentsAndHonorsRiskGate() = runTest {
        val demo = DemoAgentBackend(autoTick = false)
        val slots = TeamOrbitHelper.autoFillFourTeam(
            current = List(TeamOrbitHelper.ORBIT_CAPACITY) { null },
            runtime = AgentRuntimeOption.AGY,
        ).filterNotNull()

        val result = demo.launchTeam(
            workspacePath = "~/Projects/orbit-demo",
            slots = slots,
            sharedGoal = "Implement and deploy orbital feature",
        )
        assertTrue(result.isSuccess)
        val spawned = result.getOrThrow()
        assertEquals(4, spawned.size)
        assertTrue(spawned.all { it.workspace == "~/Projects/orbit-demo" })

        // Risky goal ("deploy") puts the Builder into NEEDS_APPROVAL while others run
        val builder = spawned.firstOrNull { it.role == AgentRolePreset.BUILDER.displayName }
        assertNotNull(builder)
        assertEquals(AgentStatus.NEEDS_APPROVAL, builder!!.status)
        assertEquals(3, spawned.count { it.status == AgentStatus.RUNNING })

        // Collaborative logs were recorded
        val firstLogs = demo.observeLogs(spawned.first().id).value
        assertTrue(firstLogs.any { it.message.contains("orbit team") })

        demo.close()
    }

    @Test
    fun herdrCoreBackendLaunchTeamSpawnsBackgroundTerminalsAndSendsTeamPrompts() = runTest {
        val executed = mutableListOf<String>()
        var spawnSeq = 10

        val fakeClient = object : SshClient {
            override val hostFingerprint: String = "SHA256:teamtest"

            override suspend fun exec(command: String, timeoutMs: Long): Result<SshExecResult> {
                executed.add(command)
                return when {
                    command.contains("command -v herdr-core") -> Result.success(
                        SshExecResult(0, "/srv/dev/.local/bin/herdr-core\n", "")
                    )
                    command.contains(" run --bg --keep --json") -> {
                        val addr = "t${spawnSeq++}"
                        Result.success(SshExecResult(0, """{"address":"$addr"}""", ""))
                    }
                    command.contains(" ls --json") -> Result.success(
                        SshExecResult(
                            0,
                            """
                            {
                              "hidden_finished": 0,
                              "machines": [],
                              "terminals": [
                                {"address": "t10", "name": "app_architect", "cwd": "/srv/dev/app", "state": "live", "status": {"state": "working", "title": "Planning"}},
                                {"address": "t11", "name": "app_builder", "cwd": "/srv/dev/app", "state": "live", "status": {"state": "working", "title": "Building"}}
                              ]
                            }
                            """.trimIndent(),
                            "",
                        )
                    )
                    else -> Result.success(SshExecResult(0, "{}", ""))
                }
            }

            override fun startStream(command: String, listener: SshLineListener): SshStreamHandle =
                object : SshStreamHandle { override fun stop() {} }

            override fun startPty(
                command: String,
                cols: Int,
                rows: Int,
                listener: SshPtyListener,
            ): SshPtyHandle? = null

            override fun disconnect() {}
        }

        val backend = HerdrCoreBackend(
            profile = HostProfile(name = "Dev", host = "10.0.0.2", port = 22, username = "dev"),
            sshFactory = object : SshClientFactory {
                override suspend fun connect(profile: HostProfile) = Result.success<SshClient>(fakeClient)
            },
            autoConnect = false,
        )
        assertTrue(backend.connectNow().isSuccess)

        val slots = listOf(
            OrbitSlotAssignment(0, AgentRolePreset.ARCHITECT, AgentRuntimeOption.CLAUDE),
            OrbitSlotAssignment(1, AgentRolePreset.BUILDER, AgentRuntimeOption.AGY),
        )
        val launchRes = backend.launchTeam(
            workspacePath = "/srv/dev/app",
            slots = slots,
            sharedGoal = "Add 3D orbit view",
        )
        assertTrue(launchRes.isSuccess)
        assertEquals(2, launchRes.getOrThrow().size)

        val runCmds = executed.filter { it.contains(" run --bg --keep --json") }
        assertEquals(2, runCmds.size)
        assertTrue(runCmds[0].contains("role=architect") && runCmds[0].contains("claude"))
        assertTrue(runCmds[1].contains("role=builder") && runCmds[1].contains("agy"))

        val sendCmds = executed.filter { it.contains(" send ") }
        assertEquals(2, sendCmds.size)
        assertTrue(sendCmds[0].contains("t10") && sendCmds[0].contains("Architect=t10") && sendCmds[0].contains("Builder=t11"))
        assertTrue(sendCmds[1].contains("t11") && sendCmds[1].contains("Add 3D orbit view"))

        backend.close()
    }
}
