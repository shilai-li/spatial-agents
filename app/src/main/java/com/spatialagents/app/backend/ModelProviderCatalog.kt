package com.spatialagents.app.backend

/**
 * Curated or dynamically fetched CLI model option for an [AgentRuntimeOption].
 */
data class RuntimeModelOption(
    val id: String,
    val displayName: String,
    val provider: String? = null,
)

/**
 * Pure-Kotlin catalog of providers, curated models, provider inference, and compact labels
 * for all supported agent CLI runtimes (`agy`, `claude`, `codex`, `hermes`).
 */
object ModelProviderCatalog {

    fun providersFor(runtime: AgentRuntimeOption): List<String> = when (runtime) {
        AgentRuntimeOption.AGY -> listOf("google", "anthropic")
        AgentRuntimeOption.HERMES -> listOf(
            "nous",
            "openrouter",
            "anthropic",
            "openai",
            "openai-codex",
            "gemini",
            "deepseek",
        )
        AgentRuntimeOption.CLAUDE -> listOf("anthropic")
        AgentRuntimeOption.CODEX -> listOf("openai")
    }

    fun curatedModels(runtime: AgentRuntimeOption): List<RuntimeModelOption> = when (runtime) {
        AgentRuntimeOption.AGY -> listOf(
            RuntimeModelOption("gemini-4-neon-xhigh", "Gemini 4 Neon XHigh", "google"),
            RuntimeModelOption("gemini-4-neon-high", "Gemini 4 Neon High", "google"),
            RuntimeModelOption("gemini-4-neon-medium", "Gemini 4 Neon Medium", "google"),
            RuntimeModelOption("gemini-4-carbon-high", "Gemini 4 Carbon High", "google"),
            RuntimeModelOption("gemini-4-carbon-medium", "Gemini 4 Carbon Medium", "google"),
            RuntimeModelOption("gemini-4-hydrogen-high", "Gemini 4 Hydrogen High", "google"),
            RuntimeModelOption("gemini-pro-orchestrator-neon", "Gemini Pro Orchestrator Neon", "google"),
            RuntimeModelOption("claude-opus-5-5-high", "Claude Opus 5.5 High", "anthropic"),
            RuntimeModelOption("claude-opus-5-5-medium", "Claude Opus 5.5 Medium", "anthropic"),
            RuntimeModelOption("claude-sonnet-5-5-high", "Claude Sonnet 5.5 High", "anthropic"),
            RuntimeModelOption("claude-sonnet-5-5-medium", "Claude Sonnet 5.5 Medium", "anthropic"),
        )
        AgentRuntimeOption.HERMES -> listOf(
            RuntimeModelOption("anthropic/claude-sonnet-4", "Claude Sonnet 4", "anthropic"),
            RuntimeModelOption("anthropic/claude-opus-4", "Claude Opus 4", "anthropic"),
            RuntimeModelOption("openai/gpt-5.4", "GPT-5.4", "openai"),
            RuntimeModelOption("google/gemini-2.5-pro", "Gemini 2.5 Pro", "gemini"),
            RuntimeModelOption("nousresearch/hermes-4-405b", "Hermes 4 405B", "nous"),
            RuntimeModelOption("deepseek/deepseek-chat", "DeepSeek Chat", "deepseek"),
        )
        AgentRuntimeOption.CLAUDE -> listOf(
            RuntimeModelOption("sonnet", "Claude Sonnet", "anthropic"),
            RuntimeModelOption("opus", "Claude Opus", "anthropic"),
            RuntimeModelOption("haiku", "Claude Haiku", "anthropic"),
        )
        AgentRuntimeOption.CODEX -> listOf(
            RuntimeModelOption("gpt-5.4", "GPT-5.4", "openai"),
            RuntimeModelOption("gpt-5.4-mini", "GPT-5.4 Mini", "openai"),
            RuntimeModelOption("o3", "OpenAI o3", "openai"),
        )
    }

    fun inferProviderForModel(modelId: String): String? {
        val lower = modelId.trim().lowercase()
        return when {
            lower.startsWith("gemini") || lower.startsWith("google/") -> "google"
            lower.startsWith("claude") || lower.startsWith("anthropic/") -> "anthropic"
            lower.startsWith("gpt") ||
                lower.startsWith("o1") ||
                lower.startsWith("o3") ||
                lower.startsWith("o4") ||
                lower.startsWith("openai/") -> "openai"
            lower.startsWith("deepseek") -> "deepseek"
            lower.startsWith("nous") || lower.startsWith("hermes") -> "nous"
            else -> null
        }
    }

    /**
     * Produces a concise readable label suitable for compact 1-line Role Orbit tags.
     */
    fun shortModelLabel(modelId: String): String {
        val clean = modelId.trim()
        if (clean.isEmpty()) return ""
        val stripped = clean.substringAfterLast('/')
        return when (stripped.lowercase()) {
            "gemini-4-neon-xhigh" -> "Neon XHigh"
            "gemini-4-neon-high" -> "Neon High"
            "gemini-4-neon-medium" -> "Neon Med"
            "gemini-4-carbon-high" -> "Carbon High"
            "gemini-4-carbon-medium" -> "Carbon Med"
            "gemini-4-hydrogen-high" -> "Hydrogen High"
            "gemini-pro-orchestrator-neon" -> "Orchestrator Neon"
            "claude-opus-5-5-high" -> "Opus 5.5 High"
            "claude-opus-5-5-medium" -> "Opus 5.5 Med"
            "claude-sonnet-5-5-high" -> "Sonnet 5.5 High"
            "claude-sonnet-5-5-medium" -> "Sonnet 5.5 Med"
            "claude-sonnet-4" -> "Sonnet 4"
            "claude-opus-4" -> "Opus 4"
            "hermes-4-405b" -> "Hermes 4 405B"
            "deepseek-chat" -> "DeepSeek"
            else -> stripped
        }
    }
}
