package com.spatialagents.app.backend

import com.spatialagents.app.spatial.NeuralChoreographyController
import com.spatialagents.app.spatial.RgbColor
import com.spatialagents.app.spatial.SwarmOrbitStateController
import com.spatialagents.app.ssh.HostProfile
import com.spatialagents.app.ssh.SshClient
import com.spatialagents.app.ssh.SshClientFactory
import com.spatialagents.app.ssh.SshLineListener
import com.spatialagents.app.ssh.SshPtyListener
import com.spatialagents.app.ssh.SshStreamHandle
import com.spatialagents.app.terminal.TerminalKey
import org.json.JSONArray
import org.json.JSONObject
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Live SSH [AgentBackend] talking to `herdr-core` (`hc`) on a remote Linux host.
 *
 * Uses a single persistent multiplexed `russh` session to:
 * 1. Resolve `herdr-core` (`command -v herdr-core || $HOME/.local/bin/herdr-core`).
 * 2. Refresh terminals via `herdr-core ls --json` + `herdr-core events --json` stream.
 * 3. Read terminal output on demand via `herdr-core read <id> --lines 120 --json`.
 * 4. Control agents via `send`, `keys`, and `interrupt`.
 */
class HerdrCoreBackend(
    private val profile: HostProfile,
    private val sshFactory: SshClientFactory,
    private val onFingerprintObserved: (String) -> Unit = {},
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val pollIntervalMs: Long = 4_000L,
    private val autoConnect: Boolean = true,
) : AgentBackend {

    companion object {
        private const val RESOLVE_CMD =
            "sh -lc 'if command -v herdr-core >/dev/null 2>&1; then command -v herdr-core; " +
                "elif command -v hc >/dev/null 2>&1; then command -v hc; " +
                "elif [ -x \"\$HOME/.local/bin/herdr-core\" ]; then echo \"\$HOME/.local/bin/herdr-core\"; " +
                "else exit 127; fi'"

        private const val RESOLVE_HERDR_APP_CMD =
            "sh -lc 'if command -v herdr-app >/dev/null 2>&1; then command -v herdr-app; " +
                "elif [ -x \"\$HOME/.local/bin/herdr-app\" ]; then echo \"\$HOME/.local/bin/herdr-app\"; " +
                "else exit 127; fi'"

        private const val RESOLVE_HOME_CMD =
            "sh -lc 'cd \"\$HOME\" 2>/dev/null && pwd -P || printf \"%s\\n\" \"\$HOME\"'"
    }

    private val _connectionState = MutableStateFlow(
        BackendConnectionState(
            mode = BackendMode.HERDR_CORE,
            connected = false,
            hostLabel = profile.displayLabel(),
            statusMessage = "Connecting to ${profile.endpointSummary()}...",
        )
    )
    override val connectionState: StateFlow<BackendConnectionState> = _connectionState.asStateFlow()

    private val _agents = MutableStateFlow<List<AgentSession>>(emptyList())
    override val agents: StateFlow<List<AgentSession>> = _agents.asStateFlow()

    private val logFlows = ConcurrentHashMap<String, MutableStateFlow<List<AgentLogEntry>>>()
    private val labelsCache = ConcurrentHashMap<String, TerminalLabels>()
    private val surfaceRetryAtMs = ConcurrentHashMap<String, Long>()
    private val refreshMutex = Mutex()
    private val paneOpMutex = Mutex()

    @Volatile
    private var lastHerdrAppReachable: Boolean = false

    @Volatile
    private var orchestratorLaunchArgs: List<String> = listOf("agy")

    @Volatile
    private var sshClient: SshClient? = null

    @Volatile
    private var herdrBin: String? = null

    @Volatile
    internal var herdrAppBin: String? = null

    @Volatile
    internal var remoteHomeDir: String? = null

    @Volatile
    private var eventsStream: SshStreamHandle? = null

    private var lifecycleJob: Job? = null

    init {
        if (autoConnect) {
            lifecycleJob = scope.launch { connectAndLoop() }
        }
    }

    internal suspend fun connectNow(): Result<Unit> {
        _connectionState.value = BackendConnectionState(
            mode = BackendMode.HERDR_CORE,
            connected = false,
            hostLabel = profile.displayLabel(),
            statusMessage = "Connecting via SSH to ${profile.endpointSummary()}...",
        )

        val client = sshFactory.connect(profile).getOrElse { err ->
            _connectionState.value = BackendConnectionState(
                mode = BackendMode.HERDR_CORE,
                connected = false,
                hostLabel = profile.displayLabel(),
                statusMessage = "SSH error: ${err.message ?: "connection failed"}",
            )
            return Result.failure(err)
        }

        sshClient = client
        client.hostFingerprint?.let { fp -> onFingerprintObserved(fp) }

        val resolveRes = client.exec(RESOLVE_CMD, timeoutMs = 8_000L).getOrElse { err ->
            _connectionState.value = BackendConnectionState(
                mode = BackendMode.HERDR_CORE,
                connected = false,
                hostLabel = profile.displayLabel(),
                statusMessage = "Failed to locate herdr-core: ${err.message}",
            )
            return Result.failure(err)
        }

        val resolvedBin = resolveRes.stdout.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
        if (resolveRes.exitCode != 0 || resolvedBin.isNullOrEmpty()) {
            val err = IllegalStateException(
                "herdr-core not found on ${profile.host} (checked PATH and ~/.local/bin/herdr-core)"
            )
            _connectionState.value = BackendConnectionState(
                mode = BackendMode.HERDR_CORE,
                connected = false,
                hostLabel = profile.displayLabel(),
                statusMessage = err.message ?: "herdr-core not found",
            )
            return Result.failure(err)
        }

        herdrBin = resolvedBin

        // Best-effort resolve herdr-app binary, remote $HOME, and initial live panes BEFORE
        // marking connected=true so UI effects immediately see resolved paths & existing panes.
        runCatching {
            val appRes = client.exec(RESOLVE_HERDR_APP_CMD, timeoutMs = 5_000L).getOrNull()
            val candidate = appRes?.takeIf { it.exitCode == 0 }
                ?.stdout?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
            herdrAppBin = candidate?.takeIf { it.startsWith("/") || it.contains("herdr-app") }
        }
        runCatching {
            val homeRes = client.exec(RESOLVE_HOME_CMD, timeoutMs = 5_000L).getOrNull()
            val candidate = homeRes?.takeIf { it.exitCode == 0 }
                ?.stdout?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
            remoteHomeDir = candidate?.takeIf { it.startsWith("/") }
        }

        refreshAgents()

        _connectionState.value = BackendConnectionState(
            mode = BackendMode.HERDR_CORE,
            connected = true,
            hostLabel = profile.displayLabel(),
            statusMessage = "Connected to ${profile.endpointSummary()} ($resolvedBin)",
        )

        startEventsStream(client, resolvedBin)
        return Result.success(Unit)
    }

    private suspend fun connectAndLoop() {
        val connected = connectNow()
        if (connected.isFailure) return

        while (scope.isActive && sshClient != null) {
            delay(pollIntervalMs)
            refreshAgents()
            reconcileUnsurfacedBotPanes()
            for (agentId in logFlows.keys) {
                refreshLogs(agentId)
            }
        }
    }

    private fun startEventsStream(client: SshClient, bin: String) {
        eventsStream?.stop()
        val cmd = "${HerdrCoreParser.shellQuote(bin)} events --json"
        eventsStream = client.startStream(
            command = cmd,
            listener = object : SshLineListener {
                override fun onLine(line: String) {
                    if (line.isBlank()) return
                    scope.launch {
                        refreshAgents()
                        for (agentId in logFlows.keys) {
                            refreshLogs(agentId)
                        }
                    }
                }

                override fun onClosed(error: String?) {
                    if (error != null && sshClient != null) {
                        _connectionState.update {
                            it.copy(statusMessage = "Events stream closed; polling (${error})")
                        }
                    }
                }
            },
        )
    }

    internal suspend fun refreshAgents(): Result<List<AgentSession>> = refreshMutex.withLock {
        val client = sshClient
            ?: return Result.failure(IllegalStateException("Not connected"))
        val bin = herdrBin
            ?: return Result.failure(IllegalStateException("herdr-core path not resolved"))

        val cmd = "${HerdrCoreParser.shellQuote(bin)} ls --json"
        val res = client.exec(cmd, timeoutMs = 8_000L).getOrElse { err ->
            _connectionState.update {
                it.copy(connected = false, statusMessage = "SSH ls failed: ${err.message}")
            }
            return Result.failure(err)
        }
        if (res.exitCode != 0) {
            val err = IllegalStateException(
                "herdr-core ls failed (${res.exitCode}): ${res.stderr.ifBlank { res.stdout }}"
            )
            _connectionState.update {
                it.copy(statusMessage = err.message ?: "herdr-core ls failed")
            }
            return Result.failure(err)
        }

        return runCatching {
            val parsed = HerdrCoreParser.parseListJson(res.stdout)
            val liveIds = parsed.map { it.id }.toSet()
            labelsCache.keys.retainAll(liveIds)
            surfaceRetryAtMs.keys.retainAll(liveIds)

            val enriched = parsed.map { session ->
                val cached = labelsCache[session.id]
                if (cached == null) {
                    session
                } else {
                    session.copy(
                        botName = session.botName ?: cached.bot,
                        roleId = session.roleId ?: cached.role,
                        role = cached.role?.takeIf { it.isNotBlank() } ?: session.role,
                        provider = session.provider ?: cached.provider,
                        model = cached.model?.takeIf { it.isNotBlank() } ?: session.model,
                    )
                }
            }

            val previousById = _agents.value.associateBy { it.id }
            _agents.value = enriched
            emitReactiveNeuralPulses(previousById, enriched)
            _connectionState.update {
                it.copy(
                    connected = true,
                    statusMessage = "Connected to ${profile.endpointSummary()} (${enriched.size} live terminals)",
                )
            }
            enriched
        }
    }

    /**
     * Drives real-time 3D neural wire pulses from live SSH agent state & task transitions so
     * the 3D Swarm Constellation reacts organically to remote coding activity.
     */
    private fun emitReactiveNeuralPulses(
        previousById: Map<String, AgentSession>,
        current: List<AgentSession>,
    ) {
        if (previousById.isEmpty()) return
        val slots = SwarmOrbitStateController.snapshot.value.slots
        for (agent in current) {
            val prev = previousById[agent.id] ?: continue
            val slotIdx = slots.indexOfFirst { it?.boundAgentId == agent.id }
            val targetSlot = if (slotIdx >= 0) slotIdx else continue

            when {
                prev.status != AgentStatus.NEEDS_APPROVAL && agent.status == AgentStatus.NEEDS_APPROVAL -> {
                    NeuralChoreographyController.firePulse(
                        fromSlot = targetSlot,
                        toSlot = -1,
                        routeLabel = "⚠ ${agent.name} ──⚡──▶ You",
                        message = (agent.pendingApproval?.summary ?: agent.currentTask).take(48),
                        accentRgb = RgbColor(1.0f, 0.68f, 0.12f),
                        accentHex = 0xFFB45309L,
                    )
                }
                prev.status != AgentStatus.ERROR && agent.status == AgentStatus.ERROR -> {
                    NeuralChoreographyController.firePulse(
                        fromSlot = targetSlot,
                        toSlot = -1,
                        routeLabel = "✕ ${agent.name} ──⚡──▶ Error",
                        message = (agent.lastError ?: agent.currentTask).take(48),
                        accentRgb = RgbColor(0.96f, 0.28f, 0.28f),
                        accentHex = 0xFFDC2626L,
                    )
                }
                prev.status == AgentStatus.RUNNING && agent.status == AgentStatus.IDLE -> {
                    NeuralChoreographyController.firePulse(
                        fromSlot = targetSlot,
                        toSlot = -1,
                        routeLabel = "${agent.name} ──✓──▶ Orchestrator",
                        message = agent.currentTask.take(48),
                        accentRgb = RgbColor(0.10f, 0.94f, 0.52f),
                        accentHex = 0xFF16A34AL,
                    )
                }
                agent.status == AgentStatus.RUNNING &&
                    (prev.status != AgentStatus.RUNNING || prev.currentTask != agent.currentTask) -> {
                    NeuralChoreographyController.firePulse(
                        fromSlot = -1,
                        toSlot = targetSlot,
                        routeLabel = "Orchestrator ──⚡──▶ ${agent.name}",
                        message = agent.currentTask.take(48),
                        accentRgb = RgbColor(0.10f, 0.94f, 0.52f),
                        accentHex = 0xFF16A34AL,
                    )
                }
            }
        }
    }

    override suspend fun readWorkspaceDiff(workspacePath: String): Result<WorkspaceDiffSnapshot> {
        val client = sshClient
            ?: return Result.failure(IllegalStateException("SSH session is not connected"))
        val norm = TeamOrbitHelper.normalizePath(workspacePath.ifBlank { "~" })
        val resolved = resolveWorkspaceFolder(norm)
        val script = """
            TARGET="${'$'}1"
            case "${'$'}TARGET" in
                "~") TARGET="${'$'}HOME" ;;
                "~/"*) TARGET="${'$'}HOME/${'$'}{TARGET#~/}" ;;
            esac
            cd "${'$'}TARGET" 2>/dev/null || exit 2
            if ! git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
                printf '__BRANCH__\n\n__STATUS__\n__DIFF__\n'
                exit 0
            fi
            printf '__BRANCH__\n'
            git rev-parse --abbrev-ref HEAD 2>/dev/null || true
            printf '__STATUS__\n'
            git status --porcelain=v1 2>/dev/null || true
            printf '__DIFF__\n'
            git diff --unified=3 --no-color 2>/dev/null | head -n 600 || true
        """.trimIndent()
        val cmd = "sh -lc ${HerdrCoreParser.shellQuote(script)} read_diff ${HerdrCoreParser.shellQuote(resolved)}"
        val res = client.exec(cmd, timeoutMs = 10_000L).getOrElse { return Result.failure(it) }
        if (res.exitCode != 0) {
            return Result.failure(IllegalStateException("git diff failed (${res.exitCode}): ${res.stderr}"))
        }
        val stdout = res.stdout
        val branchSection = stdout.substringAfter("__BRANCH__\n", "")
            .substringBefore("__STATUS__\n", "")
            .trim()
        val statusSection = stdout.substringAfter("__STATUS__\n", "")
            .substringBefore("__DIFF__\n", "")
        val diffSection = stdout.substringAfter("__DIFF__\n", "")
        return Result.success(
            GitDiffParser.parse(
                workspacePath = norm,
                branch = branchSection,
                porcelainStatus = statusSection,
                unifiedDiff = diffSection,
            )
        )
    }

    internal suspend fun refreshLogs(agentId: String): Result<List<AgentLogEntry>> {
        val client = sshClient
            ?: return Result.failure(IllegalStateException("Not connected"))
        val bin = herdrBin
            ?: return Result.failure(IllegalStateException("herdr-core path not resolved"))

        val cmd = "${HerdrCoreParser.shellQuote(bin)} read ${HerdrCoreParser.shellQuote(agentId)} --lines 120 --json"
        val res = client.exec(cmd, timeoutMs = 8_000L).getOrElse { return Result.failure(it) }
        if (res.exitCode != 0) {
            return Result.failure(IllegalStateException("herdr-core read failed: ${res.stderr}"))
        }
        val entries = HerdrCoreParser.parseReadOutput(res.stdout)
        logFlows.computeIfAbsent(agentId) { MutableStateFlow(emptyList()) }.value = entries
        return Result.success(entries)
    }

    override fun observeLogs(agentId: String): StateFlow<List<AgentLogEntry>> {
        val flow = logFlows.computeIfAbsent(agentId) { MutableStateFlow(emptyList()) }
        if (sshClient != null && herdrBin != null) {
            scope.launch { refreshLogs(agentId) }
        }
        return flow.asStateFlow()
    }

    override fun attachTerminal(
        agentId: String,
        cols: Int,
        rows: Int,
        onData: (ByteArray) -> Unit,
        onClosed: (String?) -> Unit,
    ): TerminalAttachment? {
        val client = sshClient ?: return null
        val bin = herdrBin ?: return null
        val cmd = "${HerdrCoreParser.shellQuote(bin)} attach --history 500 ${HerdrCoreParser.shellQuote(agentId)}"
        val pty = client.startPty(
            command = cmd,
            cols = cols,
            rows = rows,
            listener = object : SshPtyListener {
                override fun onData(data: ByteArray) = onData(data)
                override fun onClosed(error: String?) = onClosed(error)
            },
        ) ?: return null

        return object : TerminalAttachment {
            override fun writeText(text: String): Boolean =
                pty.write(text.toByteArray(Charsets.UTF_8))

            override fun sendKey(key: TerminalKey): Boolean =
                pty.write(key.sequence.toByteArray(Charsets.UTF_8))

            override fun resize(cols: Int, rows: Int): Boolean =
                pty.resize(cols, rows)

            override fun close() {
                pty.stop()
            }
        }
    }

    override suspend fun readFullHistory(agentId: String, lines: Int): Result<String> {
        val client = sshClient
            ?: return Result.failure(IllegalStateException("SSH session is not connected"))
        val bin = herdrBin
            ?: return Result.failure(IllegalStateException("herdr-core path not resolved"))

        val safeLines = lines.coerceIn(50, 2000)
        val cmd = "${HerdrCoreParser.shellQuote(bin)} read ${HerdrCoreParser.shellQuote(agentId)} --lines $safeLines --json"
        val res = client.exec(cmd, timeoutMs = 12_000L).getOrElse { return Result.failure(it) }
        if (res.exitCode != 0) {
            return Result.failure(IllegalStateException("herdr-core read failed: ${res.stderr}"))
        }
        val trimmed = res.stdout.trim()
        val text = if (trimmed.startsWith("{")) {
            runCatching { JSONObject(trimmed).optString("text", res.stdout) }.getOrDefault(res.stdout)
        } else {
            res.stdout
        }
        return Result.success(text)
    }

    override suspend fun listFolders(
        path: String?,
        includeHidden: Boolean,
    ): Result<RemoteFolderListing> {
        val client = sshClient
            ?: return Result.failure(IllegalStateException("Not connected via SSH"))

        val targetArg = path?.trim().orEmpty()
        val hiddenFlag = if (includeHidden) "1" else "0"
        val script = """
            HOME_DIR="${'$'}(cd "${'$'}HOME" 2>/dev/null && pwd -P)"
            [ -n "${'$'}HOME_DIR" ] || HOME_DIR="${'$'}HOME"
            TARGET="${'$'}1"
            if [ -z "${'$'}TARGET" ] || [ "${'$'}TARGET" = "~" ]; then
                TARGET="${'$'}HOME_DIR"
            else
                case "${'$'}TARGET" in
                    "~/"*) TARGET="${'$'}HOME_DIR/${'$'}{TARGET#~/}" ;;
                esac
            fi
            cd "${'$'}TARGET" 2>/dev/null || exit 2
            PWD_DIR="${'$'}(pwd -P)"
            printf 'HOME\t%s\nPWD\t%s\n' "${'$'}HOME_DIR" "${'$'}PWD_DIR"
            for d in "${'$'}PWD_DIR"/*/; do
                [ -d "${'$'}d" ] || continue
                base="${'$'}{d%/}"
                base="${'$'}{base##*/}"
                [ "${'$'}base" = "." ] || [ "${'$'}base" = ".." ] && continue
                if [ -e "${'$'}{d}.git" ]; then git=1; else git=0; fi
                printf 'DIR\t%s\t%s\n' "${'$'}base" "${'$'}git"
            done
            if [ "${'$'}2" = "1" ]; then
                for d in "${'$'}PWD_DIR"/.[!.]*/ "${'$'}PWD_DIR"/..?*/; do
                    [ -d "${'$'}d" ] || continue
                    base="${'$'}{d%/}"
                    base="${'$'}{base##*/}"
                    [ "${'$'}base" = "." ] || [ "${'$'}base" = ".." ] && continue
                    if [ -e "${'$'}{d}.git" ]; then git=1; else git=0; fi
                    printf 'DIR\t%s\t%s\n' "${'$'}base" "${'$'}git"
                done
            fi
        """.trimIndent()

        val cmd = "sh -lc ${HerdrCoreParser.shellQuote(script)} list_folders ${HerdrCoreParser.shellQuote(targetArg)} $hiddenFlag"
        val res = client.exec(cmd, timeoutMs = 10_000L).getOrElse { return Result.failure(it) }
        if (res.exitCode != 0) {
            val detail = res.stderr.trim().ifBlank {
                if (res.exitCode == 2) "Folder not found or inaccessible" else "Exit code ${res.exitCode}"
            }
            return Result.failure(IllegalStateException("Unable to list folders: $detail"))
        }
        return runCatching { HerdrCoreParser.parseFolderListing(res.stdout) }
    }

    override suspend fun listModels(runtime: AgentRuntimeOption): Result<List<RuntimeModelOption>> {
        if (runtime == AgentRuntimeOption.AGY) {
            val client = sshClient
            if (client != null) {
                val res = client.exec("sh -lc 'agy models 2>/dev/null'", timeoutMs = 8_000L).getOrNull()
                if (res != null && res.exitCode == 0) {
                    val parsed = HerdrCoreParser.parseAgyModels(res.stdout)
                    if (parsed.isNotEmpty()) {
                        return Result.success(parsed)
                    }
                }
            }
        }
        return Result.success(ModelProviderCatalog.curatedModels(runtime))
    }

    private suspend fun spawnSlotPane(
        client: SshClient,
        bin: String,
        normPath: String,
        slot: OrbitSlotAssignment,
        uniqueName: String,
        botDisplayName: String,
        teamId: String? = null,
    ): Result<String> {
        val cwdExpr = if (normPath.startsWith("~/")) {
            "\"\$HOME/${normPath.removePrefix("~/")}\""
        } else if (normPath == "~") {
            "\"\$HOME\""
        } else {
            HerdrCoreParser.shellQuote(normPath)
        }
        val cleanProvider = slot.provider?.trim()?.takeIf { it.isNotEmpty() && !it.equals("auto", ignoreCase = true) }
        val cleanModel = slot.model?.trim()?.takeIf { it.isNotEmpty() }
        val launchArgs = TeamOrbitHelper.buildRuntimeLaunchArgs(slot.runtime, cleanProvider, cleanModel)
        val cmd = buildString {
            append("sh -lc ")
            val inner = buildString {
                append(HerdrCoreParser.shellQuote(bin))
                append(" run --bg --keep --json")
                append(" --cwd ").append(cwdExpr)
                append(" --name ").append(HerdrCoreParser.shellQuote(uniqueName))
                append(" --label ").append(HerdrCoreParser.shellQuote("bot=$botDisplayName"))
                append(" --label ").append(HerdrCoreParser.shellQuote("role=${slot.role.id}"))
                if (teamId != null) {
                    append(" --label ").append(HerdrCoreParser.shellQuote("team=$teamId"))
                }
                if (cleanProvider != null) {
                    append(" --label ").append(HerdrCoreParser.shellQuote("provider=$cleanProvider"))
                }
                if (cleanModel != null) {
                    append(" --label ").append(HerdrCoreParser.shellQuote("model=$cleanModel"))
                }
                append(" ")
                append(launchArgs.joinToString(" ") { HerdrCoreParser.shellQuote(it) })
            }
            append(HerdrCoreParser.shellQuote(inner))
        }

        val res = client.exec(cmd, timeoutMs = 12_000L).getOrElse { return Result.failure(it) }
        if (res.exitCode != 0) {
            return Result.failure(
                IllegalStateException(
                    "Failed to launch $botDisplayName (${slot.runtime.cliName}): " +
                        res.stderr.ifBlank { res.stdout }
                )
            )
        }
        val address = runCatching {
            val obj = JSONObject(res.stdout.trim())
            obj.optString("address", "").ifBlank {
                obj.optJSONObject("terminal")?.optString("address", "").orEmpty()
            }
        }.getOrDefault("").ifBlank { uniqueName }
        return Result.success(address)
    }

    private fun resolveWorkspaceFolder(rawPath: String): String {
        val norm = TeamOrbitHelper.normalizePath(rawPath.ifBlank { "~" })
        val home = remoteHomeDir?.let { TeamOrbitHelper.normalizePath(it) }?.takeIf { it.startsWith("/") }
        return TeamOrbitHelper.normalizePath(
            when {
                norm == "~" && home != null -> home
                norm.startsWith("~/") && home != null ->
                    "$home/${norm.removePrefix("~/")}"
                else -> norm
            }
        )
    }

    private suspend fun surfacePaneInHerdrApp(
        client: SshClient,
        address: String,
        normWorkspacePath: String,
        paneName: String,
    ) {
        val appBin = herdrAppBin?.takeIf { it.isNotBlank() } ?: return
        val quotedBin = HerdrCoreParser.shellQuote(appBin)
        runCatching {
            val lsRes = client.exec("sh -lc ${HerdrCoreParser.shellQuote("$quotedBin ls")}", timeoutMs = 5_000L)
                .getOrNull() ?: return
            if (lsRes.exitCode != 0) return

            val spaces = HerdrCoreParser.parseHerdrAppSpaces(lsRes.stdout)
            if (spaces.any { address in it.terminalAddresses }) {
                return
            }

            val resolvedFolder = resolveWorkspaceFolder(normWorkspacePath)

            val matchingSpace = spaces.firstOrNull { space ->
                space.machine.isNullOrBlank() &&
                    space.folder.isNotBlank() &&
                    TeamOrbitHelper.normalizePath(space.folder) == resolvedFolder
            }

            if (matchingSpace != null) {
                if (!matchingSpace.active) {
                    val selectInner = "$quotedBin do space.select --id ${HerdrCoreParser.shellQuote(matchingSpace.id)}"
                    client.exec("sh -lc ${HerdrCoreParser.shellQuote(selectInner)}", timeoutMs = 5_000L)
                    waitForHerdrAppSpaceReady(client, quotedBin, resolvedFolder)
                }
            } else if (resolvedFolder.isNotBlank() && !resolvedFolder.startsWith("~")) {
                val spaceName = TeamOrbitHelper.projectNameFromPath(resolvedFolder)
                val argvJson = JSONArray(orchestratorLaunchArgs).toString()
                val newSpaceInner = "$quotedBin do space.new " +
                    "--name ${HerdrCoreParser.shellQuote(spaceName)} " +
                    "--folder ${HerdrCoreParser.shellQuote(resolvedFolder)} " +
                    "--tab orchestrator " +
                    "--argv ${HerdrCoreParser.shellQuote(argvJson)}"
                client.exec("sh -lc ${HerdrCoreParser.shellQuote(newSpaceInner)}", timeoutMs = 5_000L)
                waitForHerdrAppSpaceReady(client, quotedBin, resolvedFolder)
            }

            val keepInner = "$quotedBin do terminal.keep --terminal ${HerdrCoreParser.shellQuote(address)} --place tab"
            val keepRes = client.exec("sh -lc ${HerdrCoreParser.shellQuote(keepInner)}", timeoutMs = 5_000L)
                .getOrNull()
            if (keepRes != null && keepRes.exitCode == 0) {
                lastHerdrAppReachable = true
                val paneId = HerdrCoreParser.parseHerdrAppKeepPaneId(keepRes.stdout)
                if (paneId != null) {
                    delay(150L)
                    val renameInner = "$quotedBin do pane.rename " +
                        "--pane ${HerdrCoreParser.shellQuote(paneId)} " +
                        "--name ${HerdrCoreParser.shellQuote(paneName)}"
                    client.exec("sh -lc ${HerdrCoreParser.shellQuote(renameInner)}", timeoutMs = 5_000L)
                }
            }
        }
    }

    /**
     * Polls `herdr-app ls` briefly after `space.new` / `space.select` so async UI space creation
     * finishes before `terminal.keep` runs (preventing dropped tabs on cold space creation).
     */
    private suspend fun waitForHerdrAppSpaceReady(
        client: SshClient,
        quotedBin: String,
        resolvedFolder: String,
    ) {
        repeat(6) { attempt ->
            delay(150L)
            val checkRes = client.exec("sh -lc ${HerdrCoreParser.shellQuote("$quotedBin ls")}", timeoutMs = 4_000L)
                .getOrNull() ?: return
            if (checkRes.exitCode != 0) return
            val spaces = HerdrCoreParser.parseHerdrAppSpaces(checkRes.stdout)
            val ready = spaces.any { space ->
                space.machine.isNullOrBlank() &&
                    space.active &&
                    space.folder.isNotBlank() &&
                    TeamOrbitHelper.normalizePath(space.folder) == resolvedFolder
            }
            if (ready || attempt == 5) return
        }
    }

    /**
     * Best-effort reconciler: if any live Spatial Agents bot pane in `herdr-core` is missing a
     * `herdr-app` pane (for example, spawned while `herdr-app` was closed or during a cold
     * `space.new`), automatically surfaces it into `herdr-app` once `herdr-app` is open.
     */
    internal suspend fun reconcileUnsurfacedBotPanes(nowMs: Long = System.currentTimeMillis()): Int {
        val client = sshClient ?: return 0
        val appBin = herdrAppBin?.takeIf { it.isNotBlank() } ?: return 0
        val unsurfaced = _agents.value.filter { agent ->
            val isBot = !agent.botName.isNullOrBlank() ||
                com.spatialagents.app.spatial.BotStyleCatalog.optionForPaneName(agent.name) != null
            val isOrch = isOrchestratorAgent(agent)
            // When `herdr-core ls --json` has no `where` field, `branch` falls back to `agent.id`
            val missingWhere = agent.branch == agent.id || agent.branch.isBlank()
            (isBot || isOrch) && missingWhere
        }
        if (unsurfaced.isEmpty()) return 0

        val quotedAppBin = HerdrCoreParser.shellQuote(appBin)
        var surfacedCount = 0
        paneOpMutex.withLock {
            val lsRes = runCatching {
                client.exec("sh -lc ${HerdrCoreParser.shellQuote("$quotedAppBin ls")}", timeoutMs = 4_000L)
                    .getOrNull()
            }.getOrNull()
            if (lsRes == null || lsRes.exitCode != 0) {
                lastHerdrAppReachable = false
                return@withLock
            }
            if (!lastHerdrAppReachable) {
                // herdr-app just became reachable — retry all unsurfaced bot panes immediately
                surfaceRetryAtMs.clear()
                lastHerdrAppReachable = true
            }
            val spaces = HerdrCoreParser.parseHerdrAppSpaces(lsRes.stdout)
            val attachedAddrs = spaces.flatMapTo(mutableSetOf()) { it.terminalAddresses }
            for (agent in unsurfaced) {
                if (agent.id in attachedAddrs) continue
                val nextAllowed = surfaceRetryAtMs[agent.id] ?: 0L
                if (nowMs < nextAllowed) continue
                surfaceRetryAtMs[agent.id] = nowMs + 6_000L
                surfacePaneInHerdrApp(client, agent.id, agent.workspace, agent.name)
                surfacedCount++
            }
        }
        if (surfacedCount > 0) {
            delay(180L)
            refreshAgents()
        }
        return surfacedCount
    }

    override suspend fun ensureOrchestratorPane(
        workspacePath: String,
        runtime: AgentRuntimeOption,
        provider: String?,
        model: String?,
        botDisplayName: String,
    ): Result<AgentSession> = paneOpMutex.withLock {
        val client = sshClient
            ?: return@withLock Result.failure(IllegalStateException("SSH session is not connected"))
        val bin = herdrBin
            ?: return@withLock Result.failure(IllegalStateException("herdr-core path is not resolved"))

        val argv = TeamOrbitHelper.buildRuntimeLaunchArgs(runtime, provider, model)
        orchestratorLaunchArgs = argv

        val normPath = TeamOrbitHelper.normalizePath(workspacePath.ifBlank { "~" })
        val resolvedFolder = resolveWorkspaceFolder(normPath)
        val liveAgents = _agents.value
        val cleanProvider = provider?.trim()?.takeIf { it.isNotEmpty() && !it.equals("auto", ignoreCase = true) }
        val cleanModel = model?.trim()?.takeIf { it.isNotEmpty() }

        // 1. Reuse existing live orchestrator pane in the same workspace
        liveAgents.firstOrNull { agent ->
            resolveWorkspaceFolder(agent.workspace) == resolvedFolder && isOrchestratorAgent(agent)
        }?.let { existing ->
            surfacePaneInHerdrApp(client, existing.id, normPath, "orchestrator")
            return@withLock Result.success(existing)
        }

        // 2. Inspect herdr-app spaces:
        //    - If NO space exists for this folder yet, create it directly with
        //      `--tab orchestrator --argv <argvJson>` so Tab 1 IS the orchestrator (zero bare bash).
        //    - If the space ALREADY exists with ONLY an untouched default idle `>_ bash` tab,
        //      record that tab ID so we can replace it once `orchestrator` is surfaced.
        val appBin = herdrAppBin?.takeIf { it.isNotBlank() }
        var idleDefaultBashTabId: String? = null
        if (appBin != null && resolvedFolder.isNotBlank() && !resolvedFolder.startsWith("~")) {
            val quotedAppBin = HerdrCoreParser.shellQuote(appBin)
            val lsRes = runCatching {
                client.exec("sh -lc ${HerdrCoreParser.shellQuote("$quotedAppBin ls")}", timeoutMs = 5_000L).getOrNull()
            }.getOrNull()
            if (lsRes != null && lsRes.exitCode == 0) {
                val spaces = HerdrCoreParser.parseHerdrAppSpaces(lsRes.stdout)
                val matchingSpace = spaces.firstOrNull { space ->
                    space.machine.isNullOrBlank() &&
                        space.folder.isNotBlank() &&
                        TeamOrbitHelper.normalizePath(space.folder) == resolvedFolder
                }
                if (matchingSpace == null) {
                    val spaceName = TeamOrbitHelper.projectNameFromPath(resolvedFolder)
                    val argvJson = JSONArray(argv).toString()
                    val newSpaceInner = "$quotedAppBin do space.new " +
                        "--name ${HerdrCoreParser.shellQuote(spaceName)} " +
                        "--folder ${HerdrCoreParser.shellQuote(resolvedFolder)} " +
                        "--tab orchestrator " +
                        "--argv ${HerdrCoreParser.shellQuote(argvJson)}"
                    val newRes = runCatching {
                        client.exec("sh -lc ${HerdrCoreParser.shellQuote(newSpaceInner)}", timeoutMs = 6_000L).getOrNull()
                    }.getOrNull()
                    if (newRes != null && newRes.exitCode == 0) {
                        waitForHerdrAppSpaceReady(client, quotedAppBin, resolvedFolder)
                        val refreshedSpaces = runCatching {
                            client.exec("sh -lc ${HerdrCoreParser.shellQuote("$quotedAppBin ls")}", timeoutMs = 4_000L)
                                .getOrNull()?.takeIf { it.exitCode == 0 }
                                ?.let { HerdrCoreParser.parseHerdrAppSpaces(it.stdout) }
                        }.getOrNull().orEmpty()
                        val createdSpace = refreshedSpaces.firstOrNull { space ->
                            space.machine.isNullOrBlank() &&
                                space.folder.isNotBlank() &&
                                TeamOrbitHelper.normalizePath(space.folder) == resolvedFolder
                        }
                        val createdAddr = createdSpace?.terminalAddresses?.firstOrNull()
                        if (createdAddr != null) {
                            labelsCache[createdAddr] = TerminalLabels(
                                bot = botDisplayName,
                                role = "orchestrator",
                                provider = cleanProvider,
                                model = cleanModel,
                            )
                            // Best-effort tag & rename so reconnects always recognize it as `orchestrator`
                            runCatching {
                                val labelParts = buildList {
                                    add("bot=$botDisplayName")
                                    add("role=orchestrator")
                                    if (cleanProvider != null) add("provider=$cleanProvider")
                                    if (cleanModel != null) add("model=$cleanModel")
                                }
                                val labelInner = "${HerdrCoreParser.shellQuote(bin)} label " +
                                    "${HerdrCoreParser.shellQuote(createdAddr)} " +
                                    labelParts.joinToString(" ") { HerdrCoreParser.shellQuote(it) }
                                client.exec("sh -lc ${HerdrCoreParser.shellQuote(labelInner)}", timeoutMs = 4_000L)
                            }
                            createdSpace.terminalToPaneId[createdAddr]?.let { createdPaneId ->
                                runCatching {
                                    val renameInner = "$quotedAppBin do pane.rename " +
                                        "--pane ${HerdrCoreParser.shellQuote(createdPaneId)} " +
                                        "--name orchestrator"
                                    client.exec("sh -lc ${HerdrCoreParser.shellQuote(renameInner)}", timeoutMs = 4_000L)
                                }
                            }
                            val refreshed = refreshAgents().getOrDefault(_agents.value)
                            val matched = refreshed.firstOrNull { it.id == createdAddr }
                                ?: AgentSession(
                                    id = createdAddr,
                                    name = "orchestrator",
                                    role = "orchestrator",
                                    workspace = resolvedFolder,
                                    branch = "$spaceName / orchestrator",
                                    model = cleanModel ?: runtime.cliName,
                                    status = AgentStatus.RUNNING,
                                    currentTask = "$botDisplayName (Orchestrator)",
                                    updatedAtMs = System.currentTimeMillis(),
                                    botName = botDisplayName,
                                    roleId = "orchestrator",
                                    provider = cleanProvider,
                                )
                            return@withLock Result.success(matched)
                        }
                    }
                } else if (matchingSpace.tabs.size == 1) {
                    val soleTab = matchingSpace.tabs.first()
                    val soleAddr = soleTab.terminalAddresses.singleOrNull()
                    val soleAgent = soleAddr?.let { addr -> liveAgents.firstOrNull { it.id == addr } }
                    val isIdleBashShell = soleTab.isUnnamedIdleShell &&
                        (soleAgent == null ||
                            (soleAgent.name.equals("bash", ignoreCase = true) &&
                                soleAgent.status == AgentStatus.IDLE &&
                                soleAgent.botName.isNullOrBlank()))
                    if (isIdleBashShell) {
                        idleDefaultBashTabId = soleTab.id
                    }
                }
            }
        }

        // 3. Space already exists (or herdr-app is closed): spawn orchestrator in herdr-core and surface it
        val cwdExpr = when {
            normPath == "~" -> "\"\$HOME\""
            normPath.startsWith("~/") -> "\"\$HOME\"/${HerdrCoreParser.shellQuote(normPath.removePrefix("~/"))}"
            else -> HerdrCoreParser.shellQuote(normPath)
        }
        val innerCmd = buildString {
            append(HerdrCoreParser.shellQuote(bin))
            append(" run --bg --keep --json --cwd ")
            append(cwdExpr)
            append(" --name ")
            append(HerdrCoreParser.shellQuote("orchestrator"))
            append(" --label ")
            append(HerdrCoreParser.shellQuote("bot=$botDisplayName"))
            append(" --label ")
            append(HerdrCoreParser.shellQuote("role=orchestrator"))
            if (cleanProvider != null) {
                append(" --label ")
                append(HerdrCoreParser.shellQuote("provider=$cleanProvider"))
            }
            if (cleanModel != null) {
                append(" --label ")
                append(HerdrCoreParser.shellQuote("model=$cleanModel"))
            }
            append(" -- ")
            append(argv.joinToString(" ") { HerdrCoreParser.shellQuote(it) })
        }
        val res = client.exec("sh -lc ${HerdrCoreParser.shellQuote(innerCmd)}", timeoutMs = 15_000L)
            .getOrElse { return@withLock Result.failure(it) }
        if (res.exitCode != 0) {
            return@withLock Result.failure(
                IllegalStateException(
                    "Failed to spawn orchestrator: ${res.stderr.ifBlank { res.stdout.ifBlank { "exit ${res.exitCode}" } }}"
                )
            )
        }
        val address = runCatching {
            val obj = JSONObject(res.stdout.trim())
            obj.optString("address", "").ifBlank {
                obj.optJSONObject("terminal")?.optString("address", "").orEmpty()
            }
        }.getOrDefault("").ifBlank { "orchestrator" }

        labelsCache[address] = TerminalLabels(
            bot = botDisplayName,
            role = "orchestrator",
            provider = cleanProvider,
            model = cleanModel,
        )
        surfacePaneInHerdrApp(client, address, normPath, "orchestrator")
        if (appBin != null && idleDefaultBashTabId != null) {
            promoteOrchestratorAndCloseIdleBashTab(
                client = client,
                quotedAppBin = HerdrCoreParser.shellQuote(appBin),
                resolvedFolder = resolvedFolder,
                orchestratorAddress = address,
                idleBashTabId = idleDefaultBashTabId,
            )
        }
        val refreshed = refreshAgents().getOrDefault(_agents.value)
        val matched = refreshed.firstOrNull { it.id == address }
            ?: AgentSession(
                id = address,
                name = "orchestrator",
                role = "orchestrator",
                workspace = normPath,
                branch = "",
                model = cleanModel ?: runtime.cliName,
                status = AgentStatus.RUNNING,
                currentTask = "$botDisplayName (Orchestrator)",
                updatedAtMs = System.currentTimeMillis(),
                botName = botDisplayName,
                roleId = "orchestrator",
                provider = cleanProvider,
            )
        Result.success(matched)
    }

    private fun isOrchestratorAgent(agent: AgentSession): Boolean {
        return agent.name.equals("orchestrator", ignoreCase = true) ||
            agent.roleId.equals("orchestrator", ignoreCase = true) ||
            agent.role.equals("orchestrator", ignoreCase = true) ||
            agent.branch.trim().endsWith("/ orchestrator", ignoreCase = true)
    }

    /**
     * Once `orchestrator` is confirmed attached to the matching `herdr-app` space, promotes its tab
     * to position 1, focuses it, and closes the untouched default idle `>_ bash` startup tab.
     */
    private suspend fun promoteOrchestratorAndCloseIdleBashTab(
        client: SshClient,
        quotedAppBin: String,
        resolvedFolder: String,
        orchestratorAddress: String,
        idleBashTabId: String,
    ) {
        runCatching {
            delay(150L)
            val lsRes = client.exec("sh -lc ${HerdrCoreParser.shellQuote("$quotedAppBin ls")}", timeoutMs = 4_000L)
                .getOrNull() ?: return
            if (lsRes.exitCode != 0) return
            val spaces = HerdrCoreParser.parseHerdrAppSpaces(lsRes.stdout)
            val space = spaces.firstOrNull { s ->
                s.machine.isNullOrBlank() &&
                    s.folder.isNotBlank() &&
                    TeamOrbitHelper.normalizePath(s.folder) == resolvedFolder
            } ?: return
            val orchTab = space.tabs.firstOrNull { orchestratorAddress in it.terminalAddresses } ?: return
            if (orchTab.id == idleBashTabId) return

            val moveInner = "$quotedAppBin do tab.move --id ${HerdrCoreParser.shellQuote(orchTab.id)} --index 1"
            client.exec("sh -lc ${HerdrCoreParser.shellQuote(moveInner)}", timeoutMs = 4_000L)
            val selectInner = "$quotedAppBin do tab.select --id ${HerdrCoreParser.shellQuote(orchTab.id)}"
            client.exec("sh -lc ${HerdrCoreParser.shellQuote(selectInner)}", timeoutMs = 4_000L)
            val closeInner = "$quotedAppBin do tab.close --id ${HerdrCoreParser.shellQuote(idleBashTabId)} --confirmed true"
            client.exec("sh -lc ${HerdrCoreParser.shellQuote(closeInner)}", timeoutMs = 4_000L)
        }
    }

    override suspend fun ensureAgentPane(
        workspacePath: String,
        slot: OrbitSlotAssignment,
        paneName: String,
        botDisplayName: String,
    ): Result<AgentSession> = paneOpMutex.withLock {
        val client = sshClient
            ?: return@withLock Result.failure(IllegalStateException("SSH session is not connected"))
        val bin = herdrBin
            ?: return@withLock Result.failure(IllegalStateException("herdr-core path is not resolved"))

        val normPath = TeamOrbitHelper.normalizePath(workspacePath.ifBlank { "~" })
        val liveAgents = _agents.value

        // 1. Reuse already-bound live pane (never duplicate!) and ensure surfaced in herdr-app
        slot.boundAgentId?.let { boundId ->
            liveAgents.firstOrNull { it.id == boundId }?.let { existing ->
                surfacePaneInHerdrApp(client, existing.id, normPath, existing.name)
                return@withLock Result.success(existing)
            }
        }

        // 2. Reuse existing live pane in the SAME normalized workspace with the matching name
        val cleanDesiredSlug = TeamOrbitHelper.sanitizeBotPaneName(paneName)
        liveAgents.firstOrNull { agent ->
            resolveWorkspaceFolder(agent.workspace) == resolveWorkspaceFolder(normPath) &&
                (agent.name.equals(paneName, ignoreCase = true) ||
                    agent.name.equals(cleanDesiredSlug, ignoreCase = true))
        }?.let { existing ->
            surfacePaneInHerdrApp(client, existing.id, normPath, existing.name)
            return@withLock Result.success(existing)
        }

        // 3. Otherwise spawn 1 new herdr-core pane with a globally unique sanitized bot name
        val uniqueName = TeamOrbitHelper.sanitizeBotPaneName(
            botDisplayName = paneName,
            existingLiveNames = liveAgents.map { it.name }.toSet(),
        )
        val address = spawnSlotPane(
            client = client,
            bin = bin,
            normPath = normPath,
            slot = slot,
            uniqueName = uniqueName,
            botDisplayName = botDisplayName,
        ).getOrElse { return@withLock Result.failure(it) }

        labelsCache[address] = TerminalLabels(
            bot = botDisplayName,
            role = slot.role.id,
            provider = slot.provider,
            model = slot.model,
        )

        surfacePaneInHerdrApp(client, address, normPath, uniqueName)

        val refreshed = refreshAgents().getOrDefault(_agents.value)
        val matched = refreshed.firstOrNull { it.id == address }
            ?: refreshed.firstOrNull { it.name.equals(uniqueName, ignoreCase = true) }
            ?: AgentSession(
                id = address,
                name = uniqueName,
                role = slot.role.displayName,
                workspace = normPath,
                branch = "",
                model = TeamOrbitHelper.formatSlotRuntimeSummary(slot),
                status = AgentStatus.RUNNING,
                currentTask = "$botDisplayName (${slot.role.displayName})",
                updatedAtMs = System.currentTimeMillis(),
                botName = botDisplayName,
                roleId = slot.role.id,
                provider = slot.provider,
            )
        Result.success(matched)
    }

    override suspend fun closeOrbitSubagentPanes(
        workspacePath: String,
        boundAgentIds: List<String>,
    ): Result<Int> {
        val client = sshClient
            ?: return Result.failure(IllegalStateException("SSH session is not connected"))
        val bin = herdrBin
            ?: return Result.failure(IllegalStateException("herdr-core path is not resolved"))

        val targetFolder = resolveWorkspaceFolder(workspacePath)
        val liveAgents = _agents.value
        val agentsById = liveAgents.associateBy { it.id }
        val targetIds = LinkedHashSet<String>()

        // 1. Add currently bound orbit subagent IDs (never touching any orchestrator pane)
        for (rawId in boundAgentIds) {
            val id = rawId.trim().takeIf { it.isNotEmpty() } ?: continue
            val live = agentsById[id]
            val isOrchestrator = id.equals("orchestrator", ignoreCase = true) ||
                live?.name.equals("orchestrator", ignoreCase = true) ||
                live?.role.equals("orchestrator", ignoreCase = true)
            if (!isOrchestrator) {
                targetIds.add(id)
            }
        }

        // 2. Inspect any other terminal in the SAME normalized workspace and include ONLY
        //    terminals carrying Spatial Agents subagent labels (`labels.bot` && `labels.role != orchestrator`)
        val quotedBin = HerdrCoreParser.shellQuote(bin)
        for (agent in liveAgents) {
            if (agent.id in targetIds) continue
            if (agent.name.isBlank()) continue
            if (agent.name.equals("orchestrator", ignoreCase = true) ||
                agent.role.equals("orchestrator", ignoreCase = true)
            ) {
                continue
            }
            if (resolveWorkspaceFolder(agent.workspace) != targetFolder) continue

            val getInner = "$quotedBin get ${HerdrCoreParser.shellQuote(agent.id)} --json"
            val getRes = runCatching {
                client.exec("sh -lc ${HerdrCoreParser.shellQuote(getInner)}", timeoutMs = 5_000L).getOrNull()
            }.getOrNull()
            if (getRes != null && getRes.exitCode == 0 &&
                HerdrCoreParser.isSpatialAgentsSubagentTerminalJson(getRes.stdout)
            ) {
                targetIds.add(agent.id)
            }
        }

        if (targetIds.isEmpty()) {
            return Result.success(0)
        }

        val closedCount = closeTerminalIds(client, bin, targetIds)
        return Result.success(closedCount)
    }

    override suspend fun closeAgentPane(agentId: String): Result<Boolean> {
        val client = sshClient
            ?: return Result.failure(IllegalStateException("SSH session is not connected"))
        val bin = herdrBin
            ?: return Result.failure(IllegalStateException("herdr-core path is not resolved"))
        val cleanId = agentId.trim()
        if (cleanId.isEmpty()) return Result.success(false)
        val existing = _agents.value.firstOrNull { it.id == cleanId }
        if (existing != null && (
                existing.name.equals("orchestrator", ignoreCase = true) ||
                    existing.roleId.equals("orchestrator", ignoreCase = true) ||
                    existing.role.equals("orchestrator", ignoreCase = true)
                )
        ) {
            return Result.success(false)
        }
        val closedCount = closeTerminalIds(client, bin, listOf(cleanId))
        return Result.success(closedCount > 0)
    }

    override suspend fun closeWorkspace(workspacePath: String): Result<Int> = paneOpMutex.withLock {
        val client = sshClient
            ?: return@withLock Result.failure(IllegalStateException("SSH session is not connected"))
        val bin = herdrBin
            ?: return@withLock Result.failure(IllegalStateException("herdr-core path is not resolved"))

        val targetFolder = resolveWorkspaceFolder(workspacePath.ifBlank { "~" })
        val liveAgents = _agents.value
        val workspaceTerminalIds = liveAgents
            .filter { resolveWorkspaceFolder(it.workspace) == targetFolder }
            .mapTo(LinkedHashSet()) { it.id }

        var closedViaSpace = 0
        val appBin = herdrAppBin?.takeIf { it.isNotBlank() }
        if (appBin != null && targetFolder.isNotBlank() && !targetFolder.startsWith("~")) {
            val quotedAppBin = HerdrCoreParser.shellQuote(appBin)
            runCatching {
                val lsRes = client.exec("sh -lc ${HerdrCoreParser.shellQuote("$quotedAppBin ls")}", timeoutMs = 5_000L)
                    .getOrNull()
                if (lsRes != null && lsRes.exitCode == 0) {
                    val matchingSpaces = HerdrCoreParser.parseHerdrAppSpaces(lsRes.stdout).filter { space ->
                        space.machine.isNullOrBlank() &&
                            space.folder.isNotBlank() &&
                            TeamOrbitHelper.normalizePath(space.folder) == targetFolder
                    }
                    for (space in matchingSpaces) {
                        val closeInner = "$quotedAppBin do space.close " +
                            "--id ${HerdrCoreParser.shellQuote(space.id)} " +
                            "--confirmed true"
                        val closeRes = client.exec("sh -lc ${HerdrCoreParser.shellQuote(closeInner)}", timeoutMs = 5_000L)
                            .getOrNull()
                        if (closeRes != null && closeRes.exitCode == 0) {
                            closedViaSpace += space.terminalAddresses.size.coerceAtLeast(1)
                            for (addr in space.terminalAddresses) {
                                labelsCache.remove(addr)
                                surfaceRetryAtMs.remove(addr)
                            }
                            workspaceTerminalIds.removeAll(space.terminalAddresses)
                        }
                    }
                }
            }
        }

        val closedDirectly = if (workspaceTerminalIds.isNotEmpty()) {
            closeTerminalIds(client, bin, workspaceTerminalIds)
        } else {
            refreshAgents()
            0
        }
        Result.success(closedViaSpace + closedDirectly)
    }

    private suspend fun closeTerminalIds(
        client: SshClient,
        bin: String,
        targetIds: Collection<String>,
    ): Int {
        val quotedBin = HerdrCoreParser.shellQuote(bin)
        // Best-effort fetch terminal -> paneId map from herdr-app (never invoke bare herdr-app)
        val appBin = herdrAppBin?.takeIf { it.isNotBlank() }
        val quotedAppBin = appBin?.let { HerdrCoreParser.shellQuote(it) }
        val paneByTerminal = LinkedHashMap<String, String>()
        if (quotedAppBin != null) {
            runCatching {
                val lsRes = client.exec("sh -lc ${HerdrCoreParser.shellQuote("$quotedAppBin ls")}", timeoutMs = 5_000L)
                    .getOrNull()
                if (lsRes != null && lsRes.exitCode == 0) {
                    for (space in HerdrCoreParser.parseHerdrAppSpaces(lsRes.stdout)) {
                        paneByTerminal.putAll(space.terminalToPaneId)
                    }
                }
            }
        }

        // Close via herdr-app pane.close when surfaced, otherwise fall back to herdr-core kill + rm
        var closedCount = 0
        var closedViaHerdrApp = false
        for (addr in targetIds) {
            var closed = false
            val paneId = paneByTerminal[addr]
            if (paneId != null && quotedAppBin != null) {
                val closeInner = "$quotedAppBin do pane.close --pane ${HerdrCoreParser.shellQuote(paneId)}"
                val closeRes = runCatching {
                    client.exec("sh -lc ${HerdrCoreParser.shellQuote(closeInner)}", timeoutMs = 5_000L).getOrNull()
                }.getOrNull()
                if (closeRes != null && closeRes.exitCode == 0) {
                    closed = true
                    closedViaHerdrApp = true
                }
            }
            if (!closed) {
                val quotedAddr = HerdrCoreParser.shellQuote(addr)
                val killRes = runCatching {
                    client.exec("sh -lc ${HerdrCoreParser.shellQuote("$quotedBin kill $quotedAddr")}", timeoutMs = 6_000L)
                        .getOrNull()
                }.getOrNull()
                val rmRes = runCatching {
                    client.exec("sh -lc ${HerdrCoreParser.shellQuote("$quotedBin rm $quotedAddr")}", timeoutMs = 6_000L)
                        .getOrNull()
                }.getOrNull()
                if (killRes?.exitCode == 0 || rmRes?.exitCode == 0) {
                    closed = true
                }
            }
            if (closed) {
                closedCount++
            }
            logFlows.remove(addr)
            labelsCache.remove(addr)
        }

        if (closedCount > 0) {
            if (closedViaHerdrApp) {
                delay(180L)
            }
            refreshAgents()
        }
        return closedCount
    }

    override suspend fun launchTeam(
        workspacePath: String,
        slots: List<OrbitSlotAssignment>,
        sharedGoal: String,
    ): Result<List<AgentSession>> {
        val client = sshClient
            ?: return Result.failure(IllegalStateException("SSH session is not connected"))
        val bin = herdrBin
            ?: return Result.failure(IllegalStateException("herdr-core path is not resolved"))
        if (slots.isEmpty()) {
            return Result.failure(IllegalArgumentException("Place at least one role in the orbit first"))
        }

        val normPath = TeamOrbitHelper.normalizePath(workspacePath.ifBlank { "~" })
        val boundPairs = mutableListOf<Pair<OrbitSlotAssignment, AgentSession>>()

        // 1. Reuse already-bound live panes, or spawn 1 bot-named pane per unbound slot (1 bot = 1 pane).
        for (slot in slots) {
            val existingBound = slot.boundAgentId?.let { boundId ->
                _agents.value.firstOrNull { it.id == boundId }
            }
            val session = if (existingBound != null) {
                surfacePaneInHerdrApp(client, existingBound.id, normPath, existingBound.name)
                existingBound
            } else {
                val botDisplay = slot.botName?.trim()?.takeIf { it.isNotEmpty() } ?: slot.role.displayName
                val desiredPaneName = TeamOrbitHelper.sanitizeBotPaneName(botDisplay)
                ensureAgentPane(
                    workspacePath = normPath,
                    slot = slot,
                    paneName = desiredPaneName,
                    botDisplayName = botDisplay,
                ).getOrElse { return Result.failure(it) }
            }
            boundPairs.add(slot to session)
        }

        // 2. Send each bot its role-scoped prompt including sibling terminal addresses so
        //    all agents in the orbit can collaborate via `hc read` / `hc send` in the same project.
        val goal = sharedGoal.trim()
        if (goal.isNotEmpty()) {
            val teammates = boundPairs.joinToString(", ") { (s, sess) ->
                "${s.role.displayName}=${sess.id} (${s.runtime.label})"
            }
            for ((slot, sess) in boundPairs) {
                val prompt = TeamOrbitHelper.buildCollaborativePrompt(
                    role = slot.role,
                    sharedGoal = goal,
                    workspacePath = normPath,
                    teammateSummary = teammates,
                )
                val sendCmd = "${HerdrCoreParser.shellQuote(bin)} send ${HerdrCoreParser.shellQuote(sess.id)} " +
                    "${HerdrCoreParser.shellQuote(prompt)} --json"
                client.exec(sendCmd, timeoutMs = 8_000L)
            }
        }

        val refreshed = refreshAgents().getOrDefault(_agents.value)
        val refreshedById = refreshed.associateBy { it.id }
        return Result.success(boundPairs.map { (_, sess) -> refreshedById[sess.id] ?: sess })
    }

    override suspend fun sendPrompt(agentId: String, prompt: String): Result<Unit> {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Prompt cannot be blank"))
        }
        val isBlocked = _agents.value.firstOrNull { it.id == agentId }?.status == AgentStatus.NEEDS_APPROVAL
        val forceFlag = if (isBlocked) "--force " else ""
        return execHerdr(
            "send $forceFlag${HerdrCoreParser.shellQuote(agentId)} ${HerdrCoreParser.shellQuote(trimmed)} --json",
            agentIdToRefresh = agentId,
        )
    }

    override suspend fun approve(agentId: String): Result<Unit> {
        return execHerdr(
            "keys ${HerdrCoreParser.shellQuote(agentId)} y enter --json",
            agentIdToRefresh = agentId,
        )
    }

    override suspend fun reject(agentId: String, reason: String?): Result<Unit> {
        val note = reason?.trim()
        val cmd = if (!note.isNullOrEmpty()) {
            "send --force ${HerdrCoreParser.shellQuote(agentId)} ${HerdrCoreParser.shellQuote(note)} --json"
        } else {
            "keys ${HerdrCoreParser.shellQuote(agentId)} n enter --json"
        }
        return execHerdr(cmd, agentIdToRefresh = agentId)
    }

    override suspend fun retry(agentId: String): Result<Unit> {
        return execHerdr(
            "send --force ${HerdrCoreParser.shellQuote(agentId)} 'retry' --json",
            agentIdToRefresh = agentId,
        )
    }

    override suspend fun stop(agentId: String): Result<Unit> {
        return execHerdr(
            "interrupt ${HerdrCoreParser.shellQuote(agentId)} --json",
            agentIdToRefresh = agentId,
        )
    }

    override suspend fun start(agentId: String): Result<Unit> {
        return execHerdr(
            "send ${HerdrCoreParser.shellQuote(agentId)} 'continue' --json",
            agentIdToRefresh = agentId,
        )
    }

    private suspend fun execHerdr(subcommand: String, agentIdToRefresh: String): Result<Unit> {
        val client = sshClient
            ?: return Result.failure(IllegalStateException("SSH session is not connected"))
        val bin = herdrBin
            ?: return Result.failure(IllegalStateException("herdr-core path is not resolved"))

        val res = client.exec("${HerdrCoreParser.shellQuote(bin)} $subcommand", timeoutMs = 10_000L)
            .getOrElse { return Result.failure(it) }
        if (res.exitCode != 0) {
            return Result.failure(
                IllegalStateException(res.stderr.ifBlank { res.stdout.ifBlank { "Command failed (${res.exitCode})" } })
            )
        }
        refreshAgents()
        refreshLogs(agentIdToRefresh)
        return Result.success(Unit)
    }

    override fun close() {
        lifecycleJob?.cancel()
        eventsStream?.stop()
        eventsStream = null
        sshClient?.disconnect()
        sshClient = null
        scope.cancel()
    }
}
