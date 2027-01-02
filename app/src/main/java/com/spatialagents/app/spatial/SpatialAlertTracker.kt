package com.spatialagents.app.spatial

import com.spatialagents.app.backend.AgentStatus

enum class AlertCue(
    val resourceName: String,
    val assetPath: String,
    val defaultVolume: Float = 0.85f,
) {
    APPROVAL_REQUIRED(
        resourceName = "spatial_alert_approval",
        assetPath = "audio/alert_approval.wav",
        defaultVolume = 0.92f,
    ),
    ERROR_DETECTED(
        resourceName = "spatial_alert_error",
        assetPath = "audio/alert_error.wav",
        defaultVolume = 0.90f,
    ),
    BOT_TAP(
        resourceName = "spatial_sfx_tap",
        assetPath = "audio/sfx_tap.wav",
        defaultVolume = 0.62f,
    ),
    BOT_SPAWN(
        resourceName = "spatial_sfx_spawn",
        assetPath = "audio/sfx_spawn.wav",
        defaultVolume = 0.70f,
    ),
    NEURAL_PULSE(
        resourceName = "spatial_sfx_pulse",
        assetPath = "audio/sfx_pulse.wav",
        defaultVolume = 0.52f,
    ),
    APPROVE_CELEBRATE(
        resourceName = "spatial_sfx_approve",
        assetPath = "audio/sfx_approve.wav",
        defaultVolume = 0.86f,
    ),
}

/**
 * Pure-Kotlin state-transition and cooldown tracker for directional Spatial Audio alerts.
 *
 * Fires an [AlertCue] only when an agent enters [AgentStatus.NEEDS_APPROVAL] or
 * [AgentStatus.ERROR] (either on first observation if [alertOnInitialState] is enabled,
 * or on a transition from a different status) while respecting a per-agent cooldown.
 */
class SpatialAlertTracker(
    private val minCooldownMs: Long = 3_000L,
    private val alertOnInitialState: Boolean = false,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val lastSeenStatus = mutableMapOf<String, AgentStatus>()
    private val lastAlertTimeMs = mutableMapOf<String, Long>()

    @Volatile
    var muted: Boolean = false

    fun cueForStatus(status: AgentStatus): AlertCue? = when (status) {
        AgentStatus.NEEDS_APPROVAL -> AlertCue.APPROVAL_REQUIRED
        AgentStatus.ERROR -> AlertCue.ERROR_DETECTED
        AgentStatus.RUNNING, AgentStatus.IDLE -> null
    }

    /**
     * Records [status] for [agentId] and returns the [AlertCue] to play if a new alert
     * should sound, or `null` if suppressed (muted, unchanged, non-alert status, or cooling down).
     */
    @Synchronized
    fun onAgentStatus(agentId: String, status: AgentStatus): AlertCue? {
        val previous = lastSeenStatus.put(agentId, status)
        if (muted) return null

        val cue = cueForStatus(status) ?: return null
        val isInitial = previous == null
        if (isInitial && !alertOnInitialState) return null
        if (!isInitial && previous == status) return null

        val now = clock()
        val lastAt = lastAlertTimeMs[agentId]
        if (lastAt != null && (now - lastAt) < minCooldownMs) {
            return null
        }

        lastAlertTimeMs[agentId] = now
        return cue
    }

    /**
     * Evaluates a batch of `(agentId, status)` pairs and returns all alerts to play.
     */
    @Synchronized
    fun evaluateAll(statuses: Map<String, AgentStatus>): List<Pair<String, AlertCue>> {
        val toFire = mutableListOf<Pair<String, AlertCue>>()
        for ((agentId, status) in statuses) {
            val cue = onAgentStatus(agentId, status)
            if (cue != null) {
                toFire += agentId to cue
            }
        }
        return toFire
    }

    @Synchronized
    fun forget(agentId: String) {
        lastSeenStatus.remove(agentId)
        lastAlertTimeMs.remove(agentId)
    }

    @Synchronized
    fun reset() {
        lastSeenStatus.clear()
        lastAlertTimeMs.clear()
    }
}
