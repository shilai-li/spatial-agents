package com.spatialagents.app.spatial

import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.spatialagents.app.backend.AgentStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pure-Kotlin 3D point for JVM-testable Bezier wire and choreography geometry.
 */
data class WirePoint3f(val x: Float, val y: Float, val z: Float)

/**
 * Axis-angle orientation aligning local +Y onto a 3D wire segment from [a] to [b].
 */
data class WireSegmentTransform(
    val midX: Float,
    val midY: Float,
    val midZ: Float,
    val length: Float,
    val axisX: Float,
    val axisY: Float,
    val axisZ: Float,
    val angleRad: Float,
) {
    fun toQuat(): Quat = if (angleRad <= 1e-4f) {
        Quat.identity()
    } else {
        Quat(Vector3(axisX, axisY, axisZ), angleRad)
    }
}

/**
 * Compact live agent-to-agent message displayed as a Cloud Crystal whisper synced with
 * glowing light pulses racing along the 3D neural wires.
 */
data class NeuralWireMessage(
    val routeLabel: String,
    val body: String,
    val accentHex: Long,
    val timestampMs: Long,
)

/**
 * Explicit neural pulse request fired by UI triggers (Approve celebration, delegation, story demo).
 */
data class NeuralPulseEvent(
    val seq: Long,
    val fromSlot: Int, // -1 = Center Orchestrator, 0..3 = outer specialist slot
    val toSlot: Int,   // -1 = Center Orchestrator, 0..3 = outer specialist slot
    val message: String,
    val accentRgb: RgbColor,
    val accentHex: Long,
)

/**
 * Forward approach pose bringing a stuck (`ERROR`), `NEEDS_APPROVAL`, or critical low-quota
 * 3D bot close to the user's face so it feels immediately present and easy to inspect.
 */
data class StuckApproachPose(
    val targetZ: Float,
    val liftY: Float,
    val scaleBonus: Float,
    val lookPitchDeg: Float,
)

object NeuralSwarmMath {
    const val HUB_APPROACH_Z = 0.22f
    const val TABLETOP_APPROACH_Z = 0.16f

    fun computeStuckApproachPose(
        tabletopMode: Boolean,
        isOrchestrator: Boolean,
    ): StuckApproachPose = if (tabletopMode) {
        StuckApproachPose(
            targetZ = TABLETOP_APPROACH_Z,
            liftY = 0.072f,
            scaleBonus = if (isOrchestrator) 0.18f else 0.20f,
            lookPitchDeg = -2f,
        )
    } else {
        StuckApproachPose(
            targetZ = HUB_APPROACH_Z,
            liftY = 0.068f,
            scaleBonus = if (isOrchestrator) 0.20f else 0.22f,
            lookPitchDeg = -3f,
        )
    }

    /**
     * Clamps forward Hub approach Z so even when the user has dragged the 3D Orbit forward in `+Z`,
     * the approaching bot's front nose & eyes stay safely inside PICO OS 6.3's 640 dp Planar front clip plane.
     */
    fun clampHubApproachZ(
        desiredZ: Float,
        orbitOffsetZ: Float,
        maxSafeTotalZ: Float = HUB_APPROACH_Z,
    ): Float = (maxSafeTotalZ - orbitOffsetZ.coerceAtLeast(0f))
        .coerceIn(0.04f, max(0.04f, desiredZ))

    /**
     * Picks which slot should swim forward toward the user for attention:
     * 1. Focused slot if its status is [AgentStatus.NEEDS_APPROVAL] or [AgentStatus.ERROR]
     * 2. First slot with [AgentStatus.NEEDS_APPROVAL]
     * 3. First slot with [AgentStatus.ERROR]
     * 4. Solo Center Orchestrator (`-1`) if no outer workers exist and any agent needs approval or errored
     * 5. Valid [lowQuotaSlotIndex] if present
     * 6. `-2` (none)
     */
    fun selectAttentionSlot(
        slotStatuses: List<AgentStatus?>,
        focusedSlotIndex: Int?,
        hasWorkers: Boolean,
        anyApproval: Boolean,
        anyError: Boolean,
        lowQuotaSlotIndex: Int,
    ): Int {
        if (focusedSlotIndex != null && focusedSlotIndex in slotStatuses.indices) {
            val focusedStatus = slotStatuses[focusedSlotIndex]
            if (focusedStatus == AgentStatus.NEEDS_APPROVAL || focusedStatus == AgentStatus.ERROR) {
                return focusedSlotIndex
            }
        }
        val firstApproval = slotStatuses.indexOfFirst { it == AgentStatus.NEEDS_APPROVAL }
        if (firstApproval >= 0) return firstApproval

        val firstError = slotStatuses.indexOfFirst { it == AgentStatus.ERROR }
        if (firstError >= 0) return firstError

        if (!hasWorkers && (anyApproval || anyError)) return -1

        if (lowQuotaSlotIndex in slotStatuses.indices && slotStatuses[lowQuotaSlotIndex] != null) {
            return lowQuotaSlotIndex
        }
        return -2
    }

    /**
     * Evaluates a smooth quadratic Bezier curve from [p0] through elevated control point [ctrl] to [p1].
     */
    fun evalQuadraticBezier(p0: WirePoint3f, ctrl: WirePoint3f, p1: WirePoint3f, u: Float): WirePoint3f {
        val t = u.coerceIn(0f, 1f)
        val inv = 1f - t
        return WirePoint3f(
            x = inv * inv * p0.x + 2f * inv * t * ctrl.x + t * t * p1.x,
            y = inv * inv * p0.y + 2f * inv * t * ctrl.y + t * t * p1.y,
            z = inv * inv * p0.z + 2f * inv * t * ctrl.z + t * t * p1.z,
        )
    }

