package com.spatialagents.app.backend

import com.spatialagents.app.spatial.RgbColor
import com.spatialagents.app.spatial.Vec3f
import kotlin.math.cos
import kotlin.math.sin

enum class AgentRolePreset(
    val id: String,
    val displayName: String,
    val shortDesc: String,
    val accentHex: Long,
    val accentRgb: RgbColor,
    val focusInstruction: String,
) {
    ARCHITECT(
        id = "architect",
        displayName = "Architect",
        shortDesc = "Designs plan & coordinates tasks",
        accentHex = 0xFF0EA5E9L,
        accentRgb = RgbColor(0.05f, 0.65f, 0.91f),
        focusInstruction = "Outline the implementation plan, interfaces, and task boundaries for the team.",
    ),
    BUILDER(
        id = "builder",
        displayName = "Builder",
        shortDesc = "Implements features & edits code",
        accentHex = 0xFF10B981L,
        accentRgb = RgbColor(0.06f, 0.73f, 0.51f),
        focusInstruction = "Implement the core code changes cleanly in the workspace.",
    ),
    QA(
        id = "qa",
        displayName = "QA Tester",
        shortDesc = "Runs tests & verifies builds",
        accentHex = 0xFFF59E0BL,
        accentRgb = RgbColor(0.96f, 0.62f, 0.04f),
        focusInstruction = "Write/run unit tests, verify builds, and report any regressions.",
    ),
    REVIEWER(
        id = "reviewer",
        displayName = "Reviewer",
        shortDesc = "Audits diff, safety & spatial UX",
        accentHex = 0xFF8B5CF6L,
        accentRgb = RgbColor(0.55f, 0.36f, 0.96f),
        focusInstruction = "Review the git diff for correctness, security, and spatial UX polish.",
    ),
    RESEARCHER(
        id = "researcher",
        displayName = "Researcher",
        shortDesc = "Inspects SDK APIs & references",
        accentHex = 0xFFEC4899L,
        accentRgb = RgbColor(0.93f, 0.28f, 0.60f),
        focusInstruction = "Inspect codebase/SDK APIs and surface exact technical constraints.",
    );

    companion object {
        val DEFAULT_FOUR = listOf(ARCHITECT, BUILDER, QA, REVIEWER)
    }
}

enum class AgentRuntimeOption(val cliName: String, val label: String) {
    AGY("agy", "agy"),
    CLAUDE("claude", "claude"),
    CODEX("codex", "codex"),
    HERMES("hermes", "hermes"),
}

data class OrbitSlotAssignment(
    val slotIndex: Int,
    val role: AgentRolePreset,
    val runtime: AgentRuntimeOption,
    val boundAgentId: String? = null,
    val provider: String? = null,
    val model: String? = null,
    val botName: String? = null,
    val botAssetPath: String? = null,
)

data class ProjectWorkspaceGroup(
    val path: String,
    val name: String,
    val agents: List<AgentSession>,
    val needsApprovalCount: Int,
)

object TeamOrbitHelper {
    const val ORBIT_CAPACITY = 4

    fun normalizePath(path: String): String {
        val trimmed = path.trim()
        if (trimmed == "/" || trimmed == "~") return trimmed
        return trimmed.trimEnd('/')
    }

    /**
     * Resolves [selectedPath] against [existingPaths] so selecting `/srv/dev/Projects/app`
     * matches an already-listed `~/Projects/app` workspace (and vice versa) without creating
     * duplicate sidebar rows.
     */
    fun resolveEquivalentWorkspacePath(
        selectedPath: String,
        existingPaths: Collection<String>,
        homePath: String? = null,
    ): String {
        val norm = normalizePath(selectedPath)
        if (norm.isEmpty()) return ""
        val normalizedExisting = existingPaths.map { normalizePath(it) }
        if (norm in normalizedExisting) return norm

        val normHome = homePath?.let { normalizePath(it) }?.takeIf { it.isNotEmpty() && it != "~" }
        if (normHome != null) {
            val alias = when {
                norm == normHome -> "~"
                norm.startsWith("$normHome/") -> "~/" + norm.removePrefix("$normHome/")
                norm == "~" -> normHome
                norm.startsWith("~/") -> "$normHome/" + norm.removePrefix("~/")
                else -> null
            }
            if (alias != null && alias in normalizedExisting) {
                return alias
            }
        }
        return norm
    }

