package com.spatialagents.app.backend

import com.spatialagents.app.terminal.TerminalKey
import kotlinx.coroutines.flow.StateFlow

data class RemoteFolderEntry(
    val name: String,
    val fullPath: String,
    val isGitRepo: Boolean = false,
)

data class RemoteFolderListing(
    val currentPath: String,
    val homePath: String,
    val parentPath: String?,
    val folders: List<RemoteFolderEntry>,
)

/**
 * Interactive attached terminal handle (live SSH PTY via `herdr-core attach` or simulated
 * ANSI terminal in Demo Mode).
 */
interface TerminalAttachment {
    fun writeText(text: String): Boolean
    fun sendKey(key: TerminalKey): Boolean
    fun resize(cols: Int, rows: Int): Boolean
    fun close()
}

/**
 * Transport-agnostic control plane for monitoring and steering AI coding agents.
 *
 * Implementations include [DemoAgentBackend] (offline simulated swarm bundled in the APK)
 * and SSH-backed transports ([HerdrCoreBackend]).
 */
interface AgentBackend {
    val connectionState: StateFlow<BackendConnectionState>
    val agents: StateFlow<List<AgentSession>>

    fun observeLogs(agentId: String): StateFlow<List<AgentLogEntry>>

    /**
     * Attaches a live bidirectional VT100/ANSI terminal stream for [agentId].
     */
    fun attachTerminal(
        agentId: String,
        cols: Int = 96,
        rows: Int = 32,
        onData: (ByteArray) -> Unit,
        onClosed: (String?) -> Unit = {},
    ): TerminalAttachment? = null

    /**
     * Reads full stitched terminal history (`herdr-core read <id> --lines <lines> --json`)
     * so full-screen TUI agents also expose complete prior messages.
     */
    suspend fun readFullHistory(agentId: String, lines: Int = 500): Result<String> =
        Result.success(
            observeLogs(agentId).value.joinToString("\n") { it.message }
        )

    /**
     * Ensures the workspace's primary `orchestrator` pane exists and is surfaced as Tab 1 in
     * `herdr-app` running the configured orchestrator CLI (`agy` / `claude` / `codex` / `hermes`)
     * instead of a default bare `bash` shell.
     */
    suspend fun ensureOrchestratorPane(
        workspacePath: String,
        runtime: AgentRuntimeOption,
        provider: String?,
        model: String?,
        botDisplayName: String,
    ): Result<AgentSession> =
        Result.failure(UnsupportedOperationException("Orchestrator pane spawn is not supported by this backend"))

    /**
     * Ensures a single live terminal pane exists for [slot] in [workspacePath], reusing any
     * existing bound or same-workspace matching pane named [paneName] (1 bot = 1 pane).
     */
    suspend fun ensureAgentPane(
        workspacePath: String,
        slot: OrbitSlotAssignment,
        paneName: String,
        botDisplayName: String,
    ): Result<AgentSession> =
        Result.failure(UnsupportedOperationException("Single-pane spawn is not supported by this backend"))

    /**
     * Closes orbiting subagent terminal panes in [workspacePath] (leaving any orchestrator or
     * user-created unlabeled panes untouched), returning the count of closed panes.
     */
    suspend fun closeOrbitSubagentPanes(
        workspacePath: String,
        boundAgentIds: List<String>,
    ): Result<Int> = Result.success(0)

    /**
     * Closes a single non-orchestrator terminal pane [agentId] (e.g. when removing one bot slot
     * from the 3D orbit or closing a pane in the Panes list). Returns `true` if closed.
     */
    suspend fun closeAgentPane(agentId: String): Result<Boolean> = Result.success(false)

    /**
     * Closes an entire workspace: closes the matching `herdr-app` space (if open) and ends all
     * live terminals in [workspacePath] (including its orchestrator and subagents). Returns the
     * number of closed terminals / spaces.
     */
    suspend fun closeWorkspace(workspacePath: String): Result<Int> = Result.success(0)

    /**
     * Spawns and starts a coordinated multi-agent team in [workspacePath] for all roles placed
     * in the 3D orbit, returning the live [AgentSession]s bound to those slots.
     */
    suspend fun launchTeam(
        workspacePath: String,
        slots: List<OrbitSlotAssignment>,
        sharedGoal: String,
    ): Result<List<AgentSession>> =
        Result.failure(UnsupportedOperationException("Team launch is not supported by this backend"))

    /**
     * Lists child folders at [path] (or the user's home directory when [path] is null/blank).
     */
    suspend fun listFolders(
        path: String? = null,
        includeHidden: Boolean = false,
    ): Result<RemoteFolderListing> =
        Result.failure(UnsupportedOperationException("Folder browsing is not supported by this backend"))

    /**
     * Reads a structured git diff & modified-files snapshot for [workspacePath] so operators
     * can review actual code changes alongside terminal output before approving actions.
     */
    suspend fun readWorkspaceDiff(workspacePath: String): Result<WorkspaceDiffSnapshot> =
        Result.success(
            WorkspaceDiffSnapshot(
                workspacePath = workspacePath,
                branch = "main",
                files = emptyList(),
            )
        )

    /**
     * Lists available model options for [runtime] (dynamically queried when supported, falling
     * back cleanly to [ModelProviderCatalog.curatedModels]).
     */
    suspend fun listModels(runtime: AgentRuntimeOption): Result<List<RuntimeModelOption>> =
        Result.success(ModelProviderCatalog.curatedModels(runtime))

    suspend fun sendPrompt(agentId: String, prompt: String): Result<Unit>
    suspend fun approve(agentId: String): Result<Unit>
    suspend fun reject(agentId: String, reason: String? = null): Result<Unit>
    suspend fun retry(agentId: String): Result<Unit>
    suspend fun stop(agentId: String): Result<Unit>
    suspend fun start(agentId: String): Result<Unit>

    fun close()
}
