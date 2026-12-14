package com.spatialagents.app.backend

import kotlinx.coroutines.flow.StateFlow

/**
 * Transport-agnostic control plane for monitoring and steering AI coding agents.
 *
 * Implementations include [DemoAgentBackend] (offline simulated swarm bundled in the APK)
 * and future SSH-backed transports (`HerdrCoreBackend`, `HerdrTuiBackend`).
 */
interface AgentBackend {
    val connectionState: StateFlow<BackendConnectionState>
    val agents: StateFlow<List<AgentSession>>

    fun observeLogs(agentId: String): StateFlow<List<AgentLogEntry>>

    suspend fun sendPrompt(agentId: String, prompt: String): Result<Unit>
    suspend fun approve(agentId: String): Result<Unit>
    suspend fun reject(agentId: String, reason: String? = null): Result<Unit>
    suspend fun retry(agentId: String): Result<Unit>
    suspend fun stop(agentId: String): Result<Unit>
    suspend fun start(agentId: String): Result<Unit>

    fun close()
}