    /**
     * Computes an elevated control point arching gracefully above the midpoint between [p0] and [p1].
     */
    fun wireControlPoint(p0: WirePoint3f, p1: WirePoint3f, archHeight: Float): WirePoint3f =
        WirePoint3f(
            x = (p0.x + p1.x) * 0.5f,
            y = max(p0.y, p1.y) + archHeight,
            z = (p0.z + p1.z) * 0.5f,
        )

    /**
     * Computes midpoint, length, and shortest-arc axis-angle quaternion aligning +Y to `(b - a)`.
     * Zero gimbal lock and safe for vertical/antiparallel segments.
     */
    fun computeSegmentTransform(a: WirePoint3f, b: WirePoint3f): WireSegmentTransform {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val dz = b.z - a.z
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        val midX = (a.x + b.x) * 0.5f
        val midY = (a.y + b.y) * 0.5f
        val midZ = (a.z + b.z) * 0.5f
        if (len < 1e-6f) {
            return WireSegmentTransform(midX, midY, midZ, 0f, 0f, 1f, 0f, 0f)
        }
        val ux = dx / len
        val uy = dy / len
        val uz = dz / len

        // Cross product (0, 1, 0) x (ux, uy, uz) = (uz, 0, -ux)
        val cx = uz
        val cz = -ux
        val cLen = sqrt(cx * cx + cz * cz)
        val clampedDot = uy.coerceIn(-1f, 1f)

        return if (cLen < 1e-5f) {
            if (clampedDot >= 0f) {
                WireSegmentTransform(midX, midY, midZ, len, 0f, 1f, 0f, 0f)
            } else {
                WireSegmentTransform(midX, midY, midZ, len, 1f, 0f, 0f, PI.toFloat())
            }
        } else {
            WireSegmentTransform(
                midX = midX,
                midY = midY,
                midZ = midZ,
                length = len,
                axisX = cx / cLen,
                axisY = 0f,
                axisZ = cz / cLen,
                angleRad = acos(clampedDot),
            )
        }
    }

    /**
     * Yaw angle in degrees so a bot at [from] smoothly turns its face (+Z) toward [target].
     */
    fun yawDegreesFacing(from: WirePoint3f, target: WirePoint3f): Float {
        val dx = target.x - from.x
        val dz = target.z - from.z
        if (dx * dx + dz * dz < 1e-6f) return 0f
        return (atan2(dx.toDouble(), dz.toDouble()) * 180.0 / PI).toFloat()
    }
}

/**
 * Pure-Kotlin hit-target naming convention for interactive 3D bots in [SwarmOrbit3DScene]
 * (`-1` = Center Orchestrator, `0..3` = outer specialist slots).
 */
object BotEntityHitHelper {
    const val ORCHESTRATOR_ENTITY_NAME = "orbit_bot_orchestrator"
    const val SLOT_ENTITY_PREFIX = "orbit_bot_slot_"

    fun entityNameForSlot(slotIndex: Int): String =
        if (slotIndex < 0) ORCHESTRATOR_ENTITY_NAME else "$SLOT_ENTITY_PREFIX$slotIndex"

    /**
     * Parses a 3D bot entity name into a slot index (`-1` for Center Orchestrator, `0..3` for
     * specialist slots), or `null` if the name does not identify an interactive bot.
     */
    fun resolveSlotFromEntityName(name: String?): Int? {
        val clean = name?.trim().orEmpty()
        if (clean.isEmpty()) return null
        if (clean == ORCHESTRATOR_ENTITY_NAME) return -1
        if (clean.startsWith(SLOT_ENTITY_PREFIX)) {
            val idx = clean.removePrefix(SLOT_ENTITY_PREFIX).toIntOrNull()
            if (idx != null && idx in 0..3) return idx
        }
        return null
    }
}

/**
 * Shared process-wide neural choreography event bus so the Hub, Desk Orbit sculpture,
 * Terminal window, and Room Mode stay synchronized on messages, approvals, and celebrations.
 */
object NeuralChoreographyController {
    private val _liveMessage = MutableStateFlow<NeuralWireMessage?>(null)
    val liveMessage: StateFlow<NeuralWireMessage?> = _liveMessage.asStateFlow()

    private val _celebrationSeq = MutableStateFlow(0L)
    val celebrationSeq: StateFlow<Long> = _celebrationSeq.asStateFlow()

    private val _pulseEvent = MutableStateFlow<NeuralPulseEvent?>(null)
    val pulseEvent: StateFlow<NeuralPulseEvent?> = _pulseEvent.asStateFlow()

    private var nextSeq = 1L

    fun publishMessage(routeLabel: String, body: String, accentHex: Long) {
        _liveMessage.value = NeuralWireMessage(
            routeLabel = routeLabel,
            body = body,
            accentHex = accentHex,
            timestampMs = System.currentTimeMillis(),
        )
    }

    fun clearMessage() {
        _liveMessage.value = null
    }

    fun firePulse(
        fromSlot: Int,
        toSlot: Int,
        routeLabel: String,
        message: String,
        accentRgb: RgbColor,
        accentHex: Long,
    ) {
        val seq = nextSeq++
        _pulseEvent.value = NeuralPulseEvent(
            seq = seq,
            fromSlot = fromSlot,
            toSlot = toSlot,
            message = message,
            accentRgb = accentRgb,
            accentHex = accentHex,
        )
        publishMessage(routeLabel, message, accentHex)
    }

    fun triggerCelebration(summary: String = "Approved — neural swarm celebrating & synced!") {
        _celebrationSeq.value = _celebrationSeq.value + 1L
        publishMessage("Swarm ──✦──▶ Orchestrator", summary, 0xFF16A34AL)
    }
}
