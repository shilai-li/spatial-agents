package com.spatialagents.app.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class AccountQuotaTest {

    @Before
    fun resetController() {
        AccountQuotaController.setReserveFloor(15)
        AccountQuotaController.setPolicy(LowQuotaPolicy.PAUSE_AND_ASK)
        AccountQuotaController.applyHealthyPreset()
    }

    private fun stateWithPercentages(
        agy: Int = 88,
        claude: Int = 74,
        codex: Int = 92,
        hermes: Int = 58,
        reserveFloor: Int = 15,
        policy: LowQuotaPolicy = LowQuotaPolicy.PAUSE_AND_ASK,
    ): AccountQuotaState {
        val base = AccountQuotaController.defaultProviders()
        return AccountQuotaState(
            providers = mapOf(
                AgentRuntimeOption.AGY to base.getValue(AgentRuntimeOption.AGY).copy(remainingPercent = agy),
                AgentRuntimeOption.CLAUDE to base.getValue(AgentRuntimeOption.CLAUDE).copy(remainingPercent = claude),
                AgentRuntimeOption.CODEX to base.getValue(AgentRuntimeOption.CODEX).copy(remainingPercent = codex),
                AgentRuntimeOption.HERMES to base.getValue(AgentRuntimeOption.HERMES).copy(remainingPercent = hermes),
            ),
            reserveFloorPercent = reserveFloor,
            policy = policy,
        )
    }

    @Test
    fun healthForRespectsExhaustedCriticalWarningAndHealthyBoundaries() {
        val state = stateWithPercentages(
            agy = 35,
            claude = 34,
            codex = 15,
            hermes = 0,
            reserveFloor = 15,
        )

        assertEquals(QuotaHealth.HEALTHY, state.healthFor(AgentRuntimeOption.AGY))
        assertEquals(QuotaHealth.WARNING, state.healthFor(AgentRuntimeOption.CLAUDE))
        assertEquals(QuotaHealth.CRITICAL, state.healthFor(AgentRuntimeOption.CODEX))
        assertEquals(QuotaHealth.EXHAUSTED, state.healthFor(AgentRuntimeOption.HERMES))

        val raisedFloor = stateWithPercentages(
            agy = 21,
            claude = 20,
            codex = 1,
            hermes = -5,
            reserveFloor = 20,
        )
        assertEquals(QuotaHealth.WARNING, raisedFloor.healthFor(AgentRuntimeOption.AGY))
        assertEquals(QuotaHealth.CRITICAL, raisedFloor.healthFor(AgentRuntimeOption.CLAUDE))
        assertEquals(QuotaHealth.CRITICAL, raisedFloor.healthFor(AgentRuntimeOption.CODEX))
        assertEquals(QuotaHealth.EXHAUSTED, raisedFloor.healthFor(AgentRuntimeOption.HERMES))
    }

    @Test
    fun worstHealthAggregatesMostSevereStatusAcrossRequestedRuntimes() {
        val state = stateWithPercentages(
            agy = 80,
            claude = 28,
            codex = 10,
            hermes = 0,
            reserveFloor = 15,
        )

        assertEquals(QuotaHealth.HEALTHY, state.worstHealth(emptyList()))
        assertEquals(QuotaHealth.HEALTHY, state.worstHealth(listOf(AgentRuntimeOption.AGY)))
        assertEquals(
            QuotaHealth.WARNING,
            state.worstHealth(listOf(AgentRuntimeOption.AGY, AgentRuntimeOption.CLAUDE)),
        )
        assertEquals(
            QuotaHealth.CRITICAL,
            state.worstHealth(listOf(AgentRuntimeOption.AGY, AgentRuntimeOption.CLAUDE, AgentRuntimeOption.CODEX)),
        )
        assertEquals(
            QuotaHealth.EXHAUSTED,
            state.worstHealth(AgentRuntimeOption.entries),
        )
    }

    @Test
    fun bestFallbackPrefersHighestAboveReserveFloorAndFallsBackToHighestOverall() {
        // Above reserve floor: CODEX (92%) beats AGY (88%) when excluding CLAUDE
        val healthy = stateWithPercentages(agy = 88, claude = 10, codex = 92, hermes = 58, reserveFloor = 15)
        val bestForClaude = healthy.bestFallback(exclude = AgentRuntimeOption.CLAUDE)
        assertNotNull(bestForClaude)
        assertEquals(AgentRuntimeOption.CODEX, bestForClaude!!.runtime)
        assertEquals(92, bestForClaude.remainingPercent)

        // Excluding CODEX selects AGY (88%)
        val bestForCodex = healthy.bestFallback(exclude = AgentRuntimeOption.CODEX)
        assertNotNull(bestForCodex)
        assertEquals(AgentRuntimeOption.AGY, bestForCodex!!.runtime)

        // When all other providers are at or below reserveFloor, picks highest remaining overall
        val allLow = stateWithPercentages(agy = 12, claude = 50, codex = 15, hermes = 4, reserveFloor = 15)
        val bestWhenAllLow = allLow.bestFallback(exclude = AgentRuntimeOption.CLAUDE)
        assertNotNull(bestWhenAllLow)
        assertEquals(AgentRuntimeOption.CODEX, bestWhenAllLow!!.runtime)
        assertEquals(15, bestWhenAllLow.remainingPercent)

        // Single-provider map excluding itself returns null
        val single = AccountQuotaState(
            providers = mapOf(
                AgentRuntimeOption.CLAUDE to AccountQuotaController.defaultProviderFor(AgentRuntimeOption.CLAUDE),
            ),
        )
        assertNull(single.bestFallback(exclude = AgentRuntimeOption.CLAUDE))
    }

    @Test
    fun presetsSetExpectedClaudeQuotaAndPreserveGuardrails() {
        AccountQuotaController.setReserveFloor(20)
        AccountQuotaController.setPolicy(LowQuotaPolicy.AUTO_FALLBACK)

        AccountQuotaController.applyClaudeLowPreset()
        val low = AccountQuotaController.state.value
        assertEquals(10, low.quotaFor(AgentRuntimeOption.CLAUDE).remainingPercent)
        assertEquals("resets 42m", low.quotaFor(AgentRuntimeOption.CLAUDE).resetLabel)
        assertEquals(QuotaHealth.CRITICAL, low.healthFor(AgentRuntimeOption.CLAUDE))
        assertEquals(20, low.reserveFloorPercent)
        assertEquals(LowQuotaPolicy.AUTO_FALLBACK, low.policy)

        AccountQuotaController.applyClaudeExhaustedPreset()
        val exhausted = AccountQuotaController.state.value
        assertEquals(0, exhausted.quotaFor(AgentRuntimeOption.CLAUDE).remainingPercent)
        assertEquals("resets 42m", exhausted.quotaFor(AgentRuntimeOption.CLAUDE).resetLabel)
        assertEquals(QuotaHealth.EXHAUSTED, exhausted.healthFor(AgentRuntimeOption.CLAUDE))

        AccountQuotaController.applyHealthyPreset()
        val restored = AccountQuotaController.state.value
        assertEquals(74, restored.quotaFor(AgentRuntimeOption.CLAUDE).remainingPercent)
        assertEquals(88, restored.quotaFor(AgentRuntimeOption.AGY).remainingPercent)
        assertEquals(92, restored.quotaFor(AgentRuntimeOption.CODEX).remainingPercent)
        assertEquals(58, restored.quotaFor(AgentRuntimeOption.HERMES).remainingPercent)
        assertEquals(QuotaHealth.HEALTHY, restored.worstHealth(AgentRuntimeOption.entries))
        assertEquals(20, restored.reserveFloorPercent)
        assertEquals(LowQuotaPolicy.AUTO_FALLBACK, restored.policy)
    }

    @Test
    fun adjustQuotaClampsBetweenZeroAndOneHundredAndGentleDrainOnlyAffectsActive() {
        AccountQuotaController.adjustQuota(AgentRuntimeOption.AGY, 50)
        assertEquals(100, AccountQuotaController.state.value.quotaFor(AgentRuntimeOption.AGY).remainingPercent)

        AccountQuotaController.adjustQuota(AgentRuntimeOption.AGY, -250)
        assertEquals(0, AccountQuotaController.state.value.quotaFor(AgentRuntimeOption.AGY).remainingPercent)

        AccountQuotaController.adjustQuota(AgentRuntimeOption.AGY, 40)
        assertEquals(40, AccountQuotaController.state.value.quotaFor(AgentRuntimeOption.AGY).remainingPercent)

        val codexBefore = AccountQuotaController.state.value.quotaFor(AgentRuntimeOption.CODEX).remainingPercent
        AccountQuotaController.tickGentleDrain(setOf(AgentRuntimeOption.AGY))
        assertEquals(39, AccountQuotaController.state.value.quotaFor(AgentRuntimeOption.AGY).remainingPercent)
        assertEquals(codexBefore, AccountQuotaController.state.value.quotaFor(AgentRuntimeOption.CODEX).remainingPercent)
    }

    @Test
    fun compactHeaderSummaryFormatsPrimaryProvidersAndSurfacesCriticalHermes() {
        val defaultState = AccountQuotaController.state.value
        assertEquals("claude 74% · agy 88% · codex 92%", defaultState.compactHeaderSummary())

        AccountQuotaController.applyClaudeLowPreset()
        assertEquals("claude 10% · agy 88% · codex 92%", AccountQuotaController.state.value.compactHeaderSummary())

        AccountQuotaController.applyClaudeExhaustedPreset()
        assertEquals("claude 0% · agy 88% · codex 92%", AccountQuotaController.state.value.compactHeaderSummary())

        AccountQuotaController.applyHealthyPreset()
        AccountQuotaController.adjustQuota(AgentRuntimeOption.HERMES, -48)
        assertEquals(
            "claude 74% · agy 88% · codex 92% · hermes 10%",
            AccountQuotaController.state.value.compactHeaderSummary(),
        )
    }
}