    fun projectNameFromPath(path: String): String {
        val norm = normalizePath(path)
        if (norm.isBlank() || norm == "~") return "home"
        if (norm == "/") return "root"
        return norm.substringAfterLast('/').ifBlank { norm }
    }

    fun groupByWorkspace(
        agents: List<AgentSession>,
        customPaths: List<String> = emptyList(),
    ): List<ProjectWorkspaceGroup> {
        val buckets = LinkedHashMap<String, MutableList<AgentSession>>()

        for (raw in customPaths) {
            val norm = normalizePath(raw)
            if (norm.isNotEmpty()) {
                buckets.putIfAbsent(norm, mutableListOf())
            }
        }
        for (agent in agents) {
            val norm = normalizePath(agent.workspace.ifBlank { "~" })
            buckets.getOrPut(norm) { mutableListOf() }.add(agent)
        }

        return buckets.map { (path, list) ->
            ProjectWorkspaceGroup(
                path = path,
                name = projectNameFromPath(path),
                agents = list,
                needsApprovalCount = list.count { it.status == AgentStatus.NEEDS_APPROVAL },
            )
        }
    }

    fun assignRoleToOrbit(
        current: List<OrbitSlotAssignment?>,
        role: AgentRolePreset,
        runtime: AgentRuntimeOption,
        preferredSlot: Int = -1,
        provider: String? = null,
        model: String? = null,
        botName: String? = null,
        botAssetPath: String? = null,
    ): Pair<List<OrbitSlotAssignment?>, Int> {
        val slots = List(ORBIT_CAPACITY) { i -> current.getOrNull(i) }.toMutableList()
        val existingIdx = slots.indexOfFirst { it?.role == role }
        if (existingIdx >= 0) {
            return slots to existingIdx
        }

        val targetIdx = if (preferredSlot in 0 until ORBIT_CAPACITY && slots[preferredSlot] == null) {
            preferredSlot
        } else {
            slots.indexOfFirst { it == null }
        }
        if (targetIdx < 0) {
            return slots to -1
        }

        val cleanProvider = provider?.trim()?.takeIf { it.isNotEmpty() && !it.equals("auto", ignoreCase = true) }
        val cleanModel = model?.trim()?.takeIf { it.isNotEmpty() }
        val cleanBotName = botName?.trim()?.takeIf { it.isNotEmpty() }
        val cleanBotAssetPath = botAssetPath?.trim()?.takeIf { it.isNotEmpty() }
        slots[targetIdx] = OrbitSlotAssignment(
            slotIndex = targetIdx,
            role = role,
            runtime = runtime,
            provider = cleanProvider,
            model = cleanModel,
            botName = cleanBotName,
            botAssetPath = cleanBotAssetPath,
        )
        return slots to targetIdx
    }

    fun autoFillFourTeam(
        current: List<OrbitSlotAssignment?>,
        runtime: AgentRuntimeOption,
        provider: String? = null,
        model: String? = null,
    ): List<OrbitSlotAssignment?> {
        var slots = List(ORBIT_CAPACITY) { i -> current.getOrNull(i) }
        for (role in AgentRolePreset.DEFAULT_FOUR) {
            slots = assignRoleToOrbit(
                current = slots,
                role = role,
                runtime = runtime,
                provider = provider,
                model = model,
            ).first
        }
        return slots
    }

