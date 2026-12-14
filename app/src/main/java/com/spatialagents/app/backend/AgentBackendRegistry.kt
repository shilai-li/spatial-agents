package com.spatialagents.app.backend

/**
 * Process-wide registry so multiple PICO Spatial [WindowContainer] instances (Main Hub +
 * pop-out Agent Detail windows) share a single live [AgentBackend] and reactive StateFlows.
 */
object AgentBackendRegistry {
    @Volatile
    private var backendInstance: AgentBackend? = null

    fun current(): AgentBackend {
        return backendInstance ?: synchronized(this) {
            backendInstance ?: DemoAgentBackend().also { backendInstance = it }
        }
    }

    fun replace(backend: AgentBackend) {
        synchronized(this) {
            backendInstance?.close()
            backendInstance = backend
        }
    }
}
