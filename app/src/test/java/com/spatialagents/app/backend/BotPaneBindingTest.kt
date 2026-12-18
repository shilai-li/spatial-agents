package com.spatialagents.app.backend

import com.spatialagents.app.spatial.BotStyleCatalog
import com.spatialagents.app.spatial.BotStyleOption
import com.spatialagents.app.ssh.HostProfile
import com.spatialagents.app.ssh.SshClient
import com.spatialagents.app.ssh.SshClientFactory
import com.spatialagents.app.ssh.SshExecResult
import com.spatialagents.app.ssh.SshLineListener
import com.spatialagents.app.ssh.SshPtyHandle
import com.spatialagents.app.ssh.SshPtyListener
import com.spatialagents.app.ssh.SshStreamHandle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BotPaneBindingTest {

    @Test
    fun sanitizeBotPaneNameNormalizesStripsSpecialCharsAndResolvesCollisionsWithin32Chars() {
        assertEquals("orange-triangle", TeamOrbitHelper.sanitizeBotPaneName("Orange Triangle"))
        assertEquals("peach-dumpling", TeamOrbitHelper.sanitizeBotPaneName("✨ Peach & Dumpling!!"))
        assertEquals("agent-bot", TeamOrbitHelper.sanitizeBotPaneName("   "))
        assertEquals("agent-bot", TeamOrbitHelper.sanitizeBotPaneName("!!!@@@"))

        // Case-insensitive collision suffixes -2, -3
        assertEquals(
            "orange-triangle-2",
            TeamOrbitHelper.sanitizeBotPaneName("Orange Triangle", setOf("Orange-Triangle")),
        )
        assertEquals(
            "orange-triangle-3",
            TeamOrbitHelper.sanitizeBotPaneName("Orange Triangle", setOf("orange-triangle", "ORANGE-TRIANGLE-2")),
        )

        // Long name truncation & suffix still <= 32 chars
        val veryLong = "Super Long Squishy Candy Bot Name Exceeding Thirty Two Characters"
        val base = TeamOrbitHelper.sanitizeBotPaneName(veryLong)
        assertTrue("Expected <= 32 chars, got ${base.length}: $base", base.length in 1..32)
        assertTrue(Regex("^[a-z0-9][a-z0-9_-]*[a-z0-9]$").matches(base))

        val collided = TeamOrbitHelper.sanitizeBotPaneName(veryLong, setOf(base))
        assertTrue("Expected <= 32 chars with suffix, got ${collided.length}: $collided", collided.length <= 32)
        assertTrue(collided.endsWith("-2"))
        assertTrue(Regex("^[a-z0-9_-]+$").matches(collided))
    }

    @Test
    fun optionForAssetPathMatchesKnownBotsAndReturnsNullForUnknown() {
        assertEquals(
            BotStyleOption.ORANGE_TRI,
            BotStyleCatalog.optionForAssetPath("models/bots/bot_04_orange_tri.glb"),
        )
        assertEquals(
            BotStyleOption.PLUM_OWL,
            BotStyleCatalog.optionForAssetPath("models/bots/bot_25_plum_owl.glb"),
        )
        assertEquals(
            BotStyleOption.CUTE_DOT,
            BotStyleCatalog.optionForAssetPath(BotStyleOption.CUTE_DOT.assetPath!!),
        )
        assertNull(BotStyleCatalog.optionForAssetPath("models/bots/does_not_exist.glb"))
    }

    @Test
    fun herdrCoreBackendEnsureAgentPaneSpawnsReusesSameWorkspaceAndSuffixesCrossWorkspace() = runBlocking {
        val executed = mutableListOf<String>()
        var lsJson = """{"terminals":[]}"""
        var nextAddr = 1

        val fakeClient = createFakeSshClient { cmd ->
            executed += cmd
            when {
                cmd.contains("command -v herdr-core") -> Result.success(SshExecResult(0, "/usr/bin/herdr-core\n", ""))
                cmd.contains("ls --json") -> Result.success(SshExecResult(0, lsJson, ""))
                cmd.contains(" run ") -> {
                    val addr = "t-${nextAddr++}"
                    Result.success(SshExecResult(0, """{"address":"$addr"}""", ""))
                }
                else -> Result.success(SshExecResult(0, "", ""))
            }
        }

        val backend = HerdrCoreBackend(
            profile = HostProfile(id = "p1", name = "Test", host = "127.0.0.1", username = "tester"),
            sshFactory = object : SshClientFactory {
                override suspend fun connect(profile: HostProfile): Result<SshClient> = Result.success(fakeClient)
            },
            autoConnect = false,
        )
        try {
            assertTrue(backend.connectNow().isSuccess)

            val slot = OrbitSlotAssignment(
                slotIndex = 0,
                role = AgentRolePreset.BUILDER,
                runtime = AgentRuntimeOption.AGY,
                model = "gemini-4-neon-high",
                botName = "Orange Triangle",
                botAssetPath = BotStyleOption.ORANGE_TRI.assetPath,
            )

            // 1. Spawn new pane named orange-triangle in ~/Projects/spatial-agents
            lsJson = """{"terminals":[{"address":"t-1","name":"orange-triangle","cwd":"~/Projects/spatial-agents","status":{"state":"running"},"labels":{"bot":"Orange Triangle","role":"builder"}}]}"""
            val first = backend.ensureAgentPane(
                workspacePath = "~/Projects/spatial-agents",
                slot = slot,
                paneName = "orange-triangle",
                botDisplayName = "Orange Triangle",
            ).getOrThrow()

            assertEquals("t-1", first.id)
            assertEquals("orange-triangle", first.name)
            val runCmdsAfterFirst = executed.filter { it.contains(" run ") }
            assertEquals(1, runCmdsAfterFirst.size)
            val spawnCmd = runCmdsAfterFirst.single()
            assertTrue("Missing --name orange-triangle: $spawnCmd", spawnCmd.contains("--name") && spawnCmd.contains("orange-triangle"))
            assertTrue("Missing bot label: $spawnCmd", spawnCmd.contains("bot=Orange Triangle"))
            assertTrue("Missing role label: $spawnCmd", spawnCmd.contains("role=builder"))
            assertTrue("Missing agy --model args: $spawnCmd", spawnCmd.contains("agy") && spawnCmd.contains("--model") && spawnCmd.contains("gemini-4-neon-high"))

            // 2. Calling again in the SAME workspace reuses live pane without spawning a duplicate
            val reused = backend.ensureAgentPane(
                workspacePath = "~/Projects/spatial-agents",
                slot = slot,
                paneName = "orange-triangle",
                botDisplayName = "Orange Triangle",
            ).getOrThrow()
            assertEquals("t-1", reused.id)
            assertEquals(1, executed.count { it.contains(" run ") })

            // 3. Calling in a DIFFERENT workspace appends -2 because orange-triangle is live elsewhere
            lsJson = """{"terminals":[
                {"address":"t-1","name":"orange-triangle","cwd":"~/Projects/spatial-agents","status":{"state":"running"}},
                {"address":"t-2","name":"orange-triangle-2","cwd":"~/Projects/herdr-core","status":{"state":"running"}}
            ]}""".trimIndent()
            val second = backend.ensureAgentPane(
                workspacePath = "~/Projects/herdr-core",
                slot = slot,
                paneName = "orange-triangle",
                botDisplayName = "Orange Triangle",
            ).getOrThrow()
            assertEquals("t-2", second.id)
            assertEquals("orange-triangle-2", second.name)
            val runCmdsAfterSecond = executed.filter { it.contains(" run ") }
            assertEquals(2, runCmdsAfterSecond.size)
            assertTrue("Expected --name orange-triangle-2: ${runCmdsAfterSecond.last()}", runCmdsAfterSecond.last().contains("orange-triangle-2"))
        } finally {
            backend.close()
        }
    }

    @Test
    fun herdrCoreBackendLaunchTeamReusesBoundAgentAndNamesUnboundSlotsAfterBotName() = runBlocking {
        val executed = mutableListOf<String>()
        var lsJson = """{"terminals":[{"address":"t-bound","name":"orange-triangle","cwd":"~/Projects/spatial-agents","status":{"state":"running"}}]}"""

        val fakeClient = createFakeSshClient { cmd ->
            executed += cmd
            when {
                cmd.contains("command -v herdr-core") -> Result.success(SshExecResult(0, "/usr/bin/herdr-core\n", ""))
                cmd.contains("ls --json") -> Result.success(SshExecResult(0, lsJson, ""))
                cmd.contains(" run ") -> {
                    lsJson = """{"terminals":[
                        {"address":"t-bound","name":"orange-triangle","cwd":"~/Projects/spatial-agents","status":{"state":"running"}},
                        {"address":"t-new","name":"blue-cloud","cwd":"~/Projects/spatial-agents","status":{"state":"running"}}
                    ]}""".trimIndent()
                    Result.success(SshExecResult(0, """{"address":"t-new"}""", ""))
                }
                else -> Result.success(SshExecResult(0, "", ""))
            }
        }

        val backend = HerdrCoreBackend(
            profile = HostProfile(id = "p2", name = "Test", host = "127.0.0.1", username = "tester"),
            sshFactory = object : SshClientFactory {
                override suspend fun connect(profile: HostProfile): Result<SshClient> = Result.success(fakeClient)
            },
            autoConnect = false,
        )
        try {
            assertTrue(backend.connectNow().isSuccess)
            assertTrue(backend.refreshAgents().isSuccess)

            val boundSlot = OrbitSlotAssignment(
                slotIndex = 0,
                role = AgentRolePreset.BUILDER,
                runtime = AgentRuntimeOption.AGY,
                boundAgentId = "t-bound",
                botName = "Orange Triangle",
                botAssetPath = BotStyleOption.ORANGE_TRI.assetPath,
            )
            val unboundSlot = OrbitSlotAssignment(
                slotIndex = 1,
                role = AgentRolePreset.ARCHITECT,
                runtime = AgentRuntimeOption.CODEX,
                boundAgentId = null,
                botName = "Blue Cloud",
                botAssetPath = BotStyleOption.BLUE_CLOUD.assetPath,
            )

            val sessions = backend.launchTeam(
                workspacePath = "~/Projects/spatial-agents",
                slots = listOf(boundSlot, unboundSlot),
                sharedGoal = "Verify 1-bot-1-pane team run",
            ).getOrThrow()

            assertEquals(2, sessions.size)
            assertEquals("t-bound", sessions[0].id)
            assertEquals("t-new", sessions[1].id)

            // Only the unbound slot spawned a new pane, and it was named after its botName ("blue-cloud")
            val runCmds = executed.filter { it.contains(" run ") }
            assertEquals(1, runCmds.size)
            assertTrue("Expected blue-cloud pane name: ${runCmds.single()}", runCmds.single().contains("blue-cloud"))
            assertTrue("Expected bot=Blue Cloud label: ${runCmds.single()}", runCmds.single().contains("bot=Blue Cloud"))

            // Both panes received the coordinated mission prompt
            val sendCmds = executed.filter { it.contains(" send ") }
            assertEquals(2, sendCmds.size)
            assertTrue(sendCmds[0].contains("t-bound"))
            assertTrue(sendCmds[1].contains("t-new"))
        } finally {
            backend.close()
        }
    }

    @Test
    fun demoAgentBackendEnsureAgentPaneCreatesNamedPaneAndReusesOnRepeatCall() = runBlocking {
        val demo = DemoAgentBackend(autoTick = false)
        try {
            val initialCount = demo.agents.value.size
            val slot = OrbitSlotAssignment(
                slotIndex = 0,
                role = AgentRolePreset.BUILDER,
                runtime = AgentRuntimeOption.CLAUDE,
                model = "claude-sonnet-4-6",
                botName = "Mint Heart",
                botAssetPath = BotStyleOption.MINT_HEART.assetPath,
            )

            val first = demo.ensureAgentPane(
                workspacePath = "~/Projects/spatial-agents",
                slot = slot,
                paneName = "Mint Heart",
                botDisplayName = "Mint Heart",
            ).getOrThrow()
            assertEquals("mint-heart", first.name)
            assertEquals(AgentStatus.IDLE, first.status)
            assertEquals("claude-sonnet-4-6", first.model)
            assertEquals(initialCount + 1, demo.agents.value.size)

            // Repeat call in same workspace reuses without adding duplicate
            val reusedByName = demo.ensureAgentPane(
                workspacePath = "~/Projects/spatial-agents",
                slot = slot,
                paneName = "mint-heart",
                botDisplayName = "Mint Heart",
            ).getOrThrow()
            assertEquals(first.id, reusedByName.id)
            assertEquals(initialCount + 1, demo.agents.value.size)

            // Repeat call with boundAgentId also reuses
            val reusedByBound = demo.ensureAgentPane(
                workspacePath = "~/Projects/other",
                slot = slot.copy(boundAgentId = first.id),
                paneName = "mint-heart",
                botDisplayName = "Mint Heart",
            ).getOrThrow()
            assertEquals(first.id, reusedByBound.id)
            assertEquals(initialCount + 1, demo.agents.value.size)
        } finally {
            demo.close()
        }
    }

    @Test
    fun parseHerdrAppSpacesAndKeepPaneIdExtractSpacesMachineNullAndTerminals() {
        val lsJson = """
            {
              "spaces": [
                {
                  "id": "sp-local",
                  "name": "spatial-agents",
                  "folder": "/srv/dev/Projects/spatial-agents",
                  "machine": null,
                  "active": false,
                  "tabs": [
                    {
                      "id": "tb1",
                      "terminals": [
                        {"terminal": "t2a", "pane": "pd101"},
                        {"terminal": "t2b", "pane": "pd102"}
                      ]
                    }
                  ]
                },
                {
                  "id": "sp-remote",
                  "name": "remote-box",
                  "folder": "/srv/dev/Projects/spatial-agents",
                  "machine": "gpu-box",
                  "active": true,
                  "tabs": []
                }
              ]
            }
        """.trimIndent()

        val spaces = HerdrCoreParser.parseHerdrAppSpaces(lsJson)
        assertEquals(2, spaces.size)
        assertEquals("sp-local", spaces[0].id)
        assertEquals("spatial-agents", spaces[0].name)
        assertEquals("/srv/dev/Projects/spatial-agents", spaces[0].folder)
        assertNull(spaces[0].machine)
        assertEquals(false, spaces[0].active)
        assertEquals(setOf("t2a", "t2b"), spaces[0].terminalAddresses)
        assertEquals(mapOf("t2a" to "pd101", "t2b" to "pd102"), spaces[0].terminalToPaneId)

        assertEquals("sp-remote", spaces[1].id)
        assertEquals("gpu-box", spaces[1].machine)
        assertEquals(true, spaces[1].active)
        assertTrue(spaces[1].terminalAddresses.isEmpty())

        assertEquals(
            "pd327abc",
            HerdrCoreParser.parseHerdrAppKeepPaneId("""{"pending": true, "terminal": "t2h", "pane": "pd327abc", "tab": "tb491"}"""),
        )
        assertNull(HerdrCoreParser.parseHerdrAppKeepPaneId("""{"pending": true, "pane": null}"""))
        assertNull(HerdrCoreParser.parseHerdrAppKeepPaneId("not-json"))
    }

    @Test
    fun ensureAgentPaneSurfacesInHerdrAppAcrossAllFourScenarios() = runBlocking {
        // Scenario 1: Terminal already listed in herdr-app ls -> skips terminal.keep
        run {
            val executed = mutableListOf<String>()
            val fakeClient = createFakeSshClient { cmd ->
                executed += cmd
                when {
                    cmd.contains("command -v herdr-core") -> Result.success(SshExecResult(0, "/usr/bin/herdr-core\n", ""))
                    cmd.contains("command -v herdr-app") -> Result.success(SshExecResult(0, "/srv/dev/.local/bin/herdr-app\n", ""))
                    cmd.contains("pwd -P") -> Result.success(SshExecResult(0, "/srv/dev\n", ""))
                    cmd.contains("ls --json") -> Result.success(
                        SshExecResult(0, """{"terminals":[{"address":"t-1","name":"blue-cloud","cwd":"~/Projects/spatial-agents","status":{"state":"running"}}]}""", "")
                    )
                    cmd.contains("herdr-app") && cmd.contains(" ls") -> Result.success(
                        SshExecResult(0, """{"spaces":[{"id":"sp1","name":"spatial-agents","folder":"/srv/dev/Projects/spatial-agents","machine":null,"active":true,"tabs":[{"terminals":[{"terminal":"t-1"}]}]}]}""", "")
                    )
                    else -> Result.success(SshExecResult(0, "", ""))
                }
            }
            val backend = HerdrCoreBackend(
                profile = HostProfile(id = "h1", name = "Test", host = "127.0.0.1", username = "dev"),
                sshFactory = object : SshClientFactory {
                    override suspend fun connect(profile: HostProfile): Result<SshClient> = Result.success(fakeClient)
                },
                autoConnect = false,
            )
            try {
                assertTrue(backend.connectNow().isSuccess)
                val slot = OrbitSlotAssignment(0, AgentRolePreset.ARCHITECT, AgentRuntimeOption.AGY, boundAgentId = "t-1", botName = "Blue Cloud")
                val res = backend.ensureAgentPane("~/Projects/spatial-agents", slot, "blue-cloud", "Blue Cloud")
                assertTrue(res.isSuccess)
                assertTrue("Should NOT call terminal.keep when already attached", executed.none { it.contains("terminal.keep") })
            } finally {
                backend.close()
            }
        }

        // Scenario 2: Matching local space exists (inactive) -> space.select + terminal.keep + pane.rename
        run {
            val executed = mutableListOf<String>()
            val fakeClient = createFakeSshClient { cmd ->
                executed += cmd
                when {
                    cmd.contains("command -v herdr-core") -> Result.success(SshExecResult(0, "/usr/bin/herdr-core\n", ""))
                    cmd.contains("command -v herdr-app") -> Result.success(SshExecResult(0, "/srv/dev/.local/bin/herdr-app\n", ""))
                    cmd.contains("pwd -P") -> Result.success(SshExecResult(0, "/srv/dev\n", ""))
                    cmd.contains("ls --json") -> Result.success(SshExecResult(0, """{"terminals":[]}""", ""))
                    cmd.contains(" run ") -> Result.success(SshExecResult(0, """{"address":"t2h"}""", ""))
                    cmd.contains("herdr-app") && cmd.contains(" ls") -> Result.success(
                        SshExecResult(
                            0,
                            """{"spaces":[{"id":"sp-remote","name":"spatial-agents","folder":"/srv/dev/Projects/spatial-agents","machine":"other","active":true,"tabs":[]},{"id":"sp-local","name":"spatial-agents","folder":"/srv/dev/Projects/spatial-agents","machine":null,"active":false,"tabs":[]}]}""",
                            "",
                        )
                    )
                    cmd.contains("terminal.keep") -> Result.success(
                        SshExecResult(0, """{"pending":true,"terminal":"t2h","pane":"pd327","tab":"tb491"}""", "")
                    )
                    else -> Result.success(SshExecResult(0, "{}", ""))
                }
            }
            val backend = HerdrCoreBackend(
                profile = HostProfile(id = "h2", name = "Test", host = "127.0.0.1", username = "dev"),
                sshFactory = object : SshClientFactory {
                    override suspend fun connect(profile: HostProfile): Result<SshClient> = Result.success(fakeClient)
                },
                autoConnect = false,
            )
            try {
                assertTrue(backend.connectNow().isSuccess)
                val slot = OrbitSlotAssignment(0, AgentRolePreset.ARCHITECT, AgentRuntimeOption.AGY, botName = "Blue Cloud")
                val res = backend.ensureAgentPane("~/Projects/spatial-agents", slot, "blue-cloud", "Blue Cloud")
                assertTrue(res.isSuccess)
                assertTrue("Expected space.select --id sp-local", executed.any { it.contains("space.select") && it.contains("sp-local") })
                assertTrue("Should NOT call space.new when matching local space exists", executed.none { it.contains("space.new") })
                assertTrue("Expected terminal.keep --terminal t2h --place tab", executed.any { it.contains("terminal.keep") && it.contains("t2h") && it.contains("--place tab") })
                assertTrue("Expected pane.rename --pane pd327 --name blue-cloud", executed.any { it.contains("pane.rename") && it.contains("pd327") && it.contains("blue-cloud") })
            } finally {
                backend.close()
            }
        }

        // Scenario 3: No matching space exists -> space.new + terminal.keep + pane.rename
        run {
            val executed = mutableListOf<String>()
            val fakeClient = createFakeSshClient { cmd ->
                executed += cmd
                when {
                    cmd.contains("command -v herdr-core") -> Result.success(SshExecResult(0, "/usr/bin/herdr-core\n", ""))
                    cmd.contains("command -v herdr-app") -> Result.success(SshExecResult(0, "/srv/dev/.local/bin/herdr-app\n", ""))
                    cmd.contains("pwd -P") -> Result.success(SshExecResult(0, "/srv/dev\n", ""))
                    cmd.contains("ls --json") -> Result.success(SshExecResult(0, """{"terminals":[]}""", ""))
                    cmd.contains(" run ") -> Result.success(SshExecResult(0, """{"address":"t2j"}""", ""))
                    cmd.contains("herdr-app") && cmd.contains(" ls") -> Result.success(
                        SshExecResult(0, """{"spaces":[{"id":"sp-other","name":"other","folder":"/srv/dev/Projects/other","machine":null,"active":true,"tabs":[]}]}""", "")
                    )
                    cmd.contains("terminal.keep") -> Result.success(
                        SshExecResult(0, """{"pending":true,"terminal":"t2j","pane":"pd999","tab":"tb888"}""", "")
                    )
                    else -> Result.success(SshExecResult(0, "{}", ""))
                }
            }
            val backend = HerdrCoreBackend(
                profile = HostProfile(id = "h3", name = "Test", host = "127.0.0.1", username = "dev"),
                sshFactory = object : SshClientFactory {
                    override suspend fun connect(profile: HostProfile): Result<SshClient> = Result.success(fakeClient)
                },
                autoConnect = false,
            )
            try {
                assertTrue(backend.connectNow().isSuccess)
                val slot = OrbitSlotAssignment(0, AgentRolePreset.BUILDER, AgentRuntimeOption.AGY, botName = "Mint Heart")
                val res = backend.ensureAgentPane("~/Projects/brand-new", slot, "mint-heart", "Mint Heart")
                assertTrue(res.isSuccess)
                assertTrue(
                    "Expected space.new for brand-new folder",
                    executed.any { it.contains("space.new") && it.contains("brand-new") && it.contains("/srv/dev/Projects/brand-new") }
                )
                assertTrue("Expected terminal.keep for t2j", executed.any { it.contains("terminal.keep") && it.contains("t2j") })
                assertTrue("Expected pane.rename for pd999 -> mint-heart", executed.any { it.contains("pane.rename") && it.contains("pd999") && it.contains("mint-heart") })
            } finally {
                backend.close()
            }
        }

        // Scenario 4: herdr-app ls fails (window closed) -> ensureAgentPane still succeeds!
        run {
            val executed = mutableListOf<String>()
            val fakeClient = createFakeSshClient { cmd ->
                executed += cmd
                when {
                    cmd.contains("command -v herdr-core") -> Result.success(SshExecResult(0, "/usr/bin/herdr-core\n", ""))
                    cmd.contains("command -v herdr-app") -> Result.success(SshExecResult(0, "/srv/dev/.local/bin/herdr-app\n", ""))
                    cmd.contains("pwd -P") -> Result.success(SshExecResult(0, "/srv/dev\n", ""))
                    cmd.contains("ls --json") -> Result.success(SshExecResult(0, """{"terminals":[]}""", ""))
                    cmd.contains(" run ") -> Result.success(SshExecResult(0, """{"address":"t2k"}""", ""))
                    cmd.contains("herdr-app") && cmd.contains(" ls") -> Result.success(SshExecResult(1, "", "herdr-app is not running"))
                    else -> Result.success(SshExecResult(0, "", ""))
                }
            }
            val backend = HerdrCoreBackend(
                profile = HostProfile(id = "h4", name = "Test", host = "127.0.0.1", username = "dev"),
                sshFactory = object : SshClientFactory {
                    override suspend fun connect(profile: HostProfile): Result<SshClient> = Result.success(fakeClient)
                },
                autoConnect = false,
            )
            try {
                assertTrue(backend.connectNow().isSuccess)
                val slot = OrbitSlotAssignment(0, AgentRolePreset.QA, AgentRuntimeOption.CODEX, botName = "Orange Triangle")
                val res = backend.ensureAgentPane("~/Projects/spatial-agents", slot, "orange-triangle", "Orange Triangle")
                assertTrue("ensureAgentPane must still succeed when herdr-app is closed", res.isSuccess)
                assertEquals("t2k", res.getOrThrow().id)
                assertTrue("Should NOT invoke terminal.keep when herdr-app ls failed", executed.none { it.contains("terminal.keep") })
            } finally {
                backend.close()
            }
        }
    }

    @Test
    fun isSpatialAgentsSubagentTerminalJsonDistinguishesSubagentsFromOrchestratorAndUnlabeled() {
        assertTrue(
            HerdrCoreParser.isSpatialAgentsSubagentTerminalJson(
                """{"address":"t2h","labels":{"bot":"Blue Cloud","role":"builder"}}"""
            )
        )
        assertTrue(
            HerdrCoreParser.isSpatialAgentsSubagentTerminalJson(
                """{"terminal":{"address":"t2j","labels":{"bot":"Mint Heart","role":"qa"}}}"""
            )
        )
        assertEquals(
            false,
            HerdrCoreParser.isSpatialAgentsSubagentTerminalJson(
                """{"address":"t1","labels":{"bot":"Pink Orb","role":"orchestrator"}}"""
            ),
        )
        assertEquals(
            false,
            HerdrCoreParser.isSpatialAgentsSubagentTerminalJson(
                """{"address":"t2","labels":{"role":"builder"}}"""
            ),
        )
        assertEquals(
            false,
            HerdrCoreParser.isSpatialAgentsSubagentTerminalJson(
                """{"address":"t3","name":"bash"}"""
            ),
        )
        assertEquals(false, HerdrCoreParser.isSpatialAgentsSubagentTerminalJson("not-json"))
    }

    @Test
    fun herdrCoreBackendCloseOrbitSubagentPanesClosesOnlySubagentsLeavingOrchestratorAndUserPanes() = runBlocking {
        val executed = mutableListOf<String>()
        val lsJson = """
            {
              "terminals": [
                {"address": "t-orch", "name": "orchestrator", "cwd": "/srv/dev/Projects/spatial-agents", "status": {"state": "running"}},
                {"address": "t-user", "name": "bash", "cwd": "/srv/dev/Projects/spatial-agents", "status": {"state": "running"}},
                {"address": "t-bound-app", "name": "blue-cloud", "cwd": "/srv/dev/Projects/spatial-agents", "status": {"state": "running"}},
                {"address": "t-bound-raw", "name": "mint-heart", "cwd": "/srv/dev/Projects/spatial-agents", "status": {"state": "running"}},
                {"address": "t-leftover", "name": "orange-triangle", "cwd": "/srv/dev/Projects/spatial-agents", "status": {"state": "running"}},
                {"address": "t-other-ws", "name": "violet-star", "cwd": "/srv/dev/Projects/other-repo", "status": {"state": "running"}}
              ]
            }
        """.trimIndent()
        val herdrAppLsJson = """
            {
              "spaces": [
                {
                  "id": "sp1",
                  "name": "spatial-agents",
                  "folder": "/srv/dev/Projects/spatial-agents",
                  "machine": null,
                  "active": true,
                  "tabs": [
                    {
                      "id": "tb1",
                      "terminals": [
                        {"terminal": "t-orch", "pane": "pd-orch"},
                        {"terminal": "t-bound-app", "pane": "pd-blue"},
                        {"terminal": "t-leftover", "pane": "pd-orange"}
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val fakeClient = createFakeSshClient { cmd ->
            executed += cmd
            when {
                cmd.contains("command -v herdr-core") -> Result.success(SshExecResult(0, "/usr/bin/herdr-core\n", ""))
                cmd.contains("command -v herdr-app") -> Result.success(SshExecResult(0, "/srv/dev/.local/bin/herdr-app\n", ""))
                cmd.contains("pwd -P") -> Result.success(SshExecResult(0, "/srv/dev\n", ""))
                cmd.contains("ls --json") -> Result.success(SshExecResult(0, lsJson, ""))
                cmd.contains("herdr-app") && cmd.contains(" ls") -> Result.success(SshExecResult(0, herdrAppLsJson, ""))
                cmd.contains(" get ") && cmd.contains("t-user") -> Result.success(
                    SshExecResult(0, """{"address":"t-user","name":"bash","labels":{}}""", "")
                )
                cmd.contains(" get ") && cmd.contains("t-leftover") -> Result.success(
                    SshExecResult(0, """{"address":"t-leftover","name":"orange-triangle","labels":{"bot":"Orange Triangle","role":"qa"}}""", "")
                )
                else -> Result.success(SshExecResult(0, "{}", ""))
            }
        }

        val backend = HerdrCoreBackend(
            profile = HostProfile(id = "hc-clear", name = "Test", host = "127.0.0.1", username = "dev"),
            sshFactory = object : SshClientFactory {
                override suspend fun connect(profile: HostProfile): Result<SshClient> = Result.success(fakeClient)
            },
            autoConnect = false,
        )
        try {
            assertTrue(backend.connectNow().isSuccess)

            // Even if t-orch were somehow passed in boundAgentIds, it MUST be skipped!
            val closed = backend.closeOrbitSubagentPanes(
                workspacePath = "~/Projects/spatial-agents",
                boundAgentIds = listOf("t-orch", "t-bound-app", "t-bound-raw"),
            ).getOrThrow()

            // Closed: t-bound-app (pane.close pd-blue), t-bound-raw (kill+rm), t-leftover (pane.close pd-orange) = 3
            assertEquals(3, closed)

            // Surfaced panes closed via herdr-app do pane.close --pane <id>
            assertTrue(executed.any { it.contains("pane.close") && it.contains("pd-blue") })
            assertTrue(executed.any { it.contains("pane.close") && it.contains("pd-orange") })

            // Unattached subagent closed via herdr-core kill + rm
            assertTrue(executed.any { it.contains(" kill ") && it.contains("t-bound-raw") })
            assertTrue(executed.any { it.contains(" rm ") && it.contains("t-bound-raw") })

            // NEVER touched: orchestrator, unlabeled user bash pane, or subagent in another workspace!
            assertTrue("Must NEVER close orchestrator", executed.none { (it.contains("pane.close") && it.contains("pd-orch")) || (it.contains(" kill ") && it.contains("t-orch")) })
            assertTrue("Must NEVER close unlabeled user pane", executed.none { it.contains(" kill ") && it.contains("t-user") })
            assertTrue("Must NEVER inspect or close other workspace", executed.none { (it.contains(" get ") || it.contains(" kill ")) && it.contains("t-other-ws") })
        } finally {
            backend.close()
        }
    }

    @Test
    fun demoAgentBackendCloseOrbitSubagentPanesRemovesTargetedSubagentsPreservingOtherWorkspaces() = runBlocking {
        val demo = DemoAgentBackend(autoTick = false)
        try {
            val slotA = OrbitSlotAssignment(0, AgentRolePreset.BUILDER, AgentRuntimeOption.AGY, botName = "Blue Cloud")
            val slotB = OrbitSlotAssignment(1, AgentRolePreset.QA, AgentRuntimeOption.CODEX, botName = "Mint Heart")
            val paneA = demo.ensureAgentPane("~/Projects/spatial-agents", slotA, "blue-cloud", "Blue Cloud").getOrThrow()
            val paneB = demo.ensureAgentPane("~/Projects/herdr-core", slotB, "mint-heart", "Mint Heart").getOrThrow()

            val removed = demo.closeOrbitSubagentPanes(
                workspacePath = "~/Projects/spatial-agents",
                boundAgentIds = listOf(paneA.id, paneB.id, "orchestrator"),
            ).getOrThrow()

            // Only paneA (same workspace) removed; paneB (different workspace) preserved!
            assertEquals(1, removed)
            assertTrue(demo.agents.value.none { it.id == paneA.id })
            assertTrue(demo.agents.value.any { it.id == paneB.id })
        } finally {
            demo.close()
        }
    }

    private fun createFakeSshClient(
        onExec: suspend (String) -> Result<SshExecResult>,
    ): SshClient = object : SshClient {
        override val hostFingerprint: String = "SHA256:fake"
        override suspend fun exec(command: String, timeoutMs: Long): Result<SshExecResult> = onExec(command)
        override fun startStream(command: String, listener: SshLineListener): SshStreamHandle =
            object : SshStreamHandle { override fun stop() = Unit }
        override fun startPty(command: String, cols: Int, rows: Int, listener: SshPtyListener): SshPtyHandle =
            object : SshPtyHandle {
                override fun write(data: ByteArray): Boolean = true
                override fun resize(cols: Int, rows: Int): Boolean = true
                override fun stop() = Unit
            }
        override fun disconnect() = Unit
    }
}