    /**
     * Builds the exact verified CLI launch argv for [runtime] with optional [provider] and [model].
     *
     * - `agy`: `["agy"]` + optional `["--model", model]` (never `--provider`, which `agy` rejects)
     * - `hermes`: `["hermes"]` + optional `["--provider", provider]` + optional `["--model", model]`
     * - `claude`: `["claude"]` + optional `["--model", model]`
     * - `codex`: `["codex"]` + optional `["--model", model]`
     */
    fun buildRuntimeLaunchArgs(
        runtime: AgentRuntimeOption,
        provider: String?,
        model: String?,
    ): List<String> {
        val cleanModel = model?.trim()?.takeIf { it.isNotEmpty() }
        val cleanProvider = provider?.trim()?.takeIf { it.isNotEmpty() && !it.equals("auto", ignoreCase = true) }
        return when (runtime) {
            AgentRuntimeOption.AGY -> buildList {
                add("agy")
                if (cleanModel != null) {
                    add("--model")
                    add(cleanModel)
                }
            }
            AgentRuntimeOption.HERMES -> buildList {
                add("hermes")
                if (cleanProvider != null) {
                    add("--provider")
                    add(cleanProvider)
                }
                if (cleanModel != null) {
                    add("--model")
                    add(cleanModel)
                }
            }
            AgentRuntimeOption.CLAUDE -> buildList {
                add("claude")
                if (cleanModel != null) {
                    add("--model")
                    add(cleanModel)
                }
            }
            AgentRuntimeOption.CODEX -> buildList {
                add("codex")
                if (cleanModel != null) {
                    add("--model")
                    add(cleanModel)
                }
            }
        }
    }

    /**
     * Compact 1-line summary of an [OrbitSlotAssignment]'s runtime, provider, and model
     * (e.g. `"agy"`, `"agy · Neon High"`, or `"hermes · openrouter · Sonnet 4"`).
     */
    fun formatSlotRuntimeSummary(slot: OrbitSlotAssignment): String {
        val cleanProvider = slot.provider?.trim()?.takeIf { it.isNotEmpty() && !it.equals("auto", ignoreCase = true) }
        val cleanModel = slot.model?.trim()?.takeIf { it.isNotEmpty() }
        val parts = mutableListOf(slot.runtime.label)
        if (cleanProvider != null && (slot.runtime == AgentRuntimeOption.HERMES || cleanModel == null)) {
            parts += cleanProvider
        }
        if (cleanModel != null) {
            parts += ModelProviderCatalog.shortModelLabel(cleanModel)
        }
        return parts.joinToString(" · ")
    }

    fun removeSlot(current: List<OrbitSlotAssignment?>, slotIndex: Int): List<OrbitSlotAssignment?> {
        return List(ORBIT_CAPACITY) { i ->
            if (i == slotIndex) null else current.getOrNull(i)
        }
    }

    fun computeOrbitLocalPosition(
        slotIndex: Int,
        totalSlots: Int = ORBIT_CAPACITY,
        angleRad: Float,
        radiusX: Float = 0.125f,
        radiusZ: Float = 0.065f,
        bobY: Float = 0f,
    ): Vec3f {
        val count = totalSlots.coerceAtLeast(1)
        val theta = angleRad + (slotIndex.toFloat() / count.toFloat()) * (Math.PI.toFloat() * 2f)
        return Vec3f(
            x = cos(theta) * radiusX,
            y = bobY,
            z = sin(theta) * radiusZ,
        )
    }

    fun sanitizeTerminalName(projectName: String, roleId: String, suffix: String = ""): String {
        val raw = "${projectName}_${roleId}${if (suffix.isNotBlank()) "_$suffix" else ""}"
            .lowercase()
            .replace(Regex("[^a-z0-9_-]"), "-")
            .trim('-', '_')
        return raw.take(32).ifBlank { roleId }
    }

    /**
     * Converts a human 3D bot label (e.g. `"Orange Triangle"`) into a valid `herdr-core` `--name`
     * slug (`1..32` chars of `[a-z0-9_-]`), guaranteeing uniqueness against [existingLiveNames]
     * (case-insensitive) by appending `-2`, `-3`, ... while keeping total length `<= 32`.
     */
    fun sanitizeBotPaneName(
        botDisplayName: String,
        existingLiveNames: Set<String> = emptySet(),
    ): String {
        val raw = botDisplayName
            .lowercase()
            .replace(Regex("[^a-z0-9_-]+"), "-")
            .trim('-', '_')
        val base = raw.take(32).trimEnd('-', '_').ifBlank { "agent-bot" }
        val existingLower = existingLiveNames.map { it.lowercase() }.toSet()
        if (base !in existingLower) {
            return base
        }
        var suffixNum = 2
        while (true) {
            val suffix = "-$suffixNum"
            val maxBaseLen = (32 - suffix.length).coerceAtLeast(1)
            val trimmedBase = base.take(maxBaseLen).trimEnd('-', '_').ifBlank { "bot" }
            val candidate = "$trimmedBase$suffix"
            if (candidate !in existingLower) {
                return candidate
            }
            suffixNum++
        }
    }

