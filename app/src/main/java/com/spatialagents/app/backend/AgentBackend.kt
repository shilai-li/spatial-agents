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

    suspend fun sendPrompt(agentId: String, prompt: String): Result<Unit>
    suspend fun approve(agentId: String): Result<Unit>
    suspend fun reject(agentId: String, reason: String? = null): Result<Unit>
    suspend fun retry(agentId: String): Result<Unit>
    suspend fun stop(agentId: String): Result<Unit>
    suspend fun start(agentId: String): Result<Unit>

    fun close()
}
