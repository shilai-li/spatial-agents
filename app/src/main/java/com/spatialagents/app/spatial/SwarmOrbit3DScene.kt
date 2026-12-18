package com.spatialagents.app.spatial

import android.content.Context
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.spatialagents.app.backend.AgentRolePreset
import com.spatialagents.app.backend.AgentSession
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.OrbitSlotAssignment
import com.spatialagents.app.backend.QuotaHealth
import com.spatialagents.app.backend.TeamOrbitHelper
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

private const val WIRE_SEGMENTS = 10
private const val PHOTON_TRAIL_COUNT = 5
private const val MONOLITH_COUNT = 6
private const val CRYSTAL_SHARDS = 5

/**
 * Lazy-loaded Conductor Aura framing the Center Orchestrator Bot so startup stays silky-smooth
 * with zero eager unused `.glb` parsing on frame 1.
 */
private class ConductorAuraRig(
    val parent: Entity,
    val gyroRoot: Entity,
    val gyroRing1: ModelEntity,
    val gyroRing2: ModelEntity,
    val gyroAccentMat: UnlitMaterial,
    val shockwaveRing: ModelEntity,
    val shockwaveMat: UnlitMaterial,
) {
    var knotRoot: Entity? = null
    var knotMesh: Entity? = null
    var knotCrownRing: ModelEntity? = null
    var knotCrownMat: UnlitMaterial? = null

    var crystalRoot: Entity? = null
    var crystalShards: List<Entity> = emptyList()
    var crystalMat: PhysicallyBasedMaterial? = null

    var monolithRoot: Entity? = null
    var monolithSlabs: List<Entity> = emptyList()
    var monolithAccentMat: PhysicallyBasedMaterial? = null

    fun ensureLoaded(context: Context, style: CoreSculptureOption) {
        when (style) {
            CoreSculptureOption.TORUS_KNOT -> if (knotRoot == null) {
                val root = Entity().apply { setName("aura_knot_root") }
                val mesh = AgentPod3D.loadGlbOrNull(context, AbstractSculptureCatalog.ASSET_TORUS_KNOT)
                    ?: ModelEntity(
                        MeshResource.createTorus(0.044f, 0.036f),
                        PhysicallyBasedMaterial.create().apply {
                            setBaseColor(Color4(0.84f, 0.92f, 1.0f, 1f))
                            setEmissiveColor(Color4(0.32f, 0.44f, 0.62f, 1f))
                            setRoughness(0.14f)
                        },
                    )
                val crownMat = UnlitMaterial.create().apply {
                    setBaseColor(Color4(0.24f, 0.58f, 0.96f, 1f))
                }
                val crown = ModelEntity(MeshResource.createTorus(0.034f, 0.0315f), crownMat)
                root.addChild(mesh)
                root.addChild(crown)
                parent.addChild(root)
                knotRoot = root
                knotMesh = mesh
                knotCrownRing = crown
                knotCrownMat = crownMat
            }

            CoreSculptureOption.CRYSTAL_PRISM -> if (crystalRoot == null) {
                val root = Entity().apply { setName("aura_crystal_root") }
                val mat = PhysicallyBasedMaterial.create().apply {
                    setBaseColor(Color4(0.32f, 0.72f, 1.0f, 1f))
                    setEmissiveColor(Color4(0.28f, 0.64f, 0.96f, 1f))
                    setRoughness(0.08f)
                    setMetallic(0.14f)
                }
                val shards = List(CRYSTAL_SHARDS) { idx ->
                    loadShardOrFallback(context, mat, "aura_crystal_shard_$idx").also { root.addChild(it) }
                }
                parent.addChild(root)
                crystalRoot = root
                crystalShards = shards
                crystalMat = mat
            }

            CoreSculptureOption.MONOLITHS -> if (monolithRoot == null) {
                val root = Entity().apply { setName("aura_monolith_root") }
                val accentMat = PhysicallyBasedMaterial.create().apply {
                    setBaseColor(Color4(0.24f, 0.62f, 0.98f, 1f))
                    setEmissiveColor(Color4(0.20f, 0.56f, 0.92f, 1f))
                    setRoughness(0.14f)
                    setMetallic(0.10f)
                }
                val slabs = List(MONOLITH_COUNT) { idx ->
                    val slab = AgentPod3D.loadGlbOrNull(context, AbstractSculptureCatalog.ASSET_MONOLITH_SLAB)
                        ?: ModelEntity(
                            MeshResource.createBox(Vector3(0.008f, 0.022f, 0.014f), 0.0012f),
                            accentMat,
                        )
                    if (idx % 2 == 1) AgentPod3D.bindMaterialRecursive(slab, accentMat)
                    root.addChild(slab)
                    slab
                }
                parent.addChild(root)
                monolithRoot = root
                monolithSlabs = slabs
                monolithAccentMat = accentMat
            }

            CoreSculptureOption.GYRO_RINGS,
            CoreSculptureOption.AUTO_WORKSPACE,
            -> Unit
        }
    }
}

/**
 * 3D Curved Neural Wire made of chained translucent glass segments + a vivid 5-bead glowing
 * emerald-green (or amber on approval) light-flow comet racing cleanly along the curve.
 */
private class NeuralWireRig(
    val root: Entity,
    val segments: List<ModelEntity>,
    val baseMat: PhysicallyBasedMaterial,
    val photonTrail: List<ModelEntity>,
    val photonTrailMat: UnlitMaterial,
    val photonAura: Entity,
    val photonAuraMat: UnlitMaterial,
)

private class ActiveWirePulse(
    val fromSlot: Int, // -1 = Center Orchestrator, 0..3 = outer slot
    val toSlot: Int,
    var progress: Float = 0f,
    val speed: Float = 0.95f,
    val color: Color4,
    var landed: Boolean = false,
)

private class OrbitSlotRig(
    val pivot: Entity,
    val emptyMarker: ModelEntity,
    val emptyMarkerMaterial: UnlitMaterial,
    val roleHalo: ModelEntity,
    val roleHaloMaterial: UnlitMaterial,
    val roleCrownRoot: Entity,
    val roleCrownRing1: ModelEntity,
    val roleCrownRing2: ModelEntity,
    val roleCrownRingMat: UnlitMaterial,
    val roleCrownSatellites: List<ModelEntity>,
    val roleCrownSatMat: PhysicallyBasedMaterial,
    val statusBeaconRoot: Entity,
    val statusBeaconShard: Entity,
    val statusBeaconRing: ModelEntity,
    val statusBeaconMat: PhysicallyBasedMaterial,
    val statusBeaconRingMat: UnlitMaterial,
    val wireRig: NeuralWireRig,
    var podHandle: AgentPod3DHandle? = null,
    var loadedAssetPath: String? = null,
    var wireGrow: Float = 0f,
    var popScale: Float = 0f,
    var stepBlend: Float = 0f,
    var catchSquish: Float = 0f,
)

/**
 * Living 3D Neural Agent Constellation shared across:
 * 1. Embedded 2D+3D Hub (`SwarmOrbit3DView`)
 * 2. Freestanding Shared Space Desk Sculpture (`SwarmOrbitDeskScreen`)
 * 3. Full Space MR Room Mode (`RoomModeStageScreen`)
 *
 * Architecture:
 * - **Center Orchestrator Bot** (always alive at center = 1-bot minimal config!) framed by a
 *   kinetic Conductor Aura (`Gyro`, `Knot`, `Crystal`, `Monoliths`).
 * - **Dynamic Growing 3D Neural Wires** stretching from the Center Orchestrator to each active
 *   specialist (plus a peer-to-peer synapse wire between Specialist 0 and Specialist 1).
 * - **Traveling Light-Flow Pulses**: glowing photon pearls & dynamically swelling wire waves
 *   carrying live agent-to-agent messages across the network.
 * - **Decision-First Step-Forward & Emerald Celebration Surge**: bots needing human approval
 *   smoothly break formation toward the user with an elastic amber pulsing wire + crystal diamond;
 *   tapping Approve fires emerald light waves down all wires + a synchronized celebration jump!
 */
