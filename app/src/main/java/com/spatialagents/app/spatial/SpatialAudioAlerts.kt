package com.spatialagents.app.spatial

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.audio.Directivity
import com.pico.spatial.core.ecs.audio.DistanceAttenuationMode
import com.pico.spatial.core.ecs.resource.AudioResource
import com.spatialagents.app.backend.AgentStatus
import java.util.concurrent.ConcurrentHashMap

/**
 * Directional 3D Spatial Audio alert engine backed by PICO Spatial SDK 6.3.4
 * [ObjectAudioComponent] and [AudioResource].
 *
 * Attaching an [ObjectAudioComponent] to each 3D Agent Pod (whether in Shared Space or
 * pinned to a physical wall/desk in Full Space MR Room Mode) localizes approval and error
 * chimes directly to that agent's 3D world position.
 */
object SpatialAudioAlerts {
    private const val TAG = "SpatialAudioAlerts"

    private val loadedResources = ConcurrentHashMap<AlertCue, AudioResource>()

    @Volatile
    var globalMuted: Boolean = false

    /**
     * Ensures the given 3D pod [Entity] carries an [ObjectAudioComponent] configured for
     * room-scale inverse-squared distance attenuation.
     */
    fun attachSpatialAudio(entity: Entity) {
        runCatching {
            val existing = entity.components.get(ObjectAudioComponent::class.java)
            if (existing == null) {
                val audioComp = ObjectAudioComponent(
                    1.0f,
                    Directivity(0.0f, 1.0f),
                    DistanceAttenuationMode.INVERSE_SQUARED,
                    0.5f,
                    8.0f,
                )
                entity.components.set(audioComp)
            }
        }.onFailure { err ->
            Log.w(TAG, "Unable to attach ObjectAudioComponent: ${err.message}")
        }
    }

    /**
     * Plays a directional 3D spatial chime from [entity]'s world position.
     */
    fun playAlertOnEntity(
        entity: Entity,
        cue: AlertCue,
        volumeOverride: Float? = null,
    ): Boolean {
        if (globalMuted) return false
        return runCatching {
            attachSpatialAudio(entity)
            val resource = getOrLoad(cue) ?: return false
            val controller = entity.playAudio(resource)
            controller.setVolume(volumeOverride ?: cue.defaultVolume)
            true
        }.onFailure { err ->
            Log.w(TAG, "Spatial audio playback failed for ${cue.name}: ${err.message}")
        }.getOrDefault(false)
    }

    fun playTap(entity: Entity): Boolean = playAlertOnEntity(entity, AlertCue.BOT_TAP)
    fun playSpawn(entity: Entity): Boolean = playAlertOnEntity(entity, AlertCue.BOT_SPAWN)
    fun playPulse(entity: Entity): Boolean = playAlertOnEntity(entity, AlertCue.NEURAL_PULSE)
    fun playApproveCelebration(entity: Entity): Boolean = playAlertOnEntity(entity, AlertCue.APPROVE_CELEBRATE)

    /**
     * Plays a directional ping matching [status] (defaults to approval chime for idle/running
     * when triggered manually by the user to locate a pinned pod in the room).
     */
    fun pingEntityForStatus(entity: Entity, status: AgentStatus): Boolean {
        val cue = when (status) {
            AgentStatus.ERROR -> AlertCue.ERROR_DETECTED
            else -> AlertCue.APPROVAL_REQUIRED
        }
        return playAlertOnEntity(entity, cue)
    }

    private fun getOrLoad(cue: AlertCue): AudioResource? {
        loadedResources[cue]?.let { return it }
        return runCatching {
            AudioResource.load(cue.resourceName, cue.assetPath, LoadType.FROM_ASSETS)
        }.onSuccess { res ->
            loadedResources[cue] = res
        }.onFailure { err ->
            Log.w(TAG, "Failed to load audio asset ${cue.assetPath}: ${err.message}")
        }.getOrNull()
    }
}
