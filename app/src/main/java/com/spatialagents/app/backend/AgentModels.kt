package com.spatialagents.app.backend

enum class AgentStatus(val label: String) {
    RUNNING("Running"),
    IDLE("Idle"),
    NEEDS_APPROVAL("Needs Approval"),
    ERROR("Error"),
}

enum class LogLevel {
    INFO,
    TOOL,
    STDOUT,
    WARN,
    ERROR,
    USER,
}

data class AgentLogEntry(
    val id: Long,
    val timestampMs: Long,
    val level: LogLevel,
    val message: String,
)

data class PendingApproval(
    val id: String,
    val summary: String,
    val command: String,
    val riskLevel: String = "HIGH",
)

data class AgentSession(
    val id: String,
    val name: String,
    val role: String,
    val workspace: String,
    val branch: String,
    val model: String,
    val status: AgentStatus,
    val currentTask: String,
    val pendingApproval: PendingApproval? = null,
    val lastError: String? = null,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val botName: String? = null,
    val roleId: String? = null,
    val provider: String? = null,
)

enum class BackendMode(val displayName: String) {
    DEMO("Offline Demo Swarm"),
    HERDR_CORE("herdr-core (SSH)"),
    HERDR_TUI("herdr TUI (SSH)"),
}

data class BackendConnectionState(
    val mode: BackendMode,
    val connected: Boolean,
    val hostLabel: String,
    val statusMessage: String,
)
