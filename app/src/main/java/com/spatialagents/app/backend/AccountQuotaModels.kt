package com.spatialagents.app.backend

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class QuotaHealth {
    HEALTHY,
    WARNING,
    CRITICAL,
    EXHAUSTED,
}

enum class LowQuotaPolicy(
    val id: String,
    val label: String,
) {
    PAUSE_AND_ASK("pause_ask", "Pause & Ask"),
    WARN_ONLY("warn_only", "Warn Only"),
    AUTO_FALLBACK("auto_fallback", "Auto-Fallback");

    companion object {
        fun fromId(id: String?): LowQuotaPolicy =
            entries.firstOrNull { it.id == id } ?: PAUSE_AND_ASK
    }
}

data class ProviderAccountQuota(
    val runtime: AgentRuntimeOption,
    val providerName: String,
    val planLabel: String,
    val remainingPercent: Int,
    val primaryWindowLabel: String,
    val resetLabel: String,
    val secondaryWindowLabel: String? = null,
    val secondaryRemainingPercent: Int? = null,
    val creditSummary: String? = null,
)

data class AccountQuotaState(
    val providers: Map<AgentRuntimeOption, ProviderAccountQuota>,
    val reserveFloorPercent: Int = 15,
    val policy: LowQuotaPolicy = LowQuotaPolicy.PAUSE_AND_ASK,
) {
    fun quotaFor(runtime: AgentRuntimeOption): ProviderAccountQuota =
        providers[runtime] ?: AccountQuotaController.defaultProviderFor(runtime)

    fun healthFor(runtime: AgentRuntimeOption): QuotaHealth {
        val pct = quotaFor(runtime).remainingPercent
        return when {
            pct <= 0 -> QuotaHealth.EXHAUSTED
            pct <= reserveFloorPercent -> QuotaHealth.CRITICAL
            pct < WARNING_THRESHOLD_PERCENT -> QuotaHealth.WARNING
            else -> QuotaHealth.HEALTHY
        }
    }

    fun worstHealth(runtimes: Collection<AgentRuntimeOption> = AgentRuntimeOption.entries): QuotaHealth =
        runtimes.maxOfOrNull { healthFor(it) } ?: QuotaHealth.HEALTHY

    fun bestFallback(exclude: AgentRuntimeOption): ProviderAccountQuota? {
        val candidates = providers.values
            .filter { it.runtime != exclude }
            .sortedBy { it.runtime.ordinal }
        if (candidates.isEmpty()) return null
        val aboveFloor = candidates.filter { it.remainingPercent > reserveFloorPercent }
        val pool = aboveFloor.ifEmpty { candidates }
        return pool.maxByOrNull { it.remainingPercent }
    }

    fun compactHeaderSummary(): String {
        val primaryOrder = mutableListOf(
            AgentRuntimeOption.CLAUDE,
            AgentRuntimeOption.AGY,
            AgentRuntimeOption.CODEX,
        )
        if (healthFor(AgentRuntimeOption.HERMES) >= QuotaHealth.CRITICAL) {
            primaryOrder.add(AgentRuntimeOption.HERMES)
        }
        return primaryOrder.joinToString(" · ") { runtime ->
            "${runtime.label} ${quotaFor(runtime).remainingPercent}%"
        }
    }

    companion object {
        const val WARNING_THRESHOLD_PERCENT = 35
    }
}

object AccountQuotaController {
    private const val PREFS_NAME = "spatial_agents_account_quota"
    private const val KEY_RESERVE_FLOOR = "reserve_floor_percent"
    private const val KEY_POLICY = "low_quota_policy"