    fun buildCollaborativePrompt(
        role: AgentRolePreset,
        sharedGoal: String,
        workspacePath: String,
        teammateSummary: String,
    ): String {
        val goal = sharedGoal.trim().ifBlank { "Inspect and improve the current project" }
        return buildString {
            append("[Team Role: ${role.displayName}] ")
            append("Workspace: $workspacePath. ")
            if (teammateSummary.isNotBlank()) {
                append("Active teammates: $teammateSummary. ")
            }
            append("${role.focusInstruction} ")
            append("Shared mission: $goal")
        }
    }

    /**
     * Keeps the 3D Orbit slots strictly synchronized 1:1 with live `herdr-core` Spatial Agents
     * subagent panes in [workspaceAgents]:
     * 1. Prunes any bound slot whose `boundAgentId` no longer exists in [workspaceAgents]
     *    (while preserving slots currently in-flight in [pendingSpawnSlots]).
     * 2. Hydrates existing live Spatial Agents bot panes (identified via `labels.bot` or a
     *    matching bot slug in `BotStyleCatalog.optionForPaneName`, excluding `orchestrator`
     *    and plain user shells) into empty orbit slots with their exact locked 3D silhouette.
     */
    fun syncOrbitWithLivePanes(
        currentSlots: List<OrbitSlotAssignment?>,
        workspaceAgents: List<AgentSession>,
        selectedBotStyle: com.spatialagents.app.spatial.BotStyleOption = com.spatialagents.app.spatial.BotStyleOption.SWARM_BLOBS,
        pendingSpawnSlots: Set<Int> = emptySet(),
    ): List<OrbitSlotAssignment?> {
        val liveById = workspaceAgents.associateBy { it.id }
        val result = MutableList<OrbitSlotAssignment?>(ORBIT_CAPACITY) { i ->
            val slot = currentSlots.getOrNull(i) ?: return@MutableList null
            val boundId = slot.boundAgentId
            when {
                boundId != null && boundId !in liveById -> null // pane closed externally
                boundId == null && i !in pendingSpawnSlots -> slot
                else -> slot
            }
        }

        val boundIds = result.mapNotNull { it?.boundAgentId }.toMutableSet()
        val usedRoles = result.mapNotNull { it?.role }.toMutableSet()
        val usedAssets = mutableSetOf(
            com.spatialagents.app.spatial.BotStyleCatalog.resolveOrchestratorAssetPath(selectedBotStyle)
        )
        result.forEach { slot ->
            slot?.botAssetPath?.let { usedAssets.add(it) }
        }

        for (agent in workspaceAgents) {
            if (agent.id in boundIds) continue
            if (agent.name.equals("orchestrator", ignoreCase = true) ||
                agent.roleId.equals("orchestrator", ignoreCase = true) ||
                agent.role.equals("orchestrator", ignoreCase = true)
            ) {
                continue
            }

            val matchedBot = agent.botName?.let {
                com.spatialagents.app.spatial.BotStyleCatalog.optionForBotDisplayName(it)
            } ?: com.spatialagents.app.spatial.BotStyleCatalog.optionForPaneName(agent.name)

            // Only sync real Spatial Agents bot panes — never pull unrelated plain user shells into orbit.
            if (agent.botName.isNullOrBlank() && matchedBot == null) continue

            val roleFromBot = when (matchedBot) {
                com.spatialagents.app.spatial.BotStyleOption.BLUE_CLOUD -> AgentRolePreset.ARCHITECT
                com.spatialagents.app.spatial.BotStyleOption.ORANGE_TRI -> AgentRolePreset.QA
                com.spatialagents.app.spatial.BotStyleOption.VIOLET_STAR -> AgentRolePreset.REVIEWER
                com.spatialagents.app.spatial.BotStyleOption.SILVER_DROP -> AgentRolePreset.RESEARCHER
                com.spatialagents.app.spatial.BotStyleOption.MINT_HEART -> AgentRolePreset.BUILDER
                else -> null
            }
            val matchedRole = AgentRolePreset.entries.firstOrNull {
                it.id.equals(agent.roleId, ignoreCase = true) ||
                    it.id.equals(agent.role, ignoreCase = true) ||
                    it.displayName.equals(agent.role, ignoreCase = true)
            } ?: roleFromBot

            // If an unbound slot (e.g. from an in-flight spawn or ~ -> /home migration) already
            // represents this exact bot or role, bind it in place instead of duplicating it!
            val existingUnboundIdx = result.indexOfFirst { slot ->
                slot != null && slot.boundAgentId == null && (
                    (matchedBot?.assetPath != null && slot.botAssetPath == matchedBot.assetPath) ||
                        (!agent.botName.isNullOrBlank() && slot.botName.equals(agent.botName, ignoreCase = true)) ||
                        (matchedRole != null && slot.role == matchedRole)
                    )
            }
            if (existingUnboundIdx >= 0) {
                val existingSlot = result[existingUnboundIdx]!!
                result[existingUnboundIdx] = existingSlot.copy(
                    boundAgentId = agent.id,
                    botName = existingSlot.botName ?: agent.botName
                        ?: matchedBot?.let { com.spatialagents.app.spatial.BotStyleCatalog.cleanBotDisplayName(it) },
                    botAssetPath = existingSlot.botAssetPath ?: matchedBot?.assetPath,
                )
                boundIds.add(agent.id)
                continue
            }

            val emptyIdx = result.indexOfFirst { it == null }
            if (emptyIdx < 0) break

            val role = matchedRole?.takeIf { it !in usedRoles }
                ?: matchedRole
                ?: AgentRolePreset.entries.firstOrNull { it !in usedRoles }
                ?: AgentRolePreset.BUILDER

            val botAsset = matchedBot?.assetPath?.takeIf { it !in usedAssets }?.also { usedAssets.add(it) }
                ?: com.spatialagents.app.spatial.BotStyleCatalog.resolveUniqueSubagentAssetPath(
                    selectedStyle = selectedBotStyle,
                    role = role,
                    usedAssets = usedAssets,
                    agentId = agent.id,
                    agentName = agent.name,
                    agentRole = agent.role,
                )
            val botDisplay = agent.botName?.takeIf { it.isNotBlank() }
                ?: matchedBot?.let { com.spatialagents.app.spatial.BotStyleCatalog.cleanBotDisplayName(it) }
                ?: com.spatialagents.app.spatial.BotStyleCatalog.optionForAssetPath(botAsset)
                    ?.let { com.spatialagents.app.spatial.BotStyleCatalog.cleanBotDisplayName(it) }
                ?: role.displayName

            val runtime = inferRuntimeFromAgent(agent)
            val model = agent.model.takeIf {
                it.isNotBlank() &&
                    !it.equals("herdr-core", ignoreCase = true) &&
                    !it.equals("bash", ignoreCase = true) &&
                    !it.equals("zsh", ignoreCase = true) &&
                    !it.equals("sh", ignoreCase = true) &&
                    !it.equals(runtime.cliName, ignoreCase = true)
            }

            result[emptyIdx] = OrbitSlotAssignment(
                slotIndex = emptyIdx,
                role = role,
                runtime = runtime,
                boundAgentId = agent.id,
                provider = agent.provider,
                model = model,
                botName = botDisplay,
                botAssetPath = botAsset,
            )
            boundIds.add(agent.id)
            usedRoles.add(role)
        }

        return result
    }

    private fun inferRuntimeFromAgent(agent: AgentSession): AgentRuntimeOption {
        val hay = "${agent.model} ${agent.role} ${agent.name} ${agent.provider.orEmpty()}".lowercase()
        return when {
            "claude" in hay || "anthropic" in hay -> AgentRuntimeOption.CLAUDE
            "codex" in hay || "gpt" in hay || "openai" in hay -> AgentRuntimeOption.CODEX
            "hermes" in hay -> AgentRuntimeOption.HERMES
            else -> AgentRuntimeOption.AGY
        }
    }
}