class SwarmOrbit3DScene private constructor(
    val root: Entity,
    private val orchestratorPivot: Entity,
    private val orchestratorRing: ModelEntity,
    private val orchestratorRingMat: UnlitMaterial,
    private val orchestratorBeaconRoot: Entity,
    private val orchestratorBeaconShard: Entity,
    private val orchestratorBeaconRing: ModelEntity,
    private val auraRig: ConductorAuraRig,
    private val trackRing: ModelEntity,
    private val trackMaterial: UnlitMaterial,
    private val rippleBaseRoot: Entity,
    private val rippleDish: Entity?,
    private val rippleOuterRing: ModelEntity,
    private val peerWireRig: NeuralWireRig,
    private val slotRigs: List<OrbitSlotRig>,
    private val tabletopMode: Boolean,
) {
    private val orbitRadiusX = 0.132f
    private val orbitRadiusZ = if (tabletopMode) 0.132f else 0.062f

    private var orchestratorHandle: AgentPod3DHandle? = null
    private var orchestratorLoadedAsset: String? = null
    private var orchestratorStepBlend = 0f
    private var orchestratorCatchSquish = 0f

    private val activePulses = mutableListOf<ActiveWirePulse>()
    private var peerWireEnergy = 0f
    private var peerWireGrow = 0f

    private var lastClockSec = 0f
    private var ambientPulseCooldown = 1.6f
    private var ambientCursor = 0
    private var lastCelebrationSeq = 0L
    private var lastPulseEventSeq = 0L
    private var celebrationTimer = 0f
    private var shockwaveProgress = 1.1f
    private var auraFlare = 0f
    private var launchElapsedSec = 0f
    private val launchPulseFired = BooleanArray(TeamOrbitHelper.ORBIT_CAPACITY)

    private val livePositions = Array(TeamOrbitHelper.ORBIT_CAPACITY + 1) { WirePoint3f(0f, 0f, 0f) }

    /**
     * Positions the live 3D Orbit anywhere in 3D space (in meters) with adaptive tabletop pitch
     * leveling when lowered toward a desk and subtle tactile drag lift.
     */
    fun applyExternalOffset(pose: OrbitFreePose) {
        if (tabletopMode) return
        val safeX = pose.offsetX.coerceIn(OrbitFreeDragMath.MIN_X, OrbitFreeDragMath.MAX_X)
        val safeY = pose.offsetY.coerceIn(OrbitFreeDragMath.MIN_Y, OrbitFreeDragMath.MAX_Y)
        val safeZ = pose.offsetZ.coerceIn(OrbitFreeDragMath.MIN_Z, OrbitFreeDragMath.MAX_Z)
        val pitch = OrbitFreeDragMath.computeAdaptivePitchDeg(safeY)
        val scale = OrbitFreeDragMath.computeAdaptiveScale(safeZ, pose.isDragging)
        root.components.set(
            TransformComponent(
                Vector3(0f + safeX, 0.008f + safeY, 0.025f + safeZ),
                EulerAngles(pitch, 0f, 0f),
                Vector3(scale, scale, scale),
            )
        )
    }

    fun update(
        context: Context,
        orbitAngleRad: Float,
        clockSec: Float,
        slots: List<OrbitSlotAssignment?>,
        agentsById: Map<String, AgentSession>,
        focusedSlotIndex: Int?,
        selectedBotStyle: BotStyleOption,
        activeCore: CoreSculptureOption,
        isTeamRunning: Boolean,
        isDragHovering: Boolean,
        showThoughtShards: Boolean,
        showRoleHalos: Boolean,
        showRippleBase: Boolean,
        celebrationSeq: Long = 0L,
        pulseEvent: NeuralPulseEvent? = null,
        lowQuotaSlotIndex: Int = -2,
        quotaHealth: QuotaHealth = QuotaHealth.HEALTHY,
        launchElapsedSec: Float? = null,
        freePose: OrbitFreePose = OrbitFreePose(),
    ) {
        applyExternalOffset(freePose)
        val dt = (clockSec - lastClockSec).coerceIn(0.004f, 0.10f)
        lastClockSec = clockSec

        val effectiveLaunchSec = if (launchElapsedSec != null) {
            launchElapsedSec.coerceIn(0f, SpatialLaunchAnimator.LAUNCH_DURATION_SEC)
        } else {
            if (this.launchElapsedSec < SpatialLaunchAnimator.LAUNCH_DURATION_SEC) {
                this.launchElapsedSec = (this.launchElapsedSec + dt).coerceAtMost(SpatialLaunchAnimator.LAUNCH_DURATION_SEC)
            }
            this.launchElapsedSec
        }
        val launchFrame = SpatialLaunchAnimator.evaluate(effectiveLaunchSec)

        // 0. React to global Approve celebration trigger & explicit neural pulse events
        if (celebrationSeq > lastCelebrationSeq) {
            lastCelebrationSeq = celebrationSeq
            celebrationTimer = 2.15f
            shockwaveProgress = 0f
            auraFlare = 1.0f
            val emerald = Color4(0.14f, 0.88f, 0.56f, 1f)
            for (i in 0 until TeamOrbitHelper.ORBIT_CAPACITY) {
                if (slots.getOrNull(i) != null) {
                    activePulses.add(
                        ActiveWirePulse(
                            fromSlot = -1,
                            toSlot = i,
                            progress = -(i * 0.07f),
                            speed = 1.15f,
                            color = emerald,
                        )
                    )
                }
            }
        }
        if (pulseEvent != null && pulseEvent.seq > lastPulseEventSeq) {
            lastPulseEventSeq = pulseEvent.seq
            activePulses.add(
                ActiveWirePulse(
                    fromSlot = pulseEvent.fromSlot,
                    toSlot = pulseEvent.toSlot,
                    progress = 0f,
                    speed = 0.96f,
                    color = pulseEvent.accentRgb.toColor4(),
                )
            )
            if (pulseEvent.fromSlot >= 0 && pulseEvent.toSlot >= 0) {
                peerWireEnergy = 1.0f
            }
        }

        if (celebrationTimer > 0f) celebrationTimer = max(0f, celebrationTimer - dt)
        if (auraFlare > 0f) auraFlare = max(0f, auraFlare - dt * 0.85f)
        if (shockwaveProgress < 1.05f) shockwaveProgress += dt * 1.15f

        val occupiedIndices = slots.indices.filter { slots[it] != null }
        val hasWorkers = occupiedIndices.isNotEmpty()

        // Fire staggered emerald wake-up pulses along active neural wires during the launch expansion
        if (!launchFrame.isComplete) {
            val wakeEmerald = Color4(0.10f, 0.94f, 0.52f, 1f)
            for (i in occupiedIndices) {
                if (!launchPulseFired[i] && SpatialLaunchAnimator.slotWireCap(effectiveLaunchSec, i) >= 0.42f) {
                    launchPulseFired[i] = true
                    activePulses.add(
                        ActiveWirePulse(
                            fromSlot = -1,
                            toSlot = i,
                            progress = 0f,
                            speed = 1.18f,
                            color = wakeEmerald,
                        )
                    )
                }
            }
        }

        // Determine which bot (if any) needs user attention right now (NEEDS_APPROVAL, ERROR, or low quota)
        val slotStatuses = List(TeamOrbitHelper.ORBIT_CAPACITY) { i ->
            val slot = slots.getOrNull(i)
            if (slot == null) {
                null
            } else {
                slot.boundAgentId?.let { agentsById[it]?.status }
                    ?: if (isTeamRunning) AgentStatus.RUNNING else AgentStatus.IDLE
            }
        }
        val anyApprovalGlobal = agentsById.values.any { it.status == AgentStatus.NEEDS_APPROVAL }
        val anyErrorGlobal = agentsById.values.any { it.status == AgentStatus.ERROR }
        val decisionStepSlotIdx = NeuralSwarmMath.selectAttentionSlot(
            slotStatuses = slotStatuses,
            focusedSlotIndex = focusedSlotIndex,
            hasWorkers = hasWorkers,
            anyApproval = anyApprovalGlobal,
            anyError = anyErrorGlobal,
            lowQuotaSlotIndex = lowQuotaSlotIndex,
        )
        val soloApproval = decisionStepSlotIdx == -1 && anyApprovalGlobal
        val soloError = decisionStepSlotIdx == -1 && !anyApprovalGlobal && anyErrorGlobal
        val approachingSlotStatus = decisionStepSlotIdx.takeIf { it in slotStatuses.indices }?.let { slotStatuses[it] }
        val isApproachError = soloError || approachingSlotStatus == AgentStatus.ERROR
        val isApproachApproval = soloApproval || approachingSlotStatus == AgentStatus.NEEDS_APPROVAL

        val anyDecisionStep = decisionStepSlotIdx >= -1
        val accentColor = when {
            isDragHovering -> Color4(0.06f, 0.78f, 0.96f, 1f)
            isApproachError -> Color4(0.95f, 0.30f, 0.30f, 1f)
            isApproachApproval -> Color4(0.96f, 0.62f, 0.14f, 1f)
            quotaHealth == QuotaHealth.CRITICAL || quotaHealth == QuotaHealth.EXHAUSTED ->
                Color4(0.96f, 0.44f, 0.24f, 1f)
            quotaHealth == QuotaHealth.WARNING ->
                Color4(0.96f, 0.66f, 0.18f, 1f)
            auraFlare > 0.05f -> Color4(0.14f, 0.86f, 0.56f, 1f)
            isTeamRunning -> Color4(0.12f, 0.76f, 0.58f, 1f)
            else -> Color4(0.24f, 0.54f, 0.94f, 1f)
        }

        // Ambient living neural light-flow pulses when active agents are collaborating
        ambientPulseCooldown -= dt
        if (showThoughtShards && ambientPulseCooldown <= 0f && !anyDecisionStep && celebrationTimer <= 0f && occupiedIndices.isNotEmpty()) {
            ambientPulseCooldown = if (isTeamRunning) 2.2f else 3.8f
            val slotI = occupiedIndices[ambientCursor % occupiedIndices.size]
            val slot = slots[slotI]
            val bound = slot?.boundAgentId?.let { agentsById[it] }
            val sendOut = (ambientCursor % 2 == 0)
            ambientCursor++
            if (slot != null) {
                val from = if (sendOut) -1 else slotI
                val to = if (sendOut) slotI else -1
                // Vivid, crystal-clear emerald green light flow so signals pop cleanly on Cloud Crystal glass!
                val col = Color4(0.10f, 0.94f, 0.52f, 1f)
                activePulses.add(ActiveWirePulse(fromSlot = from, toSlot = to, progress = 0f, speed = 0.88f, color = col))
                val route = if (sendOut) {
                    "Orchestrator ──⚡──▶ ${slot.role.displayName}"
                } else {
                    "${slot.role.displayName} ──⚡──▶ Orchestrator"
                }
                val body = bound?.currentTask?.take(46)
                    ?: if (sendOut) "delegating ${slot.role.displayName.lowercase()} subtask" else "reporting progress ✓"
                NeuralChoreographyController.publishMessage(
                    routeLabel = route,
                    body = body,
                    accentHex = 0xFF16A34AL,
                )
            }
        }

        // Subtle outer track ring (hidden during 3D-only solo intro; blooms once window expands!)
        val showOrbitRing = launchFrame.windowGlassAlpha > 0.01f
        trackRing.enabled = showOrbitRing && (hasWorkers || isDragHovering || quotaHealth != QuotaHealth.HEALTHY)
        trackMaterial.setBaseColor(accentColor)

        // 1. Update Center Orchestrator Bot (Always Alive — Exclusive Hero 3D Model!)
        val usedModels = mutableSetOf<String>()
        val orchAsset = BotStyleCatalog.resolveOrchestratorAssetPath(selectedBotStyle)
        usedModels.add(orchAsset)
        val orchStatus = when {
            soloApproval -> AgentStatus.NEEDS_APPROVAL
            soloError -> AgentStatus.ERROR
            isTeamRunning -> AgentStatus.RUNNING
            else -> AgentStatus.IDLE
        }
        if (orchestratorHandle == null || orchestratorLoadedAsset != orchAsset) {
            orchestratorHandle?.root?.let { old ->
                old.removeFromParent()
                old.destroy(true)
            }
            val created = AgentPod3D.createPod(
                context = context,
                initialStatus = orchStatus,
                scale = 0.54f,
                assetPath = orchAsset,
            )
            orchestratorPivot.addChild(created.root)
            orchestratorHandle = created
            orchestratorLoadedAsset = orchAsset
        }

        val blendStep = (dt * 5.0f).coerceAtMost(1f)
        val clampedFreeOffsetZ = freePose.offsetZ.coerceIn(OrbitFreeDragMath.MIN_Z, OrbitFreeDragMath.MAX_Z)
        val orchApproach = NeuralSwarmMath.computeStuckApproachPose(tabletopMode = tabletopMode, isOrchestrator = true)
        val subApproach = NeuralSwarmMath.computeStuckApproachPose(tabletopMode = tabletopMode, isOrchestrator = false)
        val safeOrchApproachZ = if (tabletopMode) {
            orchApproach.targetZ
        } else {
            NeuralSwarmMath.clampHubApproachZ(orchApproach.targetZ, clampedFreeOffsetZ)
        }
        val safeSubApproachZ = if (tabletopMode) {
            subApproach.targetZ
        } else {
            NeuralSwarmMath.clampHubApproachZ(subApproach.targetZ, clampedFreeOffsetZ)
        }

        val wantOrchStep = if (decisionStepSlotIdx == -1) 1f else 0f
        orchestratorStepBlend += (wantOrchStep - orchestratorStepBlend) * blendStep
        if (orchestratorCatchSquish > 0f) orchestratorCatchSquish = max(0f, orchestratorCatchSquish - dt * 3.2f)

        val baseCenterY = (if (tabletopMode) 0.044f else 0.022f) + sin(clockSec * 1.8f) * 0.0045f
        val stepBounce = abs(sin(clockSec * 4.8f)) * 0.015f
        var orchY = baseCenterY * (1f - orchestratorStepBlend) + (baseCenterY + orchApproach.liftY + stepBounce) * orchestratorStepBlend + launchFrame.orchestratorRiseY
        val orchZ = safeOrchApproachZ * orchestratorStepBlend

        var celSpin = 0f
        var celScaleY = 1f
        var celScaleXZ = 1f
        if (celebrationTimer > 0f) {
            val elapsed = 2.15f - celebrationTimer
            val wave = sin(elapsed * PI.toFloat() * 2.6f)
            val jumpArc = max(0f, wave)
            orchY += jumpArc * 0.048f * (celebrationTimer.coerceAtMost(1f))
            celSpin = jumpArc * 360f
            celScaleY = 1f + wave * 0.15f
            celScaleXZ = 1f - wave * 0.08f
        }
        val orchSquishY = 1f - sin(orchestratorCatchSquish * PI.toFloat()) * 0.16f
        val orchSquishXZ = 1f + sin(orchestratorCatchSquish * PI.toFloat()) * 0.12f

        val orchWorldPos = WirePoint3f(0f, orchY, orchZ)
        livePositions[0] = orchWorldPos

        orchestratorPivot.components.set(
            TransformComponent(Vector3(0f, orchY, orchZ), EulerAngles(0f, 0f, 0f), Vector3(1f, 1f, 1f))
        )
        val orchHandle = orchestratorHandle!!
        orchHandle.updateStatus(orchStatus)
        orchHandle.animateLife(timeSec = clockSec, status = orchStatus, phaseOffset = 0.2f)

        // Orchestrator turns toward active approval/low-quota bot or active outgoing delegation wire!
        val orchYaw = when {
            orchestratorStepBlend > 0.25f -> sin(clockSec * 3.2f) * 8f
            decisionStepSlotIdx >= 0 -> NeuralSwarmMath.yawDegreesFacing(orchWorldPos, livePositions[decisionStepSlotIdx + 1])
            else -> {
                val outPulse = activePulses.firstOrNull { it.fromSlot == -1 && it.progress in 0f..0.75f }
                if (outPulse != null && outPulse.toSlot >= 0) {
                    NeuralSwarmMath.yawDegreesFacing(orchWorldPos, livePositions[outPulse.toSlot + 1])
                } else {
                    sin(clockSec * 0.7f) * 16f
                }
            }
        }
        val orchScale = (0.54f + orchestratorStepBlend * orchApproach.scaleBonus) * launchFrame.orchestratorScale
        val orchRestPitch = if (tabletopMode) -4f else -14f
        val orchPitch = orchRestPitch * (1f - orchestratorStepBlend) + orchApproach.lookPitchDeg * orchestratorStepBlend
        orchHandle.root.components.set(
            TransformComponent(
                Vector3(0f, 0.008f, 0f),
                EulerAngles(orchPitch, orchYaw + celSpin, 0f),
                Vector3(orchScale * celScaleXZ * orchSquishXZ, orchScale * celScaleY * orchSquishY, orchScale * celScaleXZ * orchSquishXZ),
            )
        )
        // Keep every bot pure and minimal: hide all extra upper halos, beacons, and bottom rings.
        orchestratorRing.enabled = false
        orchestratorBeaconRoot.enabled = false

        // Keep the Center Orchestrator silhouette clean & uncluttered (no upper/lower ring clutter).
        auraRig.gyroRoot.enabled = false
        auraRig.knotRoot?.enabled = false
        auraRig.crystalRoot?.enabled = false
        auraRig.monolithRoot?.enabled = false

        // Expanding Emerald Shockwave Ring on Approve or Spatial Launch wake-up sweep
        val activeShockwave = when {
            shockwaveProgress < 1.0f -> shockwaveProgress
            launchFrame.wakeShockwaveProgress in 0.01f..0.99f -> launchFrame.wakeShockwaveProgress
            else -> 1.1f
        }
        auraRig.shockwaveRing.enabled = activeShockwave < 1.0f
        if (activeShockwave < 1.0f) {
            val sr = 0.55f + activeShockwave * 2.6f
            auraRig.shockwaveRing.components.set(
                TransformComponent(Vector3(0f, baseCenterY, 0f), EulerAngles(0f, 0f, 0f), Vector3(sr, 1f, if (tabletopMode) sr else sr * 0.52f))
            )
        }

        // 3. Translucent Cloud Crystal Ripple Pedestal
        rippleBaseRoot.enabled = showRippleBase
        if (showRippleBase) {
            val swayYaw = sin(clockSec * 0.45f) * 6.0f
            val baseY = if (tabletopMode) 0.006f else -0.028f
            val rs = launchFrame.rippleScale
            rippleDish?.components?.set(
                TransformComponent(Vector3(0f, baseY, 0f), EulerAngles(0f, swayYaw, 0f), Vector3(rs, rs, (if (tabletopMode) 1.95f else 1.0f) * rs))
            )
            rippleOuterRing.components.set(
                TransformComponent(Vector3(0f, baseY - 0.005f, 0f), EulerAngles(0f, -swayYaw * 0.6f, 0f), Vector3(rs, rs, (if (tabletopMode) 1.0f else 0.51f) * rs))
            )
        }

        // 4. Update Outer 4 Specialist Slots (Dynamic Pop-In + Approval Step-Forward + Celebration!)
        val baseBotLiftY = if (tabletopMode) 0.032f else 0.0f
        for (i in 0 until TeamOrbitHelper.ORBIT_CAPACITY) {
            val slotRig = slotRigs[i]
            val assignment = slots.getOrNull(i)
            val bobY = baseBotLiftY + sin(orbitAngleRad * 2f + i * 1.57f) * 0.0065f
            val orbPos = TeamOrbitHelper.computeOrbitLocalPosition(
                slotIndex = i,
                totalSlots = TeamOrbitHelper.ORBIT_CAPACITY,
                angleRad = orbitAngleRad,
                radiusX = orbitRadiusX,
                radiusZ = orbitRadiusZ,
                bobY = bobY,
            )

            if (assignment == null) {
                slotRig.wireGrow = max(0f, slotRig.wireGrow - dt * 3.0f)
                slotRig.popScale = max(0f, slotRig.popScale - dt * 3.5f)
                slotRig.stepBlend = max(0f, slotRig.stepBlend - dt * 3.5f)
                slotRig.emptyMarker.enabled = showOrbitRing && (isDragHovering || hasWorkers)
                slotRig.roleHalo.enabled = false
                slotRig.roleCrownRoot.enabled = false
                slotRig.statusBeaconRoot.enabled = false
                slotRig.podHandle?.root?.enabled = false

                livePositions[i + 1] = WirePoint3f(orbPos.x, orbPos.y, orbPos.z)
                slotRig.pivot.components.set(
                    TransformComponent(Vector3(orbPos.x, orbPos.y, orbPos.z), EulerAngles(0f, 0f, 0f), Vector3(1f, 1f, 1f))
                )
                val padColor = if (isDragHovering) Color4(0.08f, 0.82f, 0.98f, 1f) else Color4(0.46f, 0.58f, 0.74f, 1f)
                slotRig.emptyMarkerMaterial.setBaseColor(padColor)
                val padScale = if (isDragHovering) 1.22f else 0.92f
                slotRig.emptyMarker.components.set(
                    TransformComponent(Vector3(0f, -0.010f, 0f), EulerAngles(0f, orbitAngleRad * 28f, 0f), Vector3(padScale, padScale, padScale))
                )
                slotRig.wireRig.root.enabled = false
                continue
            }

            // Smoothly grow neural wire outward from Center Orchestrator (staggered during launch),
            // then pop specialist bot in!
            val launchWireCap = SpatialLaunchAnimator.slotWireCap(effectiveLaunchSec, i)
            val slotLaunchScale = SpatialLaunchAnimator.slotBotSpringScale(effectiveLaunchSec, i)
            if (!launchFrame.isComplete) {
                slotRig.wireGrow = launchWireCap
                if (slotLaunchScale >= 0.99f) slotRig.popScale = 1f
            } else {
                slotRig.wireGrow = (slotRig.wireGrow + dt * 2.4f).coerceAtMost(1f)
                if (slotRig.wireGrow > 0.55f) {
                    slotRig.popScale += (1f - slotRig.popScale) * 0.16f
                }
            }
            if (slotRig.catchSquish > 0f) slotRig.catchSquish = max(0f, slotRig.catchSquish - dt * 3.2f)

            val boundAgent = assignment.boundAgentId?.let { agentsById[it] }
            val liveStatus = boundAgent?.status
                ?: if (isTeamRunning) AgentStatus.RUNNING else AgentStatus.IDLE

            // Break formation & swim right up close toward the user's face when NEEDS_APPROVAL, ERROR, or low quota!
            val wantStep = if (decisionStepSlotIdx == i) 1f else 0f
            slotRig.stepBlend += (wantStep - slotRig.stepBlend) * blendStep
            val px = orbPos.x * (1f - slotRig.stepBlend)
            val pz = orbPos.z * (1f - slotRig.stepBlend) + safeSubApproachZ * slotRig.stepBlend
            var py = orbPos.y * (1f - slotRig.stepBlend) + (baseCenterY + subApproach.liftY + stepBounce) * slotRig.stepBlend
            if (celebrationTimer > 0f) {
                val elapsed = 2.15f - celebrationTimer
                val wave = sin(elapsed * PI.toFloat() * 2.6f)
                py += max(0f, wave) * 0.042f * (celebrationTimer.coerceAtMost(1f))
            }

            val botWorldPos = WirePoint3f(px, py + 0.014f, pz)
            livePositions[i + 1] = botWorldPos
            slotRig.pivot.components.set(
                TransformComponent(Vector3(px, py, pz), EulerAngles(0f, 0f, 0f), Vector3(1f, 1f, 1f))
            )

            slotRig.emptyMarker.enabled = false
            // Keep specialist bots ultra-clean: no extra bottom ring, upper crown, or floating beacon.
            slotRig.roleHalo.enabled = false
            slotRig.roleCrownRoot.enabled = false
            slotRig.statusBeaconRoot.enabled = false

            val desiredAsset = if (assignment.botAssetPath != null && assignment.botAssetPath !in usedModels) {
                usedModels.add(assignment.botAssetPath)
                assignment.botAssetPath
            } else {
                BotStyleCatalog.resolveUniqueSubagentAssetPath(
                    selectedStyle = selectedBotStyle,
                    role = assignment.role,
                    usedAssets = usedModels,
                    agentId = boundAgent?.id,
                    agentName = boundAgent?.name,
                    agentRole = boundAgent?.role,
                )
            }
            if (slotRig.podHandle == null || slotRig.loadedAssetPath != desiredAsset) {
                slotRig.podHandle?.root?.let { oldRoot ->
                    oldRoot.removeFromParent()
                    oldRoot.destroy(true)
                }
                val created = AgentPod3D.createPod(
                    context = context,
                    initialStatus = liveStatus,
                    scale = 0.42f,
                    assetPath = desiredAsset,
                )
                slotRig.pivot.addChild(created.root)
                slotRig.podHandle = created
                slotRig.loadedAssetPath = desiredAsset
            }

            val handle = slotRig.podHandle!!
            handle.root.enabled = launchFrame.isComplete || slotLaunchScale > 0.02f
            handle.updateStatus(liveStatus)
            handle.animateLife(timeSec = clockSec, status = liveStatus, phaseOffset = (i + 1) * 1.15f)

            val isFocused = focusedSlotIndex == i
            val baseBotScale = (if (isFocused) 0.48f else 0.42f) + slotRig.stepBlend * subApproach.scaleBonus
            val finalPop = if (launchFrame.isComplete) {
                slotRig.popScale.coerceAtLeast(0.02f)
            } else {
                slotLaunchScale.coerceAtLeast(0.01f)
            }
            val sqY = 1f - sin(slotRig.catchSquish * PI.toFloat()) * 0.17f
            val sqXZ = 1f + sin(slotRig.catchSquish * PI.toFloat()) * 0.13f

            val yaw = when {
                slotRig.stepBlend > 0.25f -> sin(clockSec * 3.4f) * 8f
                decisionStepSlotIdx >= -1 && decisionStepSlotIdx != i -> {
                    val targetPos = if (decisionStepSlotIdx == -1) orchWorldPos else livePositions[decisionStepSlotIdx + 1]
                    NeuralSwarmMath.yawDegreesFacing(botWorldPos, targetPos)
                }
                else -> if (tabletopMode) {
                    -((orbitAngleRad + i * PI.toFloat() * 0.5f) * 180f / PI.toFloat()) + 90f
                } else {
                    sin(orbitAngleRad + i * 1.57f) * 14f
                }
            }
            val subRestPitch = if (tabletopMode) -4f else -15f
            val subPitch = subRestPitch * (1f - slotRig.stepBlend) + subApproach.lookPitchDeg * slotRig.stepBlend
            handle.root.components.set(
                TransformComponent(
                    Vector3(0f, 0.015f, 0f),
                    EulerAngles(subPitch, yaw + celSpin, 0f),
                    Vector3(baseBotScale * finalPop * celScaleXZ * sqXZ, baseBotScale * finalPop * celScaleY * sqY, baseBotScale * finalPop * celScaleXZ * sqXZ),
                )
            )
        }

        // 5. Advance Active Neural Light Pulses & Trigger Destination Catch-Squish
        val iter = activePulses.iterator()
        while (iter.hasNext()) {
            val p = iter.next()
            p.progress += dt * p.speed
            if (p.progress >= 0.97f && !p.landed) {
                p.landed = true
                if (p.toSlot == -1) {
                    orchestratorCatchSquish = 1.0f
                    auraFlare = max(auraFlare, 0.68f)
                } else if (p.toSlot in slotRigs.indices) {
                    slotRigs[p.toSlot].catchSquish = 1.0f
                }
            }
            if (p.progress >= 1.05f) iter.remove()
        }

        // 6. Render Curved 3D Neural Wires + Traveling Light Waves (Center <-> Each Active Specialist)
        val archH = if (tabletopMode) 0.028f else 0.022f
        for (i in 0 until TeamOrbitHelper.ORBIT_CAPACITY) {
            val slotRig = slotRigs[i]
            val visible = showThoughtShards && slots.getOrNull(i) != null && slotRig.wireGrow > 0.02f
            slotRig.wireRig.root.enabled = visible
            if (!visible) continue

            val isApprovalWire = (decisionStepSlotIdx == i)
            val isErrorWire = isApprovalWire && slotStatuses[i] == AgentStatus.ERROR
            val pOut = activePulses.firstOrNull { it.fromSlot == -1 && it.toSlot == i && it.progress in 0f..1f }
            val pIn = activePulses.firstOrNull { it.fromSlot == i && it.toSlot == -1 && it.progress in 0f..1f }

            val pulseU: Float?
            val pulseDir: Float // +1 = Orchestrator -> Specialist, -1 = Specialist -> Orchestrator
            val pulseCol: Color4
            when {
                pOut != null -> {
                    pulseU = pOut.progress
                    pulseDir = 1f
                    pulseCol = pOut.color
                }
                pIn != null -> {
                    pulseU = 1f - pIn.progress
                    pulseDir = -1f
                    pulseCol = pIn.color
                }
                isErrorWire -> {
                    // Continuous coral-red light pulse when an agent is stuck on an ERROR!
                    pulseU = (clockSec * 1.15f) % 1f
                    pulseDir = 1f
                    pulseCol = Color4(0.96f, 0.28f, 0.28f, 1f)
                }
                isApprovalWire -> {
                    // Continuous warm amber light wave surging back & forth while awaiting decision!
                    pulseU = (clockSec * 1.05f) % 1f
                    pulseDir = 1f
                    pulseCol = Color4(1.0f, 0.68f, 0.12f, 1f)
                }
                else -> {
                    pulseU = null
                    pulseDir = 1f
                    pulseCol = Color4(0.10f, 0.94f, 0.52f, 1f)
                }
            }

            // Clean neutral-crystal base fiber so the vivid green / amber / coral-red light stream pops!
            val baseWireCol = when {
                isErrorWire -> Color4(0.95f, 0.30f, 0.30f, 0.74f)
                isApprovalWire -> Color4(0.98f, 0.66f, 0.16f, 0.72f)
                else -> Color4(0.62f, 0.76f, 0.92f, 0.42f)
            }
            updateNeuralWireRig(
                wire = slotRig.wireRig,
                p0 = orchWorldPos,
                p1 = livePositions[i + 1],
                archHeight = archH,
                grow = slotRig.wireGrow,
                baseColor = baseWireCol,
                baseOpacity = if (isApprovalWire) 0.72f else 0.42f,
                pulseAlong = pulseU,
                pulseDir = pulseDir,
                pulseColor = pulseCol,
                clockSec = clockSec,
            )
        }

        // 7. Peer-to-Peer Synapse Wire (Specialist 0 <-> Specialist 1 when active)
        val peerBothOn = showThoughtShards && slots.getOrNull(0) != null && slots.getOrNull(1) != null
        if (peerBothOn && peerWireEnergy > 0.02f) {
            peerWireGrow = (peerWireGrow + dt * 2.5f).coerceAtMost(1f)
            peerWireEnergy = max(0.24f, peerWireEnergy - dt * 0.08f)
            peerWireRig.root.enabled = true
            val pAB = activePulses.firstOrNull { it.fromSlot == 0 && it.toSlot == 1 && it.progress in 0f..1f }
            val pBA = activePulses.firstOrNull { it.fromSlot == 1 && it.toSlot == 0 && it.progress in 0f..1f }
            val peerU = pAB?.progress ?: pBA?.let { 1f - it.progress }
            val peerDir = if (pBA != null) -1f else 1f
            val peerCol = pAB?.color ?: pBA?.color ?: Color4(0.10f, 0.94f, 0.52f, 1f)
            updateNeuralWireRig(
                wire = peerWireRig,
                p0 = livePositions[1],
                p1 = livePositions[2],
                archHeight = archH * 1.85f,
                grow = peerWireGrow,
                baseColor = Color4(0.62f, 0.76f, 0.92f, 0.44f),
                baseOpacity = 0.44f,
                pulseAlong = peerU,
                pulseDir = peerDir,
                pulseColor = peerCol,
                clockSec = clockSec,
            )
        } else {
            peerWireRig.root.enabled = false
            peerWireGrow = 0f
        }
    }

    companion object {
        fun create(
            context: Context,
            tabletopMode: Boolean,
            scale: Float = 1.0f,
            attachLights: Boolean = true,
            initialOrchestratorAsset: String? = null,
        ): SwarmOrbit3DScene {
            val orbitRoot = Entity().apply {
                setName(if (tabletopMode) "swarm_orbit_tabletop_root" else "swarm_orbit_root")
                components.set(
                    TransformComponent(
                        if (tabletopMode) Vector3(0f, 0f, 0f) else Vector3(0f, 0.008f, 0.025f),
                        if (tabletopMode) EulerAngles(0f, 0f, 0f) else EulerAngles(18f, 0f, 0f),
                        Vector3(scale, scale, scale),
                    )
                )
                // Enable PICO OS 6.3 native 3D spatial hand-pinch & ray-drag hit testing directly on the 3D Orbit
                components.set(InteractableComponent())
                components.set(
                    CollisionComponent(
                        collisionShape = listOf(ShapeResource.createSphere(0.18f)),
                        physicsMaterial = PhysicsMaterialResource(),
                    )
                )
            }

            // Center Orchestrator Bot Pivot + Conductor Ring + Approval Beacon
            val orchestratorPivot = Entity().apply { setName("center_orchestrator_pivot") }
            val orchRingMat = UnlitMaterial.create().apply {
                setBaseColor(Color4(0.24f, 0.58f, 0.98f, 1f))
            }
            val orchestratorRing = ModelEntity(
                MeshResource.createTorus(outerRingRadius = 0.044f, innerRingRadius = 0.039f),
                orchRingMat,
            ).apply {
                setName("orchestrator_conductor_ring")
                enabled = false
            }
            orchestratorPivot.addChild(orchestratorRing)

            val orchBeaconRoot = Entity().apply {
                setName("orchestrator_approval_beacon")
                enabled = false
            }
            val orchBeaconMat = PhysicallyBasedMaterial.create().apply {
                setBaseColor(Color4(0.99f, 0.64f, 0.12f, 1f))
                setEmissiveColor(Color4(0.95f, 0.56f, 0.08f, 1f))
                setRoughness(0.10f)
            }
            val orchBeaconShard = loadShardOrFallback(context, orchBeaconMat, "orch_beacon_shard")
            val orchBeaconRing = ModelEntity(
                MeshResource.createTorus(0.019f, 0.0165f),
                UnlitMaterial.create().apply { setBaseColor(Color4(0.99f, 0.64f, 0.12f, 1f)) },
            )
            orchBeaconRoot.addChild(orchBeaconShard)
            orchBeaconRoot.addChild(orchBeaconRing)
            orchestratorPivot.addChild(orchBeaconRoot)
            orbitRoot.addChild(orchestratorPivot)

            // Instant zero-GLB Gyro Conductor Aura + Expanding Emerald Shockwave Ring
            val gyroRoot = Entity().apply {
                setName("aura_gyro_root")
                enabled = false
            }
            val gyroPorcelainMat = UnlitMaterial.create().apply { setBaseColor(Color4(0.92f, 0.96f, 1.0f, 1f)) }
            val gyroAccentMat = UnlitMaterial.create().apply { setBaseColor(Color4(0.24f, 0.58f, 0.98f, 1f)) }
            val gyroRing1 = ModelEntity(MeshResource.createTorus(0.056f, 0.0535f), gyroPorcelainMat)
            val gyroRing2 = ModelEntity(MeshResource.createTorus(0.066f, 0.0635f), gyroAccentMat)
            gyroRoot.addChild(gyroRing1)
            gyroRoot.addChild(gyroRing2)
            orbitRoot.addChild(gyroRoot)

            val shockwaveMat = UnlitMaterial.create().apply { setBaseColor(Color4(0.16f, 0.88f, 0.58f, 1f)) }
            val shockwaveRing = ModelEntity(MeshResource.createTorus(0.058f, 0.0545f), shockwaveMat).apply {
                setName("approval_shockwave_ring")
                enabled = false
            }
            orbitRoot.addChild(shockwaveRing)

            val auraRig = ConductorAuraRig(
                parent = orbitRoot,
                gyroRoot = gyroRoot,
                gyroRing1 = gyroRing1,
                gyroRing2 = gyroRing2,
                gyroAccentMat = gyroAccentMat,
                shockwaveRing = shockwaveRing,
                shockwaveMat = shockwaveMat,
            )

            // Outer Track Ring
            val trackMaterial = UnlitMaterial.create().apply { setBaseColor(Color4(0.24f, 0.54f, 0.94f, 1f)) }
            val trackRing = ModelEntity(
                MeshResource.createTorus(outerRingRadius = 0.135f, innerRingRadius = 0.130f),
                trackMaterial,
            ).apply {
                setName("orbit_track_ring")
                enabled = false
                components.set(
                    TransformComponent(
                        Vector3(0f, if (tabletopMode) 0.018f else -0.012f, 0f),
                        EulerAngles(0f, 0f, 0f),
                        Vector3(1.0f, 1.0f, if (tabletopMode) 1.0f else 0.46f),
                    )
                )
            }
            orbitRoot.addChild(trackRing)

            // Translucent Cloud Crystal Topographic Ripple Base
            val rippleBaseRoot = Entity().apply { setName("ripple_base_root") }
            val rippleMat = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(0.88f, 0.94f, 1.0f, 0.46f))
                setEmissiveColor(Color4(0.32f, 0.46f, 0.66f, 1.0f))
                setRoughness(0.14f)
                setMetallic(0.08f)
                setOpacity(0.46f)
                setDepthWrite(false)
            }
            val rippleDish = AgentPod3D.loadGlbOrNull(context, AbstractSculptureCatalog.ASSET_RIPPLE_BASE)?.apply {
                setName("ripple_base_dish")
                AgentPod3D.bindMaterialRecursive(this, rippleMat)
                rippleBaseRoot.addChild(this)
            }
            val rippleOuterRing = ModelEntity(
                MeshResource.createTorus(outerRingRadius = 0.168f, innerRingRadius = 0.165f),
                UnlitMaterial.create().apply { setBaseColor(Color4(0.76f, 0.88f, 1.0f, 1f)) },
            ).apply { setName("ripple_outer_ring") }
            rippleBaseRoot.addChild(rippleOuterRing)
            orbitRoot.addChild(rippleBaseRoot)

            // Shared cylinder mesh for all neural wire segments — SDK 6.3.4 takes (height, radius)!
            val wireSegMesh = MeshResource.createCylinder(height = 1.0f, radius = 0.0022f)
            val photonSphereMesh = MeshResource.createSphere(0.0076f)

            val peerWireRig = createNeuralWireRig(context, orbitRoot, wireSegMesh, photonSphereMesh, "peer_wire_0_1")

            // 4 Outer Specialist Slots + Individual Neural Wires to Center Orchestrator
            val slotRigs = List(TeamOrbitHelper.ORBIT_CAPACITY) { idx ->
                val pivot = Entity().apply { setName("orbit_slot_$idx") }
                val emptyMat = UnlitMaterial.create().apply { setBaseColor(Color4(0.46f, 0.58f, 0.74f, 1f)) }
                val emptyMarker = ModelEntity(MeshResource.createTorus(0.023f, 0.0185f), emptyMat).apply {
                    setName("orbit_slot_empty_$idx")
                }

                val roleHaloMat = UnlitMaterial.create().apply { setBaseColor(Color4(0.20f, 0.75f, 0.95f, 1f)) }
                val roleHalo = ModelEntity(MeshResource.createTorus(0.034f, 0.0295f), roleHaloMat).apply {
                    setName("orbit_slot_role_halo_$idx")
                    enabled = false
                }

                val roleCrownRoot = Entity().apply { setName("orbit_slot_crown_$idx"); enabled = false }
                val roleCrownRingMat = UnlitMaterial.create().apply { setBaseColor(Color4(0.20f, 0.75f, 0.95f, 1f)) }
                val roleCrownRing1 = ModelEntity(MeshResource.createTorus(0.018f, 0.0162f), roleCrownRingMat)
                val roleCrownRing2 = ModelEntity(MeshResource.createTorus(0.0145f, 0.0128f), roleCrownRingMat)
                val roleCrownSatMat = PhysicallyBasedMaterial.create().apply {
                    setBaseColor(Color4(0.20f, 0.75f, 0.95f, 1f))
                    setEmissiveColor(Color4(0.18f, 0.65f, 0.85f, 1f))
                    setRoughness(0.14f)
                }
                val roleCrownSatellites = List(3) { sIdx ->
                    ModelEntity(MeshResource.createBox(Vector3(0.0052f, 0.0052f, 0.0052f), 0.001f), roleCrownSatMat).apply {
                        setName("crown_sat_${idx}_$sIdx")
                    }
                }
                roleCrownRoot.addChild(roleCrownRing1)
                roleCrownRoot.addChild(roleCrownRing2)
                roleCrownSatellites.forEach { roleCrownRoot.addChild(it) }

                val statusBeaconRoot = Entity().apply { setName("status_beacon_$idx"); enabled = false }
                val statusBeaconMat = PhysicallyBasedMaterial.create().apply {
                    setBaseColor(Color4(0.99f, 0.64f, 0.12f, 1f))
                    setEmissiveColor(Color4(0.95f, 0.56f, 0.08f, 1f))
                    setRoughness(0.10f)
                }
                val statusBeaconShard = loadShardOrFallback(context, statusBeaconMat, "beacon_shard_$idx")
                val statusBeaconRingMat = UnlitMaterial.create().apply { setBaseColor(Color4(0.99f, 0.64f, 0.12f, 1f)) }
                val statusBeaconRing = ModelEntity(MeshResource.createTorus(0.016f, 0.014f), statusBeaconRingMat)
                statusBeaconRoot.addChild(statusBeaconShard)
                statusBeaconRoot.addChild(statusBeaconRing)

                val wireRig = createNeuralWireRig(context, orbitRoot, wireSegMesh, photonSphereMesh, "neural_wire_$idx")

                pivot.addChild(emptyMarker)
                pivot.addChild(roleHalo)
                pivot.addChild(roleCrownRoot)
                pivot.addChild(statusBeaconRoot)
                orbitRoot.addChild(pivot)

                OrbitSlotRig(
                    pivot = pivot,
                    emptyMarker = emptyMarker,
                    emptyMarkerMaterial = emptyMat,
                    roleHalo = roleHalo,
                    roleHaloMaterial = roleHaloMat,
                    roleCrownRoot = roleCrownRoot,
                    roleCrownRing1 = roleCrownRing1,
                    roleCrownRing2 = roleCrownRing2,
                    roleCrownRingMat = roleCrownRingMat,
                    roleCrownSatellites = roleCrownSatellites,
                    roleCrownSatMat = roleCrownSatMat,
                    statusBeaconRoot = statusBeaconRoot,
                    statusBeaconShard = statusBeaconShard,
                    statusBeaconRing = statusBeaconRing,
                    statusBeaconMat = statusBeaconMat,
                    statusBeaconRingMat = statusBeaconRingMat,
                    wireRig = wireRig,
                )
            }

            if (attachLights) {
                AgentPod3D.attachStudioLights(orbitRoot)
            }

            val scene = SwarmOrbit3DScene(
                root = orbitRoot,
                orchestratorPivot = orchestratorPivot,
                orchestratorRing = orchestratorRing,
                orchestratorRingMat = orchRingMat,
                orchestratorBeaconRoot = orchBeaconRoot,
                orchestratorBeaconShard = orchBeaconShard,
                orchestratorBeaconRing = orchBeaconRing,
                auraRig = auraRig,
                trackRing = trackRing,
                trackMaterial = trackMaterial,
                rippleBaseRoot = rippleBaseRoot,
                rippleDish = rippleDish,
                rippleOuterRing = rippleOuterRing,
                peerWireRig = peerWireRig,
                slotRigs = slotRigs,
                tabletopMode = tabletopMode,
            )

            // Preload the Center Orchestrator .glb inside create() so the very first vsync frame
            // after onSceneReady() springs smoothly from open passthrough space with zero load hitch.
            if (!initialOrchestratorAsset.isNullOrBlank()) {
                val created = AgentPod3D.createPod(
                    context = context,
                    initialStatus = AgentStatus.IDLE,
                    scale = 0.54f * 0.10f,
                    assetPath = initialOrchestratorAsset,
                )
                orchestratorPivot.addChild(created.root)
                scene.orchestratorHandle = created
                scene.orchestratorLoadedAsset = initialOrchestratorAsset
            }

            return scene
        }
    }
}