    private val _state = MutableStateFlow(
        AccountQuotaState(providers = defaultProviders())
    )
    val state: StateFlow<AccountQuotaState> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    fun defaultProviders(): Map<AgentRuntimeOption, ProviderAccountQuota> = linkedMapOf(
        AgentRuntimeOption.AGY to ProviderAccountQuota(
            runtime = AgentRuntimeOption.AGY,
            providerName = "Google Antigravity",
            planLabel = "Pro · AI Credits",
            remainingPercent = 88,
            primaryWindowLabel = "5h Session",
            resetLabel = "resets 1h 40m",
            secondaryWindowLabel = null,
            secondaryRemainingPercent = null,
            creditSummary = "1,420 AI Credits",
        ),
        AgentRuntimeOption.CLAUDE to ProviderAccountQuota(
            runtime = AgentRuntimeOption.CLAUDE,
            providerName = "Anthropic Claude",
            planLabel = "Max 5x",
            remainingPercent = 74,
            primaryWindowLabel = "5h Session",
            resetLabel = "resets 2h 18m",
            secondaryWindowLabel = "Weekly",
            secondaryRemainingPercent = 61,
            creditSummary = null,
        ),
        AgentRuntimeOption.CODEX to ProviderAccountQuota(
            runtime = AgentRuntimeOption.CODEX,
            providerName = "OpenAI Codex",
            planLabel = "Pro",
            remainingPercent = 92,
            primaryWindowLabel = "5h Session",
            resetLabel = "resets 3h 50m",
            secondaryWindowLabel = "Weekly",
            secondaryRemainingPercent = 79,
            creditSummary = null,
        ),
        AgentRuntimeOption.HERMES to ProviderAccountQuota(
            runtime = AgentRuntimeOption.HERMES,
            providerName = "Hermes Router",
            planLabel = "Prepaid Credits",
            remainingPercent = 58,
            primaryWindowLabel = "Monthly Cap",
            resetLabel = "resets 12d",
            secondaryWindowLabel = null,
            secondaryRemainingPercent = null,
            creditSummary = "$14.60 / $25 left",
        ),
    )

    internal fun defaultProviderFor(runtime: AgentRuntimeOption): ProviderAccountQuota =
        defaultProviders().getValue(runtime)

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedFloor = prefs.getInt(KEY_RESERVE_FLOOR, 15).coerceIn(5, 50)
        val savedPolicy = LowQuotaPolicy.fromId(prefs.getString(KEY_POLICY, null))
        _state.update { current ->
            current.copy(
                reserveFloorPercent = savedFloor,
                policy = savedPolicy,
            )
        }
    }

    fun setReserveFloor(percent: Int) {
        val clamped = percent.coerceIn(5, 50)
        _state.update { it.copy(reserveFloorPercent = clamped) }
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putInt(KEY_RESERVE_FLOOR, clamped)
            ?.apply()
    }

    fun setPolicy(policy: LowQuotaPolicy) {
        _state.update { it.copy(policy = policy) }
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_POLICY, policy.id)
            ?.apply()
    }

    fun applyHealthyPreset() {
        _state.update { current ->
            current.copy(providers = defaultProviders())
        }
    }

    fun applyClaudeLowPreset() {
        val base = defaultProviders().toMutableMap()
        val claude = base.getValue(AgentRuntimeOption.CLAUDE)
        base[AgentRuntimeOption.CLAUDE] = claude.copy(
            remainingPercent = 10,
            resetLabel = "resets 42m",
            secondaryRemainingPercent = 24,
        )
        _state.update { current ->
            current.copy(providers = base)
        }
    }

    fun applyClaudeExhaustedPreset() {
        val base = defaultProviders().toMutableMap()
        val claude = base.getValue(AgentRuntimeOption.CLAUDE)
        base[AgentRuntimeOption.CLAUDE] = claude.copy(
            remainingPercent = 0,
            resetLabel = "resets 42m",
            secondaryRemainingPercent = 12,
        )
        _state.update { current ->
            current.copy(providers = base)
        }
    }

    fun adjustQuota(runtime: AgentRuntimeOption, deltaPercent: Int) {
        _state.update { current ->
            val target = current.quotaFor(runtime)
            val nextPct = (target.remainingPercent + deltaPercent).coerceIn(0, 100)
            val updated = current.providers.toMutableMap()
            updated[runtime] = target.copy(remainingPercent = nextPct)
            current.copy(providers = updated)
        }
    }

    fun tickGentleDrain(activeRuntimes: Set<AgentRuntimeOption>) {
        if (activeRuntimes.isEmpty()) return
        _state.update { current ->
            val updated = current.providers.toMutableMap()
            var changed = false
            for (runtime in activeRuntimes) {
                val quota = current.quotaFor(runtime)
                if (quota.remainingPercent > 0) {
                    updated[runtime] = quota.copy(
                        remainingPercent = (quota.remainingPercent - 1).coerceAtLeast(0),
                    )
                    changed = true
                }
            }
            if (changed) current.copy(providers = updated) else current
        }
    }
}
