package com.spatialagents.app.backend

import com.spatialagents.app.terminal.TerminalKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Offline simulated multi-agent swarm for standalone demos, UI iteration, and review without a
 * remote Linux host. Ships initial agents across all four lifecycle states:
 * [AgentStatus.RUNNING], [AgentStatus.NEEDS_APPROVAL], [AgentStatus.ERROR], and [AgentStatus.IDLE].
 */
class DemoAgentBackend(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    autoTick: Boolean = true,
    private val tickIntervalMs: Long = 2_400L,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : AgentBackend {

    companion object {
        private const val MAX_LOGS_PER_AGENT = 200
    }

    private val logIdSeq = AtomicLong(1L)
    private val tickCounter = AtomicLong(0L)
    private var tickJob: Job? = null

    private val _connectionState = MutableStateFlow(
        BackendConnectionState(
            mode = BackendMode.DEMO,
            connected = true,
            hostLabel = "local-demo-swarm",
            statusMessage = "Offline demo swarm active (4 simulated agents)",
        )
    )
    override val connectionState: StateFlow<BackendConnectionState> = _connectionState.asStateFlow()

    private val _agents = MutableStateFlow(initialAgents())
    override val agents: StateFlow<List<AgentSession>> = _agents.asStateFlow()

    private val logFlows = ConcurrentHashMap<String, MutableStateFlow<List<AgentLogEntry>>>()

    private val runningLogScript = listOf(
        LogLevel.TOOL to "rg --files src/spatial/window_manager",
        LogLevel.STDOUT to "Found 14 source files across 3 modules",
        LogLevel.INFO to "Diffing WindowContainer placement policy against PICO SDK 6.3.4",
        LogLevel.TOOL to "./gradlew :app:testDebugUnitTest --tests '*Placement*'",
        LogLevel.STDOUT to "PlacementPolicyTest > rightOfMainWindow PASSED (42ms)",
        LogLevel.INFO to "Preparing next patch hunk for spatial focus handoff",
    )

    private val roleLogScripts: Map<String, List<Pair<LogLevel, String>>> = mapOf(
        "architect" to listOf(
            LogLevel.TOOL to "rg 'WindowContainer|Placement' app/src/main/java",
            LogLevel.STDOUT to "Verified reciprocal 72dp right-chain anchors (Terminal ↔ Quota)",
            LogLevel.INFO to "Checking Cloud Crystal translucent glass compliance (0 opaque fills)",
            LogLevel.TOOL to "git diff --stat HEAD~1",
            LogLevel.STDOUT to "4 files changed, 128 insertions(+), 19 deletions(-)",
            LogLevel.INFO to "Architecture boundary clean — ready for specialist handoff",
        ),
        "builder" to listOf(
            LogLevel.TOOL to "./gradlew :app:compileDebugKotlin --parallel",
            LogLevel.STDOUT to "BUILD SUCCESSFUL in 3.8s (arm64-v8a JNI bundled)",
            LogLevel.INFO to "Streaming SpatialHoverEffectGroup 120ms frosted capsule polish",
            LogLevel.TOOL to "adb shell pidof com.spatialagents.app",
            LogLevel.STDOUT to "Headset hot-reload healthy · 90fps frame pacing locked",
            LogLevel.INFO to "Packaging incremental changeset for QA verification",
        ),
        "qa" to listOf(
            LogLevel.TOOL to "./gradlew testDebugUnitTest",
            LogLevel.STDOUT to "116 tests completed, 0 failed (BotPaneBinding, SpatialTutorial, Localization)",
            LogLevel.TOOL to "cargo test --workspace --manifest-path rust/Cargo.toml",
            LogLevel.STDOUT to "test result: ok. 24 passed; 0 failed; russh TOFU pinning verified",
            LogLevel.INFO to "Validating eye-focus hover capsules & +48dp Z modal occlusion",
            LogLevel.STDOUT to "All PICO Space Pro headset smoke checks GREEN ✓",
        ),
        "reviewer" to listOf(
            LogLevel.TOOL to "git diff --check && grep -rn 'PRIVATE KEY' app/",
            LogLevel.STDOUT to "Security scan clean: 0 leaked secrets, 0 hardcoded host IPs",
            LogLevel.INFO to "Auditing EN / 中文 bilingual string completeness across all dialogs",
            LogLevel.STDOUT to "PR #42 review: zero blocking comments — Cloud Crystal parity 100%",
            LogLevel.INFO to "Checking Demo Mode offline fallback resilience",
            LogLevel.STDOUT to "Approved architecture & accessibility checklist ✓",
        ),
        "release" to listOf(
            LogLevel.TOOL to "cargo build --release --target aarch64-linux-android",
            LogLevel.STDOUT to "Built libspatial_agents_core.so (3.9 MB stripped arm64-v8a)",
            LogLevel.INFO to "Verifying herdr-core v0.4 JSON schema compatibility",
            LogLevel.STDOUT to "Staging dry-run passed with 0 destructive migrations",
            LogLevel.TOOL to "sha256sum app/build/outputs/apk/debug/app-debug.apk",
            LogLevel.STDOUT to "Artifact integrity verified — ready for release sign-off",
        ),
    )

    init {
        seedInitialLogs()
        if (autoTick) {
            tickJob = scope.launch {
                while (isActive) {
                    delay(tickIntervalMs)
                    tickOnce()
                }
            }
        }
    }

    override fun observeLogs(agentId: String): StateFlow<List<AgentLogEntry>> {
        return logFlows.computeIfAbsent(agentId) { MutableStateFlow(emptyList()) }.asStateFlow()
    }

    override fun attachTerminal(
        agentId: String,
        cols: Int,
        rows: Int,
        onData: (ByteArray) -> Unit,
        onClosed: (String?) -> Unit,
    ): TerminalAttachment {
        val agent = findAgent(agentId)
        val header = buildString {
            append("\u001B[1;36m● herdr-core attach ")
            append(agentId)
            append("\u001B[0m  \u001B[90m(")
            append(agent?.workspace ?: "~/Projects/spatial-agents")
            append(" • ")
            append(agent?.model ?: "demo")
            append(")\u001B[0m\r\n")
            append("\u001B[90m────────────────────────────────────────────────────────────\u001B[0m\r\n")
        }
        onData(header.toByteArray(Charsets.UTF_8))

        val logFlow = logFlows.computeIfAbsent(agentId) { MutableStateFlow(emptyList()) }
        var lastSentId = 0L
        val collector = scope.launch {
            logFlow.collect { entries ->
                val fresh = entries.filter { it.id > lastSentId }
                if (fresh.isNotEmpty()) {
                    lastSentId = fresh.last().id
                    val chunk = buildString {
                        for (e in fresh) {
                            val colorCode = when (e.level) {
                                LogLevel.USER -> "1;35"
                                LogLevel.TOOL -> "36"
                                LogLevel.STDOUT -> "32"
                                LogLevel.WARN -> "1;33"
                                LogLevel.ERROR -> "1;31"
                                LogLevel.INFO -> "0"
                            }
                            append("\u001B[")
                            append(colorCode)
                            append("m")
                            append(e.message)
                            append("\u001B[0m\r\n")
                        }
                    }
                    onData(chunk.toByteArray(Charsets.UTF_8))
                }
            }
        }

        return object : TerminalAttachment {
            override fun writeText(text: String): Boolean {
                val clean = text.trimEnd('\r', '\n')
                if (clean.isNotEmpty()) {
                    scope.launch { sendPrompt(agentId, clean) }
                }
                return true
            }

            override fun sendKey(key: TerminalKey): Boolean {
                scope.launch {
                    when (key) {
                        TerminalKey.YES -> approve(agentId)
                        TerminalKey.NO -> reject(agentId)
                        TerminalKey.CTRL_C -> stop(agentId)
                        else -> appendLog(agentId, LogLevel.TOOL, "[key: ${key.label}]")
                    }
                }
                return true
            }

            override fun resize(cols: Int, rows: Int): Boolean = true

            override fun close() {
                collector.cancel()
                onClosed(null)
            }
        }
    }

    override suspend fun ensureOrchestratorPane(
        workspacePath: String,
        runtime: AgentRuntimeOption,
        provider: String?,
        model: String?,
        botDisplayName: String,
    ): Result<AgentSession> {
        val normPath = TeamOrbitHelper.normalizePath(workspacePath.ifBlank { "~/Projects/spatial-agents" })
        _agents.value.firstOrNull { agent ->
            TeamOrbitHelper.normalizePath(agent.workspace.ifBlank { "~" }) == normPath &&
                (agent.name.equals("orchestrator", ignoreCase = true) ||
                    agent.roleId.equals("orchestrator", ignoreCase = true))
        }?.let { return Result.success(it) }

        val runtimeSummary = TeamOrbitHelper.formatSlotRuntimeSummary(
            OrbitSlotAssignment(-1, AgentRolePreset.ARCHITECT, runtime, provider = provider, model = model)
        )
        val id = "orchestrator-${normPath.hashCode().toUInt().toString(16)}"
        val session = AgentSession(
            id = id,
            name = "orchestrator",
            role = "Orchestrator",
            workspace = normPath,
            branch = "main",
            model = runtimeSummary,
            status = AgentStatus.RUNNING,
            currentTask = "$botDisplayName · $runtimeSummary",
            updatedAtMs = clock(),
            botName = botDisplayName,
            roleId = "orchestrator",
            provider = provider,
        )
        _agents.update { existing -> listOf(session) + existing }
        appendLog(id, LogLevel.INFO, "Orchestrator ready ($runtimeSummary) in $normPath")
        return Result.success(session)
    }

    override suspend fun ensureAgentPane(
        workspacePath: String,
        slot: OrbitSlotAssignment,
        paneName: String,
        botDisplayName: String,
    ): Result<AgentSession> {
        val normPath = TeamOrbitHelper.normalizePath(workspacePath.ifBlank { "~/Projects/spatial-agents" })
        val liveAgents = _agents.value

        slot.boundAgentId?.let { boundId ->
            liveAgents.firstOrNull { it.id == boundId }?.let { existing ->
                return Result.success(existing)
            }
        }

        val cleanDesiredSlug = TeamOrbitHelper.sanitizeBotPaneName(paneName)
        liveAgents.firstOrNull { agent ->
            TeamOrbitHelper.normalizePath(agent.workspace.ifBlank { "~" }) == normPath &&
                (agent.name.equals(paneName, ignoreCase = true) ||
                    agent.name.equals(cleanDesiredSlug, ignoreCase = true))
        }?.let { existing ->
            return Result.success(existing)
        }

        val uniqueName = TeamOrbitHelper.sanitizeBotPaneName(
            botDisplayName = paneName,
            existingLiveNames = liveAgents.map { it.name }.toSet(),
        )
        val id = "pane-$uniqueName"
        val cleanModel = slot.model?.trim()?.takeIf { it.isNotEmpty() }
        val session = AgentSession(
            id = id,
            name = uniqueName,
            role = slot.role.displayName,
            workspace = normPath,
            branch = "main",
            model = cleanModel ?: slot.runtime.label,
            status = AgentStatus.IDLE,
            currentTask = "$botDisplayName standing by in $normPath",
            updatedAtMs = clock(),
        )
        _agents.update { existing -> existing + session }
        appendLog(id, LogLevel.INFO, "Opened pane '$uniqueName' for $botDisplayName (${slot.role.displayName}) in $normPath")
        return Result.success(session)
    }

    override suspend fun closeOrbitSubagentPanes(
        workspacePath: String,
        boundAgentIds: List<String>,
    ): Result<Int> {
        val normPath = TeamOrbitHelper.normalizePath(workspacePath.ifBlank { "~/Projects/spatial-agents" })
        val candidateIds = boundAgentIds.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (candidateIds.isEmpty()) return Result.success(0)

        val toRemove = _agents.value
            .filter { agent ->
                agent.id in candidateIds &&
                    TeamOrbitHelper.normalizePath(agent.workspace.ifBlank { "~" }) == normPath &&
                    !agent.id.equals("orchestrator", ignoreCase = true) &&
                    !agent.name.equals("orchestrator", ignoreCase = true) &&
                    !agent.role.equals("orchestrator", ignoreCase = true)
            }
            .map { it.id }
            .toSet()

        if (toRemove.isEmpty()) return Result.success(0)
        _agents.update { existing -> existing.filterNot { it.id in toRemove } }
        for (id in toRemove) {
            logFlows.remove(id)
        }
        return Result.success(toRemove.size)
    }

    override suspend fun closeAgentPane(agentId: String): Result<Boolean> {
        val cleanId = agentId.trim()
        if (cleanId.isEmpty()) return Result.success(false)
        val agent = findAgent(cleanId) ?: return Result.success(false)
        if (agent.id.equals("orchestrator", ignoreCase = true) ||
            agent.name.equals("orchestrator", ignoreCase = true) ||
            agent.role.equals("orchestrator", ignoreCase = true)
        ) {
            return Result.success(false)
        }
        _agents.update { existing -> existing.filterNot { it.id == cleanId } }
        logFlows.remove(cleanId)
        return Result.success(true)
    }

    override suspend fun closeWorkspace(workspacePath: String): Result<Int> {
        val normPath = TeamOrbitHelper.normalizePath(workspacePath.ifBlank { "~/Projects/spatial-agents" })
        val toRemove = _agents.value
            .filter { TeamOrbitHelper.normalizePath(it.workspace.ifBlank { "~" }) == normPath }
            .map { it.id }
            .toSet()
        if (toRemove.isEmpty()) return Result.success(0)
        _agents.update { existing -> existing.filterNot { it.id in toRemove } }
        for (id in toRemove) {
            logFlows.remove(id)
        }
        return Result.success(toRemove.size)
    }

    override suspend fun launchTeam(
        workspacePath: String,
        slots: List<OrbitSlotAssignment>,
        sharedGoal: String,
    ): Result<List<AgentSession>> {
        if (slots.isEmpty()) {
            return Result.failure(IllegalArgumentException("Place at least one role in the orbit first"))
        }
        val normPath = TeamOrbitHelper.normalizePath(workspacePath.ifBlank { "~/Projects/spatial-agents" })
        val projectName = TeamOrbitHelper.projectNameFromPath(normPath)
        val goal = sharedGoal.trim().ifBlank { "Collaborate on $projectName" }
        val lowerGoal = goal.lowercase()
        val needsGate = lowerGoal.contains("deploy") ||
            lowerGoal.contains("migrate") ||
            lowerGoal.contains("push") ||
            lowerGoal.contains("delete")

        val teammateNames = slots.joinToString(", ") {
            "${it.role.displayName} (${TeamOrbitHelper.formatSlotRuntimeSummary(it)})"
        }
        val spawned = mutableListOf<AgentSession>()
        val now = clock()

        for ((idx, slot) in slots.withIndex()) {
            val existingBound = slot.boundAgentId?.let { boundId -> findAgent(boundId) }
            val triggerApproval = needsGate && slot.role == AgentRolePreset.BUILDER
            val runtimeSummary = TeamOrbitHelper.formatSlotRuntimeSummary(slot)
            val modelTag = slot.model?.trim()?.takeIf { it.isNotEmpty() }
            val providerTag = slot.provider?.trim()?.takeIf { it.isNotEmpty() && !it.equals("auto", ignoreCase = true) }

            val baseSession = if (existingBound != null) {
                existingBound
            } else {
                val botDisplay = slot.botName?.trim()?.takeIf { it.isNotEmpty() }
                val paneName = if (botDisplay != null) {
                    TeamOrbitHelper.sanitizeBotPaneName(botDisplay, _agents.value.map { it.name }.toSet())
                } else {
                    "${slot.role.displayName} · $projectName"
                }
                val id = if (botDisplay != null) {
                    "pane-$paneName"
                } else {
                    "team-${projectName.lowercase().replace(Regex("[^a-z0-9]"), "")}-${slot.role.id}"
                }
                AgentSession(
                    id = id,
                    name = paneName,
                    role = slot.role.displayName,
                    workspace = normPath,
                    branch = "team/orbit",
                    model = runtimeSummary,
                    status = AgentStatus.RUNNING,
                    currentTask = "",
                    updatedAtMs = now + idx,
                )
            }

            val id = baseSession.id
            val session = baseSession.copy(
                role = slot.role.displayName,
                workspace = normPath,
                model = runtimeSummary,
                status = if (triggerApproval) AgentStatus.NEEDS_APPROVAL else AgentStatus.RUNNING,
                currentTask = if (triggerApproval) {
                    "Approval gate before applying: $goal"
                } else if (modelTag != null || providerTag != null) {
                    "${slot.role.shortDesc} [$runtimeSummary] — $goal"
                } else {
                    "${slot.role.shortDesc} — $goal"
                },
                pendingApproval = if (triggerApproval) {
                    PendingApproval(
                        id = "apr-$id-$now",
                        summary = "Team action requires operator confirmation",
                        command = goal,
                        riskLevel = "HIGH",
                    )
                } else {
                    null
                },
                lastError = null,
                updatedAtMs = now + idx,
            )
            spawned.add(session)

            _agents.update { existing ->
                val filtered = existing.filterNot { it.id == id }
                filtered + session
            }

            appendLog(id, LogLevel.INFO, "Joined ${slots.size}-agent orbit team in $normPath")
            appendLog(id, LogLevel.INFO, "Teammates: $teammateNames")
            appendLog(id, LogLevel.USER, "Mission: $goal")
            appendLog(id, LogLevel.TOOL, "${slot.role.focusInstruction}")
            if (triggerApproval) {
                appendLog(id, LogLevel.WARN, "Paused for human approval before high-impact action")
            } else {
                val launchCmd = TeamOrbitHelper.buildRuntimeLaunchArgs(slot.runtime, providerTag, modelTag).joinToString(" ")
                appendLog(id, LogLevel.STDOUT, "Running `$launchCmd` — coordinating live with orbit siblings…")
            }
        }

        return Result.success(spawned)
    }

    override suspend fun readWorkspaceDiff(workspacePath: String): Result<WorkspaceDiffSnapshot> {
        val norm = TeamOrbitHelper.normalizePath(workspacePath.ifBlank { "~/Projects/spatial-agents" })
        val sample = if (norm.contains("herdr", ignoreCase = true)) {
            WorkspaceDiffSnapshot(
                workspacePath = norm,
                branch = "feat/osc-7501-events",
                files = listOf(
                    DiffFileChange(
                        path = "src/events/stream.rs",
                        statusCode = "M",
                        addedLines = 18,
                        removedLines = 4,
                        patchLines = listOf(
                            DiffLine(DiffLineKind.HUNK, "@@ -42,10 +42,24 @@ pub fn emit_status_event(term: &Terminal) {"),
                            DiffLine(DiffLineKind.CONTEXT, "     let payload = json!({"),
                            DiffLine(DiffLineKind.REMOVED, "-        \"state\": term.state_str(),"),
                            DiffLine(DiffLineKind.ADDED, "+        \"state\": term.osc_status.state_str(),"),
                            DiffLine(DiffLineKind.ADDED, "+        \"kind\": term.osc_status.kind,"),
                            DiffLine(DiffLineKind.ADDED, "+        \"progress\": term.osc_status.progress,"),
                            DiffLine(DiffLineKind.CONTEXT, "         \"address\": term.address,"),
                            DiffLine(DiffLineKind.CONTEXT, "     });"),
                        ),
                    ),
                    DiffFileChange(
                        path = "tests/ssh_keepalive.rs",
                        statusCode = "A",
                        addedLines = 31,
                        removedLines = 0,
                        patchLines = listOf(
                            DiffLine(DiffLineKind.HUNK, "@@ -0,0 +1,31 @@"),
                            DiffLine(DiffLineKind.ADDED, "+#[tokio::test]"),
                            DiffLine(DiffLineKind.ADDED, "+async fn multiplexed_exec_survives_keepalive_tick() {"),
                            DiffLine(DiffLineKind.ADDED, "+    assert!(session.ping_ms().await.unwrap() < 40);"),
                            DiffLine(DiffLineKind.ADDED, "+}"),
                        ),
                    ),
                ),
                summaryNote = "2 files modified · all 24 cargo tests passing",
            )
        } else {
            WorkspaceDiffSnapshot(
                workspacePath = norm,
                branch = "main",
                files = listOf(
                    DiffFileChange(
                        path = "app/src/main/java/com/spatialagents/app/spatial/AgentGraph3DScene.kt",
                        statusCode = "M",
                        addedLines = 42,
                        removedLines = 9,
                        patchLines = listOf(
                            DiffLine(DiffLineKind.HUNK, "@@ -405,12 +405,26 @@ class AgentGraph3DScene {"),
                            DiffLine(DiffLineKind.CONTEXT, "     val pivot = Entity().apply {"),
                            DiffLine(DiffLineKind.REMOVED, "-        setName(\"orbit_slot_\$idx\")"),
                            DiffLine(DiffLineKind.ADDED, "+        setName(BotEntityHitHelper.entityNameForSlot(idx))"),
                            DiffLine(DiffLineKind.ADDED, "+        components.set(InteractableComponent())"),
                            DiffLine(DiffLineKind.ADDED, "+        components.set(HoverEffectComponent())"),
                            DiffLine(DiffLineKind.ADDED, "+        SpatialAudioAlerts.attachSpatialAudio(this)"),
                            DiffLine(DiffLineKind.CONTEXT, "     }"),
                        ),
                    ),
                    DiffFileChange(
                        path = "app/src/main/java/com/spatialagents/app/voice/SpatialVoiceController.kt",
                        statusCode = "A",
                        addedLines = 94,
                        removedLines = 0,
                        patchLines = listOf(
                            DiffLine(DiffLineKind.HUNK, "@@ -1,0 +1,14 @@"),
                            DiffLine(DiffLineKind.ADDED, "+object VoiceCommandRouter {"),
                            DiffLine(DiffLineKind.ADDED, "+    fun parse(rawTranscript: String): VoiceIntent? = ..."),
                            DiffLine(DiffLineKind.ADDED, "+}"),
                        ),
                    ),
                    DiffFileChange(
                        path = "app/src/main/java/com/spatialagents/app/ui/AgentDetailScreen.kt",
                        statusCode = "M",
                        addedLines = 36,
                        removedLines = 6,
                        patchLines = listOf(
                            DiffLine(DiffLineKind.HUNK, "@@ -742,8 +742,16 @@ fun AgentDetailScreen(...) {"),
                            DiffLine(DiffLineKind.CONTEXT, "     Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {"),
                            DiffLine(DiffLineKind.ADDED, "+        CrystalEyeButton(label = tr(lang, \"Changes\", \"代码变更\"), ...)"),
                            DiffLine(DiffLineKind.ADDED, "+        CrystalEyeButton(label = tr(lang, \"Timeline\", \"执行轨迹\"), ...)"),
                            DiffLine(DiffLineKind.CONTEXT, "     }"),
                        ),
                    ),
                ),
                summaryNote = "3 files changed · +172 / -15 · Cloud Crystal parity verified",
            )
        }
        return Result.success(sample)
    }

    override suspend fun listFolders(
        path: String?,
        includeHidden: Boolean,
    ): Result<RemoteFolderListing> {
        val homePath = "~"
        val norm = TeamOrbitHelper.normalizePath(path.orEmpty().ifBlank { homePath })
        val homeChildren = buildList {
            add(RemoteFolderEntry("Projects", "~/Projects", isGitRepo = false))
            add(RemoteFolderEntry("Documents", "~/Documents", isGitRepo = false))
            add(RemoteFolderEntry("Desktop", "~/Desktop", isGitRepo = false))
            add(RemoteFolderEntry("Downloads", "~/Downloads", isGitRepo = false))
            if (includeHidden) {
                add(RemoteFolderEntry(".config", "~/.config", isGitRepo = false))
            }
        }
        val projectChildren = listOf(
            RemoteFolderEntry("spatial-agents", "~/Projects/spatial-agents", isGitRepo = true),
            RemoteFolderEntry("herdr-core", "~/Projects/herdr-core", isGitRepo = true),
            RemoteFolderEntry("gliff-space", "~/Projects/gliff-space", isGitRepo = true),
            RemoteFolderEntry("dotfiles", "~/Projects/dotfiles", isGitRepo = true),
        )
        val rawFolders = when (norm) {
            "~" -> homeChildren
            "~/Projects" -> projectChildren
            "~/Documents",
            "~/Desktop",
            "~/Downloads",
            "~/.config",
            "~/Projects/spatial-agents",
            "~/Projects/herdr-core",
            "~/Projects/gliff-space",
            "~/Projects/dotfiles",
            -> emptyList()
            else -> return Result.failure(IllegalArgumentException("Folder not found in demo host: $norm"))
        }
        val sorted = rawFolders.sortedWith(
            compareByDescending<RemoteFolderEntry> { it.isGitRepo }
                .thenBy { it.name.lowercase() }
                .thenBy { it.name }
        )
        return Result.success(
            RemoteFolderListing(
                currentPath = norm,
                homePath = homePath,
                parentPath = HerdrCoreParser.computeParentPath(norm),
                folders = sorted,
            )
        )
    }

    override suspend fun sendPrompt(agentId: String, prompt: String): Result<Unit> {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Prompt cannot be blank"))
        }
        val current = findAgent(agentId)
            ?: return Result.failure(NoSuchElementException("Unknown agent: $agentId"))

        appendLog(agentId, LogLevel.USER, "> $trimmed")

        val lower = trimmed.lowercase()
        val requiresApproval = lower.contains("deploy") ||
            lower.contains("delete") ||
            lower.contains("push") ||
            lower.contains("migrate") ||
            trimmed.contains("发布") ||
            trimmed.contains("部署") ||
            trimmed.contains("删除") ||
            trimmed.contains("迁移")
        val triggersError = !requiresApproval && (
            lower.contains("error") ||
                lower.contains("fail") ||
                lower.contains("crash") ||
                trimmed.contains("报错") ||
                trimmed.contains("故障")
            )

        if (requiresApproval) {
            val approval = PendingApproval(
                id = "apr-${clock()}",
                summary = "Confirm high-impact action requested by prompt",
                command = trimmed,
                riskLevel = "HIGH",
            )
            updateAgent(agentId) {
                it.copy(
                    status = AgentStatus.NEEDS_APPROVAL,
                    currentTask = "Waiting for approval: $trimmed",
                    pendingApproval = approval,
                    lastError = null,
                    updatedAtMs = clock(),
                )
            }
            appendLog(agentId, LogLevel.WARN, "Paused for human approval: ${approval.summary}")
        } else if (triggersError) {
            val errDetail = "Simulated failure while running '$trimmed' (exit code 1) — tap Retry to recover"
            updateAgent(agentId) {
                it.copy(
                    status = AgentStatus.ERROR,
                    currentTask = "Failed: $trimmed",
                    pendingApproval = null,
                    lastError = errDetail,
                    updatedAtMs = clock(),
                )
            }
            appendLog(agentId, LogLevel.ERROR, errDetail)
        } else {
            updateAgent(agentId) {
                it.copy(
                    status = AgentStatus.RUNNING,
                    currentTask = trimmed,
                    pendingApproval = null,
                    lastError = null,
                    updatedAtMs = clock(),
                )
            }
            appendLog(
                agentId,
                LogLevel.INFO,
                "Accepted prompt (${current.name}): planning execution steps..."
            )
            when {
                lower.contains("test") || lower.contains("build") || lower.contains("apk") ||
                    trimmed.contains("测试") || trimmed.contains("构建") -> {
                    appendLog(agentId, LogLevel.TOOL, "./gradlew testDebugUnitTest assembleDebug")
                    appendLog(agentId, LogLevel.STDOUT, "✓ All unit tests passed · APK assembled cleanly")
                }
                lower.contains("review") || lower.contains("audit") || trimmed.contains("审查") -> {
                    appendLog(agentId, LogLevel.TOOL, "git diff --stat && layout-audit --cloud-crystal")
                    appendLog(agentId, LogLevel.STDOUT, "✓ Reviewed 6 files · 0 visual regressions found")
                }
            }
        }
        return Result.success(Unit)
    }

    /**
     * Deterministically places the requested demo agent (or the first active Builder / running agent)
     * into [AgentStatus.NEEDS_APPROVAL] without spawning duplicate sessions, so the Guided Demo Tour
     * can showcase the approaching 3D bot gate cleanly.
     */
    fun triggerDemoApproval(agentId: String? = null): String? {
        val currentAgents = _agents.value
        val target = (agentId?.let { id -> currentAgents.firstOrNull { it.id == id } })
            ?: currentAgents.firstOrNull {
                it.role.contains("builder", ignoreCase = true) || it.name.contains("builder", ignoreCase = true)
            }
            ?: currentAgents.firstOrNull { it.status == AgentStatus.RUNNING }
            ?: currentAgents.firstOrNull()
            ?: return null

        val now = clock()
        val approval = PendingApproval(
            id = "apr-demo-${target.id}-$now",
            summary = "Run verification build & spatial layout check",
            command = "./gradlew testDebugUnitTest assembleDebug",
            riskLevel = "MEDIUM",
        )
        updateAgent(target.id) {
            it.copy(
                status = AgentStatus.NEEDS_APPROVAL,
                currentTask = "Waiting for approval: ${approval.summary}",
                pendingApproval = approval,
                lastError = null,
                updatedAtMs = now,
            )
        }
        appendLog(target.id, LogLevel.WARN, "Approval gate triggered: ${approval.command}")
        return target.id
    }

    /**
     * Demo-only helper to transition a target agent into [AgentStatus.ERROR] so the user can
     * watch the coral-red error wire & forward step-out and test one-tap `Retry` recovery.
     */
    fun triggerDemoError(preferredAgentId: String? = null): String? {
        val current = _agents.value
        val target = preferredAgentId?.let { id -> current.firstOrNull { it.id == id } }
            ?: current.firstOrNull { it.id == "agent-tests" }
            ?: current.firstOrNull { it.status == AgentStatus.RUNNING }
            ?: current.firstOrNull()
            ?: return null
        val now = clock()
        val diag = "TimeoutException: russh channel keepalive timed out after 5000ms (tap Retry to recover)"
        updateAgent(target.id) {
            it.copy(
                status = AgentStatus.ERROR,
                currentTask = "Failed: headset SSH integration suite timed out",
                pendingApproval = null,
                lastError = diag,
                updatedAtMs = now,
            )
        }
        appendLog(target.id, LogLevel.TOOL, "cargo test --workspace --test ssh_keepalive")
        appendLog(target.id, LogLevel.ERROR, diag)
        return target.id
    }

    /**
     * Restores the initial 4-agent Demo Mode swarm and fresh seeded logs.
     */
    fun resetDemoSwarm() {
        logFlows.clear()
        _agents.value = initialAgents()
        seedInitialLogs()
    }

    override suspend fun approve(agentId: String): Result<Unit> {
        val agent = findAgent(agentId)
            ?: return Result.failure(NoSuchElementException("Unknown agent: $agentId"))
        val approval = agent.pendingApproval
            ?: return Result.failure(IllegalStateException("Agent $agentId has no pending approval"))

        appendLog(agentId, LogLevel.USER, "APPROVED: ${approval.command}")
        appendLog(agentId, LogLevel.TOOL, "Executing: ${approval.command}")
        appendLog(agentId, LogLevel.STDOUT, "Command exited with status 0")

        updateAgent(agentId) {
            it.copy(
                status = AgentStatus.RUNNING,
                currentTask = "Continuing after approval: ${approval.summary}",
                pendingApproval = null,
                lastError = null,
                updatedAtMs = clock(),
            )
        }
        return Result.success(Unit)
    }

    override suspend fun reject(agentId: String, reason: String?): Result<Unit> {
        val agent = findAgent(agentId)
            ?: return Result.failure(NoSuchElementException("Unknown agent: $agentId"))
        val approval = agent.pendingApproval
            ?: return Result.failure(IllegalStateException("Agent $agentId has no pending approval"))

        val note = reason?.trim().takeUnless { it.isNullOrEmpty() } ?: "Rejected by operator"
        appendLog(agentId, LogLevel.WARN, "REJECTED (${approval.command}): $note")
        appendLog(agentId, LogLevel.INFO, "Rolled back pending action; returning to idle.")

        updateAgent(agentId) {
            it.copy(
                status = AgentStatus.IDLE,
                currentTask = "Standing by (last action rejected)",
                pendingApproval = null,
                lastError = null,
                updatedAtMs = clock(),
            )
        }
        return Result.success(Unit)
    }

    override suspend fun retry(agentId: String): Result<Unit> {
        if (findAgent(agentId) == null) {
            return Result.failure(NoSuchElementException("Unknown agent: $agentId"))
        }
        appendLog(agentId, LogLevel.USER, "RETRY requested by operator")
        appendLog(agentId, LogLevel.INFO, "Clearing previous error state and re-running task...")

        updateAgent(agentId) {
            it.copy(
                status = AgentStatus.RUNNING,
                currentTask = "Retrying: ${it.currentTask.removePrefix("Failed: ")}",
                pendingApproval = null,
                lastError = null,
                updatedAtMs = clock(),
            )
        }
        return Result.success(Unit)
    }

    override suspend fun stop(agentId: String): Result<Unit> {
        if (findAgent(agentId) == null) {
            return Result.failure(NoSuchElementException("Unknown agent: $agentId"))
        }
        appendLog(agentId, LogLevel.WARN, "Agent paused by operator")
        updateAgent(agentId) {
            it.copy(
                status = AgentStatus.IDLE,
                currentTask = "Paused by operator",
                pendingApproval = null,
                updatedAtMs = clock(),
            )
        }
        return Result.success(Unit)
    }

    override suspend fun start(agentId: String): Result<Unit> {
        if (findAgent(agentId) == null) {
            return Result.failure(NoSuchElementException("Unknown agent: $agentId"))
        }
        appendLog(agentId, LogLevel.INFO, "Resuming agent work loop")
        updateAgent(agentId) {
            it.copy(
                status = AgentStatus.RUNNING,
                currentTask = "Active: monitoring workspace changes",
                lastError = null,
                updatedAtMs = clock(),
            )
        }
        return Result.success(Unit)
    }

    /**
     * Advances simulated log output for all currently [AgentStatus.RUNNING] agents by one step.
     * Exposed as internal for deterministic unit tests.
     */
    internal fun tickOnce() {
        val step = tickCounter.getAndIncrement()
        val runningAgents = _agents.value.filter { it.status == AgentStatus.RUNNING }
        for ((index, agent) in runningAgents.withIndex()) {
            val script = logScriptFor(agent)
            val (level, text) = script[((step + index) % script.size).toInt()]
            appendLog(agent.id, level, text)
            updateAgent(agent.id) { it.copy(updatedAtMs = clock()) }
        }
    }

    private fun logScriptFor(agent: AgentSession): List<Pair<LogLevel, String>> {
        val key = "${agent.name} ${agent.role}".lowercase()
        return when {
            key.contains("qa") || key.contains("test") -> roleLogScripts["qa"] ?: runningLogScript
            key.contains("review") || key.contains("doc") -> roleLogScripts["reviewer"] ?: runningLogScript
            key.contains("release") || key.contains("deploy") -> roleLogScripts["release"] ?: runningLogScript
            key.contains("build") || key.contains("dev") -> roleLogScripts["builder"] ?: runningLogScript
            key.contains("architect") || key.contains("refactor") -> roleLogScripts["architect"] ?: runningLogScript
            else -> runningLogScript
        }
    }

    override fun close() {
        tickJob?.cancel()
        scope.cancel()
    }

    private fun findAgent(agentId: String): AgentSession? =
        _agents.value.firstOrNull { it.id == agentId }

    private fun updateAgent(agentId: String, transform: (AgentSession) -> AgentSession) {
        _agents.update { list ->
            list.map { if (it.id == agentId) transform(it) else it }
        }
    }

    private fun appendLog(agentId: String, level: LogLevel, message: String) {
        val flow = logFlows.computeIfAbsent(agentId) { MutableStateFlow(emptyList()) }
        val entry = AgentLogEntry(
            id = logIdSeq.getAndIncrement(),
            timestampMs = clock(),
            level = level,
            message = message,
        )
        flow.update { existing ->
            val next = existing + entry
            if (next.size > MAX_LOGS_PER_AGENT) next.takeLast(MAX_LOGS_PER_AGENT) else next
        }
    }

    private fun initialAgents(): List<AgentSession> {
        val now = clock()
        return listOf(
            AgentSession(
                id = "agent-refactor",
                name = "Refactor Architect",
                role = "Spatial UI & Core",
                workspace = "~/Projects/spatial-agents",
                branch = "feat/shared-space-hub",
                model = "claude-sonnet-4",
                status = AgentStatus.RUNNING,
                currentTask = "Implementing multi-window placement & state sync",
                updatedAtMs = now,
            ),
            AgentSession(
                id = "agent-deploy",
                name = "Release Engineer",
                role = "Schema & Packaging",
                workspace = "~/Projects/herdr-core",
                branch = "release/v0.4",
                model = "gemini-2.5-pro",
                status = AgentStatus.NEEDS_APPROVAL,
                currentTask = "Waiting to run database migration and tag release",
                pendingApproval = PendingApproval(
                    id = "apr-release-01",
                    summary = "Run schema migration on staging SQLite store",
                    command = "cargo run --bin herdr-core -- migrate --apply --backup",
                    riskLevel = "HIGH",
                ),
                updatedAtMs = now - 15_000L,
            ),
            AgentSession(
                id = "agent-tests",
                name = "Integration QA",
                role = "SSH & JNI Verification",
                workspace = "~/Projects/spatial-agents",
                branch = "feat/russh-bridge",
                model = "codex-mini",
                status = AgentStatus.ERROR,
                currentTask = "Failed: russh handshake integration test timed out",
                lastError = "TimeoutException: mock sshd did not respond within 5000ms on port 2222",
                updatedAtMs = now - 42_000L,
            ),
            AgentSession(
                id = "agent-docs",
                name = "Docs & Reviewer",
                role = "Architecture & PR Check",
                workspace = "~/Projects/spatial-agents",
                branch = "main",
                model = "gemini-2.5-flash",
                status = AgentStatus.IDLE,
                currentTask = "Standing by — ready for code review or doc updates",
                updatedAtMs = now - 120_000L,
            ),
        )
    }

    private fun seedInitialLogs() {
        appendLog("agent-refactor", LogLevel.INFO, "Attached to workspace ~/Projects/spatial-agents (feat/shared-space-hub)")
        appendLog("agent-refactor", LogLevel.TOOL, "Scanning WindowContainer DSL definitions for PICO OS 6.3.4")
        appendLog("agent-refactor", LogLevel.STDOUT, "Verified Shared Space Planar containers: agent_hub, agent_detail")

        appendLog("agent-deploy", LogLevel.INFO, "Prepared 2 pending schema migrations (v3 -> v4)")
        appendLog("agent-deploy", LogLevel.STDOUT, "Dry-run succeeded with 0 destructive column drops")
        appendLog("agent-deploy", LogLevel.WARN, "Approval required before executing: cargo run --bin herdr-core -- migrate --apply --backup")

        appendLog("agent-tests", LogLevel.TOOL, "cargo test --workspace --test ssh_handshake")
        appendLog("agent-tests", LogLevel.STDOUT, "running 3 tests: test_key_auth ... ok, test_channel_open ... ok")
        appendLog("agent-tests", LogLevel.ERROR, "test_keepalive_reconnect FAILED: TimeoutException after 5000ms")

        appendLog("agent-docs", LogLevel.INFO, "Completed README architecture check (0 broken links)")
        appendLog("agent-docs", LogLevel.INFO, "Idle. Send a prompt to assign a new task.")
    }
}