private fun createNeuralWireRig(
    context: Context,
    parent: Entity,
    segMesh: MeshResource,
    photonMesh: MeshResource,
    prefix: String,
): NeuralWireRig {
    val root = Entity().apply {
        setName(prefix)
        enabled = false
    }
    val baseMat = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(Color4(0.48f, 0.78f, 1.0f, 0.56f))
        setEmissiveColor(Color4(0.32f, 0.62f, 0.96f, 1.0f))
        setRoughness(0.12f)
        setOpacity(0.56f)
        setDepthWrite(false)
    }
    val segments = List(WIRE_SEGMENTS) { s ->
        ModelEntity(segMesh, baseMat).apply {
            setName("${prefix}_seg_$s")
            root.addChild(this)
        }
    }
    val photonTrailMat = UnlitMaterial.create().apply {
        setBaseColor(Color4(0.10f, 0.96f, 0.52f, 1f))
    }
    val photonTrail = List(PHOTON_TRAIL_COUNT) { idx ->
        ModelEntity(photonMesh, photonTrailMat).apply {
            setName("${prefix}_photon_$idx")
            enabled = false
            root.addChild(this)
        }
    }
    val photonAuraMat = UnlitMaterial.create().apply {
        setBaseColor(Color4(0.16f, 1.0f, 0.62f, 1f))
    }
    val photonAura = loadShardOrFallbackUnlit(context, photonAuraMat, "${prefix}_aura").apply {
        enabled = false
        root.addChild(this)
    }
    parent.addChild(root)
    return NeuralWireRig(
        root = root,
        segments = segments,
        baseMat = baseMat,
        photonTrail = photonTrail,
        photonTrailMat = photonTrailMat,
        photonAura = photonAura,
        photonAuraMat = photonAuraMat,
    )
}

