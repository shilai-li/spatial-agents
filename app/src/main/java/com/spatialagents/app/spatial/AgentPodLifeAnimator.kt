package com.spatialagents.app.spatial

import com.spatialagents.app.backend.AgentStatus
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Per-frame procedural "life" pose for a 3D bot:
 * - Natural eye saccades (looking around across the bot's face, with tiny +Z lift to stay proud of curved meshes)
 * - Periodic blinks + cute occasional double-blinks
 * - Volume-preserving squishy breathing (squash & stretch)
 * - Expressive head tilt, float bob, and status-specific personality (Running / Approval / Error / Idle)
 */
data class BotLifePose(
    val eyeLookX: Float,
    val eyeLookY: Float,
    val eyeForwardLiftZ: Float,
    val eyeBlinkScale: Float,
    val eyeWidthScale: Float,
    val bodyScaleX: Float,
    val bodyScaleY: Float,
    val bodyScaleZ: Float,
    val headPitchDeg: Float,
    val headYawDeg: Float,
    val headRollDeg: Float,
    val bobY: Float,
)

object AgentPodLifeAnimator {

    private const val TWO_PI = (PI * 2.0).toFloat()

    /**
     * Evaluates a smooth, organic procedural animation pose for a bot at [timeSec].
     * [phaseOffset] staggers blinks, saccades, and breathing across sibling bots in the same swarm.
     */
    fun evaluate(
        timeSec: Float,
        status: AgentStatus,
        phaseOffset: Float = 0f,
    ): BotLifePose {
        val t = max(0f, timeSec) + phaseOffset * 1.73f

        // 1. Natural Eye Saccades (hold gaze on a target, then smoothly dart to next target)
        val dwellSec = when (status) {
            AgentStatus.RUNNING -> 1.65f
            AgentStatus.NEEDS_APPROVAL -> 1.90f
            AgentStatus.ERROR -> 1.10f
            AgentStatus.IDLE -> 3.10f
        }
        val cycleIdx = floor(t / dwellSec).toInt()
        val cycleLocal = (t - cycleIdx * dwellSec) / dwellSec
        val transition = smoothstep(0f, 0.14f, cycleLocal)

        val prevTarget = gazeTargetFor(cycleIdx - 1, status, phaseOffset)
        val currTarget = gazeTargetFor(cycleIdx, status, phaseOffset)
        val lookX = lerp(prevTarget.first, currTarget.first, transition)
        val lookY = lerp(prevTarget.second, currTarget.second, transition)

        // Subtle outward Z lift proportional to lateral eye displacement so eyes hug rounded
        // spheres/clouds cleanly without clipping into the body surface.
        val radialSq = lookX * lookX + lookY * lookY
        val liftZ = min(0.0020f, 0.00025f + radialSq * 38f)

        // 2. Periodic Natural Blink (plus cute double-blink every 3rd cycle)
        val blinkPeriod = when (status) {
            AgentStatus.RUNNING -> 3.4f
            AgentStatus.NEEDS_APPROVAL -> 2.8f
            AgentStatus.ERROR -> 2.2f
            AgentStatus.IDLE -> 4.3f
        }
        val blinkIdx = floor((t + 0.9f) / blinkPeriod).toInt()
        val blinkLocal = (t + 0.9f) - blinkIdx * blinkPeriod
        var blinkClose = pulseTriangle(blinkLocal, center = 0.12f, halfWidth = 0.085f)
        if (abs(blinkIdx) % 3 == 1) {
            // Playful quick double-blink
            blinkClose = max(blinkClose, pulseTriangle(blinkLocal, center = 0.34f, halfWidth = 0.075f))
        }
        val baseOpenScale = when (status) {
            AgentStatus.NEEDS_APPROVAL -> 1.13f // Eager wide-eyed look!
            AgentStatus.ERROR -> 1.08f
            AgentStatus.RUNNING -> 1.02f
            AgentStatus.IDLE -> 0.96f
        }
        val eyeBlinkScale = lerp(baseOpenScale, 0.12f, blinkClose)
        val eyeWidthScale = lerp(1.0f, 1.08f, blinkClose)

        // 3. Volume-Preserving Squishy Breathing & Status Bounce
        val (breathHz, squishAmp, bobAmp) = when (status) {
            AgentStatus.RUNNING -> Triple(2.35f, 0.044f, 0.0042f)
            AgentStatus.NEEDS_APPROVAL -> Triple(3.75f, 0.062f, 0.0068f)
            AgentStatus.ERROR -> Triple(1.80f, 0.030f, 0.0022f)
            AgentStatus.IDLE -> Triple(1.05f, 0.028f, 0.0028f)
        }
        val wave = sin(t * breathHz * TWO_PI * 0.5f)
        val bodyScaleY = 1f + wave * squishAmp
        val bodyScaleXZ = 1f - wave * (squishAmp * 0.55f)
        val bobY = sin(t * breathHz * PI.toFloat() - 0.45f) * bobAmp

        // 4. Expressive Head Tilt Synchronized with Eye Gaze + Status Emotion
        val gazeYaw = (lookX / 0.0055f) * 11.5f
        val gazePitch = -(lookY / 0.0032f) * 7.5f
        val curiousRoll = sin(t * 0.85f + phaseOffset) * when (status) {
            AgentStatus.NEEDS_APPROVAL -> 8.5f
            AgentStatus.RUNNING -> 5.5f
            AgentStatus.ERROR -> 4.0f
            AgentStatus.IDLE -> 3.2f
        }
        val errorShiver = if (status == AgentStatus.ERROR) {
            val burst = max(0f, sin(t * 1.9f))
            sin(t * 36f) * 3.8f * burst
        } else {
            0f
        }

        return BotLifePose(
            eyeLookX = lookX,
            eyeLookY = lookY,
            eyeForwardLiftZ = liftZ,
            eyeBlinkScale = eyeBlinkScale,
            eyeWidthScale = eyeWidthScale,
            bodyScaleX = bodyScaleXZ,
            bodyScaleY = bodyScaleY,
            bodyScaleZ = bodyScaleXZ,
            headPitchDeg = gazePitch + sin(t * 1.3f) * 2.2f,
            headYawDeg = gazeYaw + errorShiver,
            headRollDeg = curiousRoll + errorShiver * 0.6f,
            bobY = bobY,
        )
    }

    private fun gazeTargetFor(windowIdx: Int, status: AgentStatus, phaseOffset: Float): Pair<Float, Float> {
        val h1 = hashSigned(windowIdx * 31 + (phaseOffset * 17f).toInt())
        val h2 = hashSigned(windowIdx * 57 + 13 + (phaseOffset * 29f).toInt())

        return when (status) {
            // Eagerly looks directly toward the user & slightly upward most of the time
            AgentStatus.NEEDS_APPROVAL -> {
                if (abs(windowIdx) % 3 == 0) (h1 * 0.0022f) to (0.0018f + h2 * 0.0010f)
                else (h1 * 0.0010f) to 0.0022f
            }
            // Active code-scanning left/right glances
            AgentStatus.RUNNING -> {
                val sx = if (h1 >= 0f) 0.0028f + h1 * 0.0030f else -0.0028f + h1 * 0.0030f
                sx to (h2 * 0.0026f)
            }
            // Startled wider glancing
            AgentStatus.ERROR -> {
                (h1 * 0.0058f) to (h2 * 0.0030f)
            }
            // Calm relaxed drift, frequently resting near center
            AgentStatus.IDLE -> {
                if (abs(windowIdx) % 2 == 0) (h1 * 0.0016f) to (h2 * 0.0012f)
                else (h1 * 0.0044f) to (h2 * 0.0022f)
            }
        }
    }

    private fun hashSigned(seed: Int): Float {
        val v = sin(seed.toFloat() * 12.9898f + 78.233f) * 43758.5453f
        val frac = v - floor(v)
        return frac * 2f - 1f
    }

    private fun pulseTriangle(x: Float, center: Float, halfWidth: Float): Float {
        val d = abs(x - center)
        if (d >= halfWidth) return 0f
        val n = 1f - (d / halfWidth)
        return n * n * (3f - 2f * n)
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
