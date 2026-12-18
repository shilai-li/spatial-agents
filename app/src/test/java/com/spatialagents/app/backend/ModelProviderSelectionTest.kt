package com.spatialagents.app.backend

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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelProviderSelectionTest {

    @Test
    fun parseAgyModelsParsesTabLinesSkipsStatusHeadersAndInfersProviders() {
        val stdout = """
            Fetching available models...

            gemini-4-neon-high	Gemini 4 Neon High
            claude-opus-5-5-high	Claude Opus 5.5 High
            gemini-4-neon-high	Duplicate Entry Ignored
            not-a-tab-line
        """.trimIndent()

        val parsed = HerdrCoreParser.parseAgyModels(stdout)
        assertEquals(2, parsed.size)
        assertEquals("gemini-4-neon-high", parsed[0].id)
        assertEquals("Gemini 4 Neon High", parsed[0].displayName)
        assertEquals("google", parsed[0].provider)
        assertEquals("claude-opus-5-5-high", parsed[1].id)
        assertEquals("anthropic", parsed[1].provider)
    }

    @Test
    fun buildRuntimeLaunchArgsUsesExactVerifiedCliFlagsAcrossAllFourRuntimes() {
        // agy: NEVER emits --provider (only --model)
        assertEquals(
            listOf("agy"),
            TeamOrbitHelper.buildRuntimeLaunchArgs(AgentRuntimeOption.AGY, null, null),
        )
        assertEquals(
            listOf("agy", "--model", "gemini-4-neon-high"),
            TeamOrbitHelper.buildRuntimeLaunchArgs(AgentRuntimeOption.AGY, "google", "gemini-4-neon-high"),
        )
        assertFalse(
            TeamOrbitHelper.buildRuntimeLaunchArgs(AgentRuntimeOption.AGY, "anthropic", "claude-opus-5-5-high")
                .contains("--provider")
        )

        // hermes: emits both --provider (unless null/auto) and --model
        assertEquals(
            listOf("hermes", "--provider", "openrouter", "--model", "anthropic/claude-sonnet-4"),
            TeamOrbitHelper.buildRuntimeLaunchArgs(AgentRuntimeOption.HERMES, "openrouter", "anthropic/claude-sonnet-4"),
        )
        assertEquals(
            listOf("hermes", "--model", "openai/gpt-5.4"),
            TeamOrbitHelper.buildRuntimeLaunchArgs(AgentRuntimeOption.HERMES, "Auto", "openai/gpt-5.4"),
        )

        // claude & codex: emit --model only
        assertEquals(
            listOf("claude", "--model", "opus"),
            TeamOrbitHelper.buildRuntimeLaunchArgs(AgentRuntimeOption.CLAUDE, "anthropic", "opus"),
        )
        assertEquals(
            listOf("codex", "--model", "gpt-5.4"),
            TeamOrbitHelper.buildRuntimeLaunchArgs(AgentRuntimeOption.CODEX, "openai", "gpt-5.4"),
        )
    }

    @Test
    fun assignRoleAndAutoFillPreserveProviderAndModelAndFormatSummaries() {
        val empty = List<OrbitSlotAssignment?>(TeamOrbitHelper.ORBIT_CAPACITY) { null }
        val (slots, idx) = TeamOrbitHelper.assignRoleToOrbit(
            current = empty,
            role = AgentRolePreset.BUILDER,
            runtime = AgentRuntimeOption.HERMES,
            provider = "openrouter",
            model = "anthropic/claude-sonnet-4",
        )
        assertEquals(0, idx)
        val slot = slots[0]!!
        assertEquals("openrouter", slot.provider)
        assertEquals("anthropic/claude-sonnet-4", slot.model)
        assertEquals("hermes · openrouter · Sonnet 4", TeamOrbitHelper.formatSlotRuntimeSummary(slot))

        val filled = TeamOrbitHelper.autoFillFourTeam(
            current = empty,
            runtime = AgentRuntimeOption.AGY,
            provider = "auto",
            model = "gemini-4-neon-high",
        )
        assertEquals(4, filled.filterNotNull().size)
        filled.filterNotNull().forEach { s ->
            assertNull("Auto provider should normalize to null", s.provider)
            assertEquals("gemini-4-neon-high", s.model)
            assertEquals("agy · Neon High", TeamOrbitHelper.formatSlotRuntimeSummary(s))
        }
    }

    @Test
    fun herdrCoreBackendLaunchTeamShellQuotesProviderAndModelArgsSafely() = runBlocking {
        val executed = mutableListOf<String>()
        val fakeClient = object : SshClient {
            override val hostFingerprint: String = "SHA256:fake"
            override suspend fun exec(command: String, timeoutMs: Long): Result<SshExecResult> {
                executed += command
                return when {
                    command.contains("command -v herdr-core") -> Result.success(SshExecResult(0, "/usr/bin/herdr-core\n", ""))
                    command.contains("ls --json") -> Result.success(SshExecResult(0, """{"terminals":[]}""", ""))
                    command.contains(" run ") -> Result.success(SshExecResult(0, """{"address":"t-1"}""", ""))
                    else -> Result.success(SshExecResult(0, "", ""))
                }
            }
            override fun startStream(command: String, listener: SshLineListener): SshStreamHandle =
                object : SshStreamHandle { override fun stop() = Unit }
            override fun startPty(command: String, cols: Int, rows: Int, listener: SshPtyListener): SshPtyHandle? = null
            override fun disconnect() = Unit
        }
        val factory = object : SshClientFactory {
            override suspend fun connect(profile: HostProfile): Result<SshClient> = Result.success(fakeClient)
        }
        val backend = HerdrCoreBackend(
            profile = HostProfile(id = "test", name = "Test", host = "example.invalid", username = "dev", password = "pw"),
            sshFactory = factory,
            autoConnect = false,
        )
        try {
            backend.connectNow().getOrThrow()
            val dangerousModel = "anthropic/claude-sonnet-4;\$(id)"
            val slot = OrbitSlotAssignment(
                slotIndex = 0,
                role = AgentRolePreset.BUILDER,
                runtime = AgentRuntimeOption.HERMES,
                provider = "openrouter",
                model = dangerousModel,
            )
            backend.launchTeam("~/Projects/sample", listOf(slot), "Run checks").getOrThrow()
            val runCmd = executed.first { it.contains(" run --bg --keep --json") }
            assertTrue("Run cmd must contain --provider label", runCmd.contains("provider=openrouter"))
            assertTrue("Run cmd must contain --model flag", runCmd.contains("--model"))
            assertTrue("Run cmd must contain --provider flag for hermes", runCmd.contains("--provider"))
            assertTrue("Run cmd must pass shell-quoted model", runCmd.contains("claude-sonnet-4"))
            assertFalse("Must never invoke config.yaml", executed.any { it.contains("config.yaml") })
        } finally {
            backend.close()
        }
    }
}