private fun updateNeuralWireRig(
    wire: NeuralWireRig,
    p0: WirePoint3f,
    p1: WirePoint3f,
    archHeight: Float,
    grow: Float,
    baseColor: Color4,
    baseOpacity: Float,
    pulseAlong: Float?,
    pulseDir: Float,
    pulseColor: Color4,
    clockSec: Float,
) {
    wire.baseMat.setBaseColor(baseColor)
    wire.baseMat.setEmissiveColor(baseColor.adjustBrightness(0.85f))
    wire.baseMat.setOpacity(baseOpacity)

    val ctrl = NeuralSwarmMath.wireControlPoint(p0, p1, archHeight)
    val clampedGrow = grow.coerceIn(0f, 1f)

    for (s in 0 until WIRE_SEGMENTS) {
        val u0 = s.toFloat() / WIRE_SEGMENTS
        val u1 = (s + 1).toFloat() / WIRE_SEGMENTS
        val seg = wire.segments[s]
        if (u0 >= clampedGrow) {
            seg.enabled = false
            continue
        }
        seg.enabled = true
        val endU = u1.coerceAtMost(clampedGrow)
        val a = NeuralSwarmMath.evalQuadraticBezier(p0, ctrl, p1, u0)
        val b = NeuralSwarmMath.evalQuadraticBezier(p0, ctrl, p1, endU)
        val segTf = NeuralSwarmMath.computeSegmentTransform(a, b)

        // Elastic radial swelling as the glowing neural light wave surges past this segment!
        val midU = (u0 + endU) * 0.5f
        val swell = if (pulseAlong != null) {
            val d = abs(midU - pulseAlong)
            1.0f + exp(-(d * d) / 0.014f) * 1.55f
        } else {
            1.0f + sin(midU * 10f - clockSec * 3.2f) * 0.10f
        }
        seg.components.set(
            TransformComponent(
                Vector3(segTf.midX, segTf.midY, segTf.midZ),
                segTf.toQuat(),
                Vector3(swell, segTf.length * 1.04f, swell),
            )
        )
    }

    if (pulseAlong != null && pulseAlong in 0f..clampedGrow) {
        wire.photonTrailMat.setBaseColor(pulseColor)
        wire.photonAuraMat.setBaseColor(pulseColor)

        // 5-bead vivid unlit light comet racing cleanly along the exact Bezier wire!
        for (idx in wire.photonTrail.indices) {
            val trailU = pulseAlong - pulseDir * (idx * 0.048f)
            val bead = wire.photonTrail[idx]
            if (trailU in 0f..clampedGrow) {
                bead.enabled = true
                val pt = NeuralSwarmMath.evalQuadraticBezier(p0, ctrl, p1, trailU)
                val falloff = 1.0f - idx * 0.16f
                val env = (sin(trailU * PI.toFloat()).coerceAtLeast(0.32f)) * falloff
                bead.components.set(
                    TransformComponent(Vector3(pt.x, pt.y, pt.z), EulerAngles(0f, 0f, 0f), Vector3(env, env, env))
                )
            } else {
                bead.enabled = false
            }
        }

        // Spinning bright crystal halo surfing on the leading green photon head
        val headPt = NeuralSwarmMath.evalQuadraticBezier(p0, ctrl, p1, pulseAlong)
        val headEnv = sin(pulseAlong * PI.toFloat()).coerceAtLeast(0.35f)
        wire.photonAura.enabled = true
        wire.photonAura.components.set(
            TransformComponent(
                Vector3(headPt.x, headPt.y, headPt.z),
                EulerAngles(clockSec * 240f, clockSec * 290f, pulseAlong * 180f),
                Vector3(headEnv * 0.95f, headEnv * 1.25f, headEnv * 0.95f),
            )
        )
    } else {
        wire.photonTrail.forEach { it.enabled = false }
        wire.photonAura.enabled = false
    }
}

