package com.spatialagents.app.backend

import com.spatialagents.app.ssh.HostProfile
import com.spatialagents.app.ssh.SshClient
import com.spatialagents.app.ssh.SshClientFactory
import com.spatialagents.app.ssh.SshLineListener
import com.spatialagents.app.ssh.SshPtyListener
import com.spatialagents.app.ssh.SshStreamHandle
import com.spatialagents.app.terminal.TerminalKey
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
    private val refreshMutex = Mutex()

    @Volatile
    private var sshClient: SshClient? = null

    @Volatile
    private var herdrBin: String? = null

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
        _connectionState.value = BackendConnectionState(
            mode = BackendMode.HERDR_CORE,
            connected = true,
            hostLabel = profile.displayLabel(),
            statusMessage = "Connected to ${profile.endpointSummary()} ($resolvedBin)",
        )

        refreshAgents()
        startEventsStream(client, resolvedBin)
        return Result.success(Unit)
    }

    private suspend fun connectAndLoop() {
        val connected = connectNow()
        if (connected.isFailure) return

        while (scope.isActive && sshClient != null) {
            delay(pollIntervalMs)
            refreshAgents()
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
            _agents.value = parsed
            _connectionState.update {
                it.copy(
                    connected = true,
                    statusMessage = "Connected to ${profile.endpointSummary()} (${parsed.size} live terminals)",
                )
            }
            parsed
        }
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
        val projectName = TeamOrbitHelper.projectNameFromPath(normPath)
        val teamId = "team-${System.currentTimeMillis() % 100000}"
        val launchedIds = mutableListOf<Pair<OrbitSlotAssignment, String>>()

        // 1. Spawn one live `herdr-core` terminal pane per orbiting role in the target workspace.
        for (slot in slots) {
            val termName = TeamOrbitHelper.sanitizeTerminalName(
                projectName = projectName,
                roleId = slot.role.id,
                suffix = "${System.currentTimeMillis() % 1000}",
            )
            val cwdExpr = if (normPath.startsWith("~/")) {
                "\"\$HOME/${normPath.removePrefix("~/")}\""
            } else if (normPath == "~") {
                "\"\$HOME\""
            } else {
                HerdrCoreParser.shellQuote(normPath)
            }
            val cmd = buildString {
                append("sh -lc ")
                val inner = buildString {
                    append(HerdrCoreParser.shellQuote(bin))
                    append(" run --bg --keep --json")
                    append(" --cwd ").append(cwdExpr)
                    append(" --name ").append(HerdrCoreParser.shellQuote(termName))
                    append(" --label ").append(HerdrCoreParser.shellQuote("role=${slot.role.id}"))
                    append(" --label ").append(HerdrCoreParser.shellQuote("team=$teamId"))
                    append(" ").append(HerdrCoreParser.shellQuote(slot.runtime.cliName))
                }
                append(HerdrCoreParser.shellQuote(inner))
            }

            val res = client.exec(cmd, timeoutMs = 12_000L).getOrElse { return Result.failure(it) }
            if (res.exitCode != 0) {
                return Result.failure(
                    IllegalStateException(
                        "Failed to launch ${slot.role.displayName} (${slot.runtime.cliName}): " +
                            res.stderr.ifBlank { res.stdout }
                    )
                )
            }
            val address = runCatching {
                val obj = JSONObject(res.stdout.trim())
                obj.optString("address", "").ifBlank {
                    obj.optJSONObject("terminal")?.optString("address", "").orEmpty()
                }
            }.getOrDefault("").ifBlank { termName }
            launchedIds.add(slot to address)
        }

        // 2. Send each spawned bot its role-scoped prompt including sibling terminal addresses so
        //    all agents in the orbit can collaborate via `hc read` / `hc send` in the same project.
        val goal = sharedGoal.trim()
        if (goal.isNotEmpty()) {
            val teammates = launchedIds.joinToString(", ") { (s, addr) ->
                "${s.role.displayName}=$addr (${s.runtime.label})"
            }
            for ((slot, addr) in launchedIds) {
                val prompt = TeamOrbitHelper.buildCollaborativePrompt(
                    role = slot.role,
                    sharedGoal = goal,
                    workspacePath = normPath,
                    teammateSummary = teammates,
                )
                val sendCmd = "${HerdrCoreParser.shellQuote(bin)} send ${HerdrCoreParser.shellQuote(addr)} " +
                    "${HerdrCoreParser.shellQuote(prompt)} --json"
                client.exec(sendCmd, timeoutMs = 8_000L)
            }
        }

        val refreshed = refreshAgents().getOrDefault(_agents.value)
        val addrSet = launchedIds.map { it.second }.toSet()
        val matched = refreshed.filter { it.id in addrSet }
        return Result.success(matched.ifEmpty { refreshed.takeLast(launchedIds.size) })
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
