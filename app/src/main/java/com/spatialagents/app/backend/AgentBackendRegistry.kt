package com.spatialagents.app.backend

import android.content.Context
import com.spatialagents.app.ssh.HostProfileStore

/**
 * Process-wide registry so multiple PICO Spatial [WindowContainer] instances (Main Hub +
 * pop-out Agent Detail windows) share a single live [SwitchableAgentBackend] and reactive StateFlows.
 */
object AgentBackendRegistry {
    @Volatile
    private var backendInstance: SwitchableAgentBackend? = null

    fun init(context: Context): SwitchableAgentBackend {
        return backendInstance ?: synchronized(this) {
            backendInstance ?: SwitchableAgentBackend(
                profileStore = HostProfileStore(context.applicationContext),
            ).also { backendInstance = it }
        }
    }

    fun current(): SwitchableAgentBackend {
        return backendInstance ?: synchronized(this) {
            backendInstance ?: SwitchableAgentBackend().also { backendInstance = it }
        }
    }
}