private fun animateRoleCrown(
    slotRig: OrbitSlotRig,
    role: AgentRolePreset,
    t: Float,
    slotIndex: Int,
) {
    val crownY = 0.050f
    when (role) {
        AgentRolePreset.ARCHITECT -> {
            slotRig.roleCrownRing1.enabled = true
            slotRig.roleCrownRing2.enabled = false
            slotRig.roleCrownRing1.components.set(
                TransformComponent(Vector3(0f, crownY, 0f), EulerAngles(24f, t * 64f, 12f), Vector3(1f, 1f, 1f))
            )
            slotRig.roleCrownSatellites.forEachIndexed { sIdx, sat ->
                sat.enabled = (sIdx == 0)
                if (sIdx == 0) {
                    sat.components.set(
                        TransformComponent(Vector3(0f, crownY + 0.008f + sin(t * 3f + slotIndex) * 0.0025f, 0f), EulerAngles(45f, -t * 90f, 45f), Vector3(1f, 1f, 1f))
                    )
                }
            }
        }
        AgentRolePreset.BUILDER -> {
            slotRig.roleCrownRing1.enabled = false
            slotRig.roleCrownRing2.enabled = false
            slotRig.roleCrownSatellites.forEachIndexed { sIdx, sat ->
                sat.enabled = true
                val ca = t * 2.3f + sIdx * (PI.toFloat() * 2f / 3f)
                sat.components.set(
                    TransformComponent(Vector3(cos(ca) * 0.023f, crownY + sin(ca * 2f) * 0.003f, sin(ca) * 0.019f), EulerAngles(t * 72f, t * 52f, sIdx * 30f), Vector3(0.9f, 0.9f, 0.9f))
                )
            }
        }
        AgentRolePreset.QA -> {
            slotRig.roleCrownRing1.enabled = true
            slotRig.roleCrownRing2.enabled = true
            slotRig.roleCrownSatellites.forEach { it.enabled = false }
            slotRig.roleCrownRing1.components.set(TransformComponent(Vector3(0f, crownY, 0f), EulerAngles(42f, t * 78f, 0f), Vector3(0.95f, 0.95f, 0.95f)))
            slotRig.roleCrownRing2.components.set(TransformComponent(Vector3(0f, crownY, 0f), EulerAngles(-42f, -t * 78f, 45f), Vector3(0.95f, 0.95f, 0.95f)))
        }
        AgentRolePreset.REVIEWER -> {
            slotRig.roleCrownRing1.enabled = true
            slotRig.roleCrownRing2.enabled = false
            slotRig.roleCrownSatellites.forEach { it.enabled = false }
            slotRig.roleCrownRing1.components.set(TransformComponent(Vector3(0f, crownY, 0f), EulerAngles(72f, t * 46f, 18f), Vector3(1.05f, 1.05f, 1.05f)))
        }
        AgentRolePreset.RESEARCHER -> {
            slotRig.roleCrownRing1.enabled = false
            slotRig.roleCrownRing2.enabled = false
            slotRig.roleCrownSatellites.forEachIndexed { sIdx, sat ->
                sat.enabled = (sIdx < 2)
                if (sIdx < 2) {
                    val side = if (sIdx == 0) -1f else 1f
                    sat.components.set(TransformComponent(Vector3(side * 0.013f, crownY + side * sin(t * 2.8f) * 0.003f, 0f), EulerAngles(35f, side * t * 80f, 45f), Vector3(0.85f, 1.25f, 0.85f)))
                }
            }
        }
    }
}

private fun loadShardOrFallback(
    context: Context,
    material: PhysicallyBasedMaterial,
    name: String,
): Entity {
    val loaded = AgentPod3D.loadGlbOrNull(context, AbstractSculptureCatalog.ASSET_THOUGHT_SHARD)
    return if (loaded != null) {
        loaded.setName(name)
        AgentPod3D.bindMaterialRecursive(loaded, material)
        loaded
    } else {
        ModelEntity(MeshResource.createBox(Vector3(0.008f, 0.012f, 0.008f), 0.001f), material).apply {
            setName(name)
        }
    }
}

private fun loadShardOrFallbackUnlit(
    context: Context,
    material: UnlitMaterial,
    name: String,
): Entity {
    val loaded = AgentPod3D.loadGlbOrNull(context, AbstractSculptureCatalog.ASSET_THOUGHT_SHARD)
    return if (loaded != null) {
        loaded.setName(name)
        AgentPod3D.bindMaterialRecursive(loaded, material)
        loaded
    } else {
        ModelEntity(MeshResource.createBox(Vector3(0.008f, 0.012f, 0.008f), 0.001f), material).apply {
            setName(name)
        }
    }
}

private fun RgbColor.toColor4(): Color4 = Color4(r, g, b, a)
