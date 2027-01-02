package com.spatialagents.app.spatial

import android.content.Context
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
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
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.TeamOrbitHelper
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

private const val KB_WIRE_SEGMENTS = 10
private const val KB_PHOTON_COUNT = 4

private class KanbanWireRig(
    val root: Entity,
    val segments: List<ModelEntity>,
    val baseMat: PhysicallyBasedMaterial,
    val photons: List<ModelEntity>,
    val photonMat: UnlitMaterial,
)

private class KanbanBotSlotRig(
    val slotIndex: Int,
    val pivot: Entity,
    val haloRing: ModelEntity,
    val haloMat: UnlitMaterial,
    val beaconRoot: Entity,
    val beaconShard: Entity,
    val beaconRing: ModelEntity,
    val beaconMat: PhysicallyBasedMaterial,
    val beaconRingMat: UnlitMaterial,
    val wireRig: KanbanWireRig?,
    var podHandle: AgentPod3DHandle? = null,
    var loadedAssetPath: String? = null,
    var currentPos: WirePoint3f? = null,
    var lastTargetPos: WirePoint3f? = null,
    var lastPlacement: KanbanBotPlacement? = null,
    var leapFrom: WirePoint3f? = null,
    var leapTo: WirePoint3f? = null,
    var leapElapsedSec: Float = VibeKanban3DMath.LEAP_DURATION_SEC,
    var leapCelebrateFlip: Boolean = false,
    var tapSquish: Float = 0f,
)

/**
 * Single-`SpatialView` unified 3D ECS scene for the **3D Spatial Vibe Kanban** board.
 *
 * Instead of spawning separate `SpatialView`s inside individual scrolling cards (which clips
 * models and wastes GPU passes), ONE transparent 3D scene spans the entire Kanban assembly:
 * - **Center Orchestrator Bot** (`slotIndex = -1`) presides at the open-air Top Bench and gazes
 *   toward active `Needs Review` cards.
 * - **4 Specialist Bots** (`slotIndex = 0..3`) rest on the Top Bench when standby, leap across
 *   the board along true 3D parabolic `+Z` trajectories onto active `In Progress` / `Needs Review`
 *   cards, step forward with spinning amber diamond beacons on approval gates, and perform a 360°
 *   celebration flip back to the Top Bench on `Approve & Ship`.
 * - **3D Curved Neural Handoff Arcs** arch over the columns in `+Z` with traveling light comets.
 */
class VibeKanban3DScene private constructor(
    val root: Entity,
    private val orchestratorRig: KanbanBotSlotRig,
    private val specialistRigs: List<KanbanBotSlotRig>,
    private val handoffWireRig: KanbanWireRig,
) {
    private val statusAlertTracker = SpatialAlertTracker(minCooldownMs = 4_000L, alertOnInitialState = false)
    private var lastClockSec = 0f
    private var lastCelebrationSeq = 0L
    private var celebrationTimer = 0f

    /**
     * Walks up [entity]'s parent chain to identify whether the user tapped/hovered the Center
     * Orchestrator (`-1`) or a specialist slot (`0..3`).
     */
    fun resolveTappedSlot(entity: Entity?): Int? {
        var cursor = entity
        var guard = 0
        while (cursor != null && guard < 12) {
            val resolved = BotEntityHitHelper.resolveSlotFromEntityName(cursor.getName())
            if (resolved != null) return resolved
            cursor = runCatching { cursor.getParent() }.getOrNull()
            guard++
        }
        return null
    }

    /**
     * Triggers a directional glass tap chime and playful squishy bounce right on the tapped 3D bot.
     */
    fun triggerBotTapFeedback(slotIndex: Int) {
        val rig = if (slotIndex < 0) orchestratorRig else specialistRigs.getOrNull(slotIndex)
        if (rig != null) {
            rig.tapSquish = 1.0f
            SpatialAudioAlerts.playTap(rig.pivot)
        }
    }

    fun update(
        context: Context,
        clockSec: Float,
        orchestratorTarget: KanbanBotTarget,
        specialistTargets: List<KanbanBotTarget?>,
        showNeuralArcs: Boolean = true,
        showRoleHalos: Boolean = true,
        celebrationSeq: Long = 0L,
    ) {
        val dt = (clockSec - lastClockSec).coerceIn(0.004f, 0.08f)
        lastClockSec = clockSec

        if (celebrationSeq > lastCelebrationSeq) {
            lastCelebrationSeq = celebrationSeq
            celebrationTimer = 1.6f
            orchestratorRig.tapSquish = 1.0f
            SpatialAudioAlerts.playApproveCelebration(orchestratorRig.pivot)
        }
        if (celebrationTimer > 0f) {
            celebrationTimer = max(0f, celebrationTimer - dt)
        }

        // 1. Determine if any specialist is in Needs Review so Orchestrator turns its gaze toward it
        val reviewTarget = specialistTargets.firstOrNull {
            it != null && it.placement == KanbanBotPlacement.CARD_REVIEW
        }

        // 2. Update Center Orchestrator on Top Bench
        val orchPos = updateSingleBotRig(
            context = context,
            rig = orchestratorRig,
            target = orchestratorTarget,
            dt = dt,
            clockSec = clockSec,
            lookTargetPos = reviewTarget?.positionMeters,
            showRoleHalos = showRoleHalos,
            isOrchestrator = true,
        )

        // 3. Update 4 Specialist Bots (Top Bench Standby OR Perched on In Progress / Needs Review Card)
        val liveSpecialistPositions = arrayOfNulls<WirePoint3f>(TeamOrbitHelper.ORBIT_CAPACITY)
        var codingBotPos: WirePoint3f? = null
        var reviewBotPos: WirePoint3f? = null

        for (i in 0 until TeamOrbitHelper.ORBIT_CAPACITY) {
            val rig = specialistRigs[i]
            val target = specialistTargets.getOrNull(i)
            if (target == null) {
                rig.pivot.enabled = false
                rig.wireRig?.root?.enabled = false
                rig.lastPlacement = null
                rig.lastTargetPos = null
                continue
            }
            rig.pivot.enabled = true

            // Trigger directional 3D spatial chime when a card enters approval or error
            val trackerKey = target.cardId ?: "kb_slot_$i"
            statusAlertTracker.onAgentStatus(trackerKey, target.status)?.let { cue ->
                SpatialAudioAlerts.playAlertOnEntity(rig.pivot, cue)
            }

            val pos = updateSingleBotRig(
                context = context,
                rig = rig,
                target = target,
                dt = dt,
                clockSec = clockSec,
                lookTargetPos = null,
                showRoleHalos = showRoleHalos,
                isOrchestrator = false,
            )
            liveSpecialistPositions[i] = pos
            if (target.placement == KanbanBotPlacement.CARD_CODING && codingBotPos == null) {
                codingBotPos = pos
            }
            if (target.placement == KanbanBotPlacement.CARD_REVIEW && reviewBotPos == null) {
                reviewBotPos = pos
            }

            // 4. Curved 3D Neural Arc from Top Orchestrator to active card bots
            val wire = rig.wireRig
            val isActiveCard = target.placement == KanbanBotPlacement.CARD_CODING ||
                target.placement == KanbanBotPlacement.CARD_REVIEW
            if (wire != null) {
                val wireVisible = showNeuralArcs && isActiveCard
                wire.root.enabled = wireVisible
                if (wireVisible) {
                    val isReview = target.placement == KanbanBotPlacement.CARD_REVIEW
                    val wireColor = when {
                        target.isError -> Color4(0.86f, 0.16f, 0.16f, 1f)
                        isReview -> Color4(0.92f, 0.48f, 0.05f, 1f)
                        celebrationTimer > 0.1f -> Color4(0.09f, 0.68f, 0.36f, 1f)
                        else -> Color4(0.14f, 0.39f, 0.92f, 1f)
                    }
                    val pulseColor = when {
                        target.isError -> Color4(0.98f, 0.24f, 0.24f, 1f)
                        isReview -> Color4(0.98f, 0.58f, 0.08f, 1f)
                        else -> Color4(0.10f, 0.72f, 0.42f, 1f)
                    }
                    val pulseU = ((clockSec * (if (isReview) 0.82f else 0.56f) + i * 0.27f) % 1.0f)
                    updateKanbanWireRig(
                        wire = wire,
                        p0 = WirePoint3f(orchPos.x, orchPos.y - 0.008f, orchPos.z + 0.010f),
                        p1 = WirePoint3f(pos.x, pos.y + 0.006f, pos.z + 0.008f),
                        baseColor = wireColor,
                        baseOpacity = if (isReview) 0.78f else 0.62f,
                        pulseU = pulseU,
                        pulseColor = pulseColor,
                        clockSec = clockSec,
                    )
                }
            }
        }

        // 5. Horizontal Handoff Arc bridging In Progress -> Needs Review in +Z!
        val showHandoff = showNeuralArcs && codingBotPos != null && reviewBotPos != null
        handoffWireRig.root.enabled = showHandoff
        if (showHandoff) {
            val pulseU = (clockSec * 0.64f + 0.4f) % 1.0f
            updateKanbanWireRig(
                wire = handoffWireRig,
                p0 = WirePoint3f(codingBotPos!!.x, codingBotPos.y + 0.006f, codingBotPos.z + 0.010f),
                p1 = WirePoint3f(reviewBotPos!!.x, reviewBotPos.y + 0.006f, reviewBotPos.z + 0.010f),
                baseColor = Color4(0.16f, 0.44f, 0.92f, 1f),
                baseOpacity = 0.62f,
                pulseU = pulseU,
                pulseColor = Color4(0.95f, 0.58f, 0.08f, 1f),
                clockSec = clockSec,
            )
        }
    }

    private fun updateSingleBotRig(
        context: Context,
        rig: KanbanBotSlotRig,
        target: KanbanBotTarget,
        dt: Float,
        clockSec: Float,
        lookTargetPos: WirePoint3f?,
        showRoleHalos: Boolean,
        isOrchestrator: Boolean,
    ): WirePoint3f {
        // Ensure the desired GLB model is loaded
        if (rig.podHandle == null || rig.loadedAssetPath != target.assetPath) {
            rig.podHandle?.root?.let { old ->
                old.removeFromParent()
                old.destroy(true)
            }
            val baseScale = if (isOrchestrator) 0.35f else 0.28f
            val created = AgentPod3D.createPod(
                context = context,
                initialStatus = target.status,
                scale = baseScale,
                assetPath = target.assetPath,
            )
            rig.pivot.addChild(created.root)
            rig.podHandle = created
            rig.loadedAssetPath = target.assetPath
        }

        val desired = target.positionMeters
        val prevTarget = rig.lastTargetPos
        val prevPlacement = rig.lastPlacement

        // Detect meaningful move between Bench <-> Coding <-> Review and trigger a juicy 3D parabolic leap!
        if (prevTarget == null || rig.currentPos == null) {
            rig.currentPos = desired
            rig.leapElapsedSec = VibeKanban3DMath.LEAP_DURATION_SEC
        } else {
            val dist = VibeKanban3DMath.distanceMeters(prevTarget, desired)
            val placementChanged = prevPlacement != null && prevPlacement != target.placement
            if (placementChanged && dist >= VibeKanban3DMath.LEAP_TRIGGER_DIST_M) {
                rig.leapFrom = rig.currentPos
                rig.leapTo = desired
                rig.leapElapsedSec = 0f
                rig.leapCelebrateFlip = prevPlacement == KanbanBotPlacement.CARD_REVIEW &&
                    target.placement == KanbanBotPlacement.BENCH_STANDBY
                if (rig.leapCelebrateFlip) {
                    SpatialAudioAlerts.playApproveCelebration(rig.pivot)
                } else {
                    SpatialAudioAlerts.playSpawn(rig.pivot)
                }
            } else if (rig.leapElapsedSec < VibeKanban3DMath.LEAP_DURATION_SEC) {
                // Keep leap destination tracking smooth if layout slightly shifts mid-air
                rig.leapTo = desired
            }
        }
        rig.lastTargetPos = desired
        rig.lastPlacement = target.placement

        if (rig.tapSquish > 0f) {
            rig.tapSquish = max(0f, rig.tapSquish - dt * 3.4f)
        }

        val isLeaping = rig.leapElapsedSec < VibeKanban3DMath.LEAP_DURATION_SEC &&
            rig.leapFrom != null && rig.leapTo != null
        val livePos: WirePoint3f
        var leapSpinYaw = 0f
        var leapScaleX = 1f
        var leapScaleY = 1f
        var leapScaleZ = 1f

        if (isLeaping) {
            rig.leapElapsedSec = (rig.leapElapsedSec + dt).coerceAtMost(VibeKanban3DMath.LEAP_DURATION_SEC)
            val u = (rig.leapElapsedSec / VibeKanban3DMath.LEAP_DURATION_SEC).coerceIn(0f, 1f)
            val pose = VibeKanban3DMath.evaluateParabolicLeap(
                from = rig.leapFrom!!,
                to = rig.leapTo!!,
                progress = u,
                arcHeightY = if (rig.leapCelebrateFlip) 0.072f else 0.052f,
                arcPopZ = if (rig.leapCelebrateFlip) 0.082f else 0.062f,
                celebrateFlip = rig.leapCelebrateFlip,
            )
            livePos = pose.position
            leapSpinYaw = pose.spinYawDeg
            leapScaleX = pose.scaleX
            leapScaleY = pose.scaleY
            leapScaleZ = pose.scaleZ
            if (u >= 1f) {
                rig.tapSquish = 0.65f
            }
        } else {
            val prev = rig.currentPos ?: desired
            val follow = (dt * 12f).coerceAtMost(1f)
            livePos = WirePoint3f(
                x = prev.x + (desired.x - prev.x) * follow,
                y = prev.y + (desired.y - prev.y) * follow,
                z = prev.z + (desired.z - prev.z) * follow,
            )
        }
        rig.currentPos = livePos

        val isReview = target.placement == KanbanBotPlacement.CARD_REVIEW
        val bobAmp = when {
            isLeaping -> 0f
            isReview -> 0.0065f
            isOrchestrator -> 0.0042f
            else -> 0.0036f
        }
        val bobFreq = if (isReview) 4.4f else 2.2f
        val bobY = sin(clockSec * bobFreq + (rig.slotIndex + 2) * 1.1f) * bobAmp
        val celJump = if (isOrchestrator && celebrationTimer > 0f) {
            max(0f, sin((1.6f - celebrationTimer) * PI.toFloat() * 2.5f)) * 0.024f
        } else {
            0f
        }

        rig.pivot.components.set(
            TransformComponent(
                Vector3(livePos.x, livePos.y + bobY + celJump, livePos.z),
                EulerAngles(0f, 0f, 0f),
                Vector3(1f, 1f, 1f),
            )
        )

        val handle = rig.podHandle!!
        handle.updateStatus(target.status)
        handle.animateLife(
            timeSec = clockSec,
            status = target.status,
            phaseOffset = (rig.slotIndex + 2) * 0.9f,
        )

        val baseScale = when {
            isOrchestrator -> 0.35f
            isReview -> 0.33f
            target.isFocused -> 0.31f
            target.placement == KanbanBotPlacement.CARD_CODING -> 0.28f
            else -> 0.27f
        }
        val sqY = 1f - sin(rig.tapSquish * PI.toFloat()) * 0.17f
        val sqXZ = 1f + sin(rig.tapSquish * PI.toFloat()) * 0.13f

        val baseYaw = when {
            isLeaping -> leapSpinYaw
            lookTargetPos != null -> {
                NeuralSwarmMath.yawDegreesFacing(livePos, lookTargetPos).coerceIn(-36f, 36f)
            }
            isReview -> sin(clockSec * 3.1f) * 9f
            else -> sin(clockSec * 0.85f + rig.slotIndex * 1.3f) * 11f
        }
        val pitch = when {
            isReview -> -4f
            isOrchestrator -> -10f
            else -> -12f
        }
        handle.root.components.set(
            TransformComponent(
                Vector3(0f, 0.004f, 0f),
                EulerAngles(pitch, baseYaw, 0f),
                Vector3(
                    baseScale * leapScaleX * sqXZ,
                    baseScale * leapScaleY * sqY,
                    baseScale * leapScaleZ * sqXZ,
                ),
            )
        )

        // Clean glowing halo ring under perched card bots & orchestrator
        val haloVisible = showRoleHalos && !isLeaping && (isOrchestrator || target.placement != KanbanBotPlacement.BENCH_STANDBY)
        rig.haloRing.enabled = haloVisible
        if (haloVisible) {
            val haloColor = when {
                target.isError -> Color4(0.95f, 0.30f, 0.30f, 1f)
                isReview -> Color4(0.98f, 0.66f, 0.14f, 1f)
                target.isFocused -> Color4(0.20f, 0.56f, 0.98f, 1f)
                else -> kanbanArgbToColor4(target.accentHex)
            }
            rig.haloMat.setBaseColor(haloColor)
            val hs = if (isOrchestrator) 1.05f else if (isReview) 1.0f else 0.82f
            rig.haloRing.components.set(
                TransformComponent(
                    Vector3(0f, -0.020f, 0f),
                    EulerAngles(0f, clockSec * 24f, 0f),
                    Vector3(hs, 1f, hs * 0.60f),
                )
            )
        }

        // Spinning amber / red diamond alert beacon strictly on Needs Review / Error cards!
        val showBeacon = !isLeaping && (isReview || target.isError)
        rig.beaconRoot.enabled = showBeacon
        if (showBeacon) {
            val bCol = if (target.isError) {
                Color4(0.96f, 0.28f, 0.28f, 1f)
            } else {
                Color4(0.99f, 0.66f, 0.14f, 1f)
            }
            rig.beaconMat.setBaseColor(bCol)
            rig.beaconMat.setEmissiveColor(bCol.adjustBrightness(0.85f))
            rig.beaconRingMat.setBaseColor(bCol)
            val by = 0.044f + sin(clockSec * 4.8f + rig.slotIndex) * 0.0045f
            rig.beaconRoot.components.set(
                TransformComponent(
                    Vector3(0f, by, 0f),
                    EulerAngles(0f, clockSec * 96f, 0f),
                    Vector3(0.78f, 0.78f, 0.78f),
                )
            )
        }

        return livePos
    }

    companion object {
        fun create(
            context: Context,
            initialOrchestratorAsset: String? = null,
        ): VibeKanban3DScene {
            val root = Entity().apply {
                setName("vibe_kanban_3d_root")
                components.set(
                    TransformComponent(
                        Vector3(0f, 0f, 0f),
                        EulerAngles(0f, 0f, 0f),
                        Vector3(1f, 1f, 1f),
                    )
                )
            }

            AgentPod3D.attachStudioLights(root)

            val wireSegMesh = MeshResource.createCylinder(height = 1.0f, radius = 0.0015f)
            val photonSphereMesh = MeshResource.createSphere(0.0052f)

            val orchestratorRig = createBotRig(
                context = context,
                parent = root,
                slotIndex = -1,
                wireSegMesh = null,
                photonSphereMesh = null,
            )

            if (!initialOrchestratorAsset.isNullOrBlank()) {
                val created = AgentPod3D.createPod(
                    context = context,
                    initialStatus = AgentStatus.RUNNING,
                    scale = 0.35f,
                    assetPath = initialOrchestratorAsset,
                )
                orchestratorRig.pivot.addChild(created.root)
                orchestratorRig.podHandle = created
                orchestratorRig.loadedAssetPath = initialOrchestratorAsset
            }

            val specialistRigs = List(TeamOrbitHelper.ORBIT_CAPACITY) { idx ->
                createBotRig(
                    context = context,
                    parent = root,
                    slotIndex = idx,
                    wireSegMesh = wireSegMesh,
                    photonSphereMesh = photonSphereMesh,
                )
            }

            val handoffWireRig = createKanbanWireRig(
                parent = root,
                segMesh = wireSegMesh,
                photonMesh = photonSphereMesh,
                prefix = "kb_handoff_wire",
            )

            return VibeKanban3DScene(
                root = root,
                orchestratorRig = orchestratorRig,
                specialistRigs = specialistRigs,
                handoffWireRig = handoffWireRig,
            )
        }

        private fun createBotRig(
            context: Context,
            parent: Entity,
            slotIndex: Int,
            wireSegMesh: MeshResource?,
            photonSphereMesh: MeshResource?,
        ): KanbanBotSlotRig {
            val hitRadius = if (slotIndex < 0) 0.058f else 0.050f
            val pivot = Entity().apply {
                setName(BotEntityHitHelper.entityNameForSlot(slotIndex))
                components.set(InteractableComponent())
                components.set(
                    CollisionComponent(
                        collisionShape = listOf(ShapeResource.createSphere(hitRadius)),
                        physicsMaterial = PhysicsMaterialResource(),
                    )
                )
                components.set(HoverEffectComponent())
            }
            SpatialAudioAlerts.attachSpatialAudio(pivot)

            val haloMat = UnlitMaterial.create().apply {
                setBaseColor(Color4(0.24f, 0.56f, 0.96f, 1f))
            }
            val haloRing = ModelEntity(MeshResource.createTorus(0.030f, 0.0265f), haloMat).apply {
                setName("kb_halo_$slotIndex")
                enabled = false
            }

            val beaconRoot = Entity().apply {
                setName("kb_beacon_$slotIndex")
                enabled = false
            }
            val beaconMat = PhysicallyBasedMaterial.create().apply {
                setBaseColor(Color4(0.99f, 0.64f, 0.12f, 1f))
                setEmissiveColor(Color4(0.95f, 0.56f, 0.08f, 1f))
                setRoughness(0.10f)
            }
            val beaconShard = AgentPod3D.loadGlbOrNull(context, AbstractSculptureCatalog.ASSET_THOUGHT_SHARD)?.apply {
                setName("kb_beacon_shard_$slotIndex")
                AgentPod3D.bindMaterialRecursive(this, beaconMat)
            } ?: ModelEntity(MeshResource.createBox(Vector3(0.011f, 0.015f, 0.011f), 0.002f), beaconMat).apply {
                setName("kb_beacon_shard_$slotIndex")
                components.set(
                    TransformComponent(Vector3(0f, 0f, 0f), EulerAngles(45f, 0f, 45f), Vector3(1f, 1f, 1f))
                )
            }
            val beaconRingMat = UnlitMaterial.create().apply {
                setBaseColor(Color4(0.99f, 0.64f, 0.12f, 1f))
            }
            val beaconRing = ModelEntity(MeshResource.createTorus(0.015f, 0.013f), beaconRingMat)
            beaconRoot.addChild(beaconShard)
            beaconRoot.addChild(beaconRing)

            pivot.addChild(haloRing)
            pivot.addChild(beaconRoot)
            parent.addChild(pivot)

            val wireRig = if (wireSegMesh != null && photonSphereMesh != null) {
                createKanbanWireRig(
                    parent = parent,
                    segMesh = wireSegMesh,
                    photonMesh = photonSphereMesh,
                    prefix = "kb_wire_$slotIndex",
                )
            } else {
                null
            }

            return KanbanBotSlotRig(
                slotIndex = slotIndex,
                pivot = pivot,
                haloRing = haloRing,
                haloMat = haloMat,
                beaconRoot = beaconRoot,
                beaconShard = beaconShard,
                beaconRing = beaconRing,
                beaconMat = beaconMat,
                beaconRingMat = beaconRingMat,
                wireRig = wireRig,
            )
        }
    }
}

private fun createKanbanWireRig(
    parent: Entity,
    segMesh: MeshResource,
    photonMesh: MeshResource,
    prefix: String,
): KanbanWireRig {
    val root = Entity().apply {
        setName(prefix)
        enabled = false
    }
    val baseMat = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(Color4(0.28f, 0.62f, 0.98f, 0.48f))
        setEmissiveColor(Color4(0.22f, 0.50f, 0.90f, 1f))
        setRoughness(0.12f)
        setOpacity(0.48f)
        setDepthWrite(false)
    }
    val segments = List(KB_WIRE_SEGMENTS) { s ->
        ModelEntity(segMesh, baseMat).apply {
            setName("${prefix}_seg_$s")
            root.addChild(this)
        }
    }
    val photonMat = UnlitMaterial.create().apply {
        setBaseColor(Color4(0.16f, 0.92f, 0.58f, 1f))
    }
    val photons = List(KB_PHOTON_COUNT) { idx ->
        ModelEntity(photonMesh, photonMat).apply {
            setName("${prefix}_photon_$idx")
            enabled = false
            root.addChild(this)
        }
    }
    parent.addChild(root)
    return KanbanWireRig(
        root = root,
        segments = segments,
        baseMat = baseMat,
        photons = photons,
        photonMat = photonMat,
    )
}

private fun updateKanbanWireRig(
    wire: KanbanWireRig,
    p0: WirePoint3f,
    p1: WirePoint3f,
    baseColor: Color4,
    baseOpacity: Float,
    pulseU: Float,
    pulseColor: Color4,
    clockSec: Float,
) {
    wire.baseMat.setBaseColor(baseColor)
    wire.baseMat.setEmissiveColor(baseColor.adjustBrightness(0.28f))
    wire.baseMat.setOpacity(baseOpacity)
    wire.photonMat.setBaseColor(pulseColor)

    val ctrl = VibeKanban3DMath.neuralArcControlPoint(p0, p1)
    for (s in 0 until KB_WIRE_SEGMENTS) {
        val u0 = s.toFloat() / KB_WIRE_SEGMENTS
        val u1 = (s + 1).toFloat() / KB_WIRE_SEGMENTS
        val a = NeuralSwarmMath.evalQuadraticBezier(p0, ctrl, p1, u0)
        val b = NeuralSwarmMath.evalQuadraticBezier(p0, ctrl, p1, u1)
        val segTf = NeuralSwarmMath.computeSegmentTransform(a, b)
        val midU = (u0 + u1) * 0.5f
        val d = abs(midU - pulseU)
        val swell = 1.0f + exp(-(d * d) / 0.018f) * 1.45f + sin(midU * 8f - clockSec * 3f) * 0.08f
        wire.segments[s].components.set(
            TransformComponent(
                Vector3(segTf.midX, segTf.midY, segTf.midZ),
                segTf.toQuat(),
                Vector3(swell, segTf.length * 1.05f, swell),
            )
        )
    }

    for (idx in wire.photons.indices) {
        val u = pulseU - idx * 0.055f
        val bead = wire.photons[idx]
        if (u in 0.02f..0.98f) {
            bead.enabled = true
            val pt = NeuralSwarmMath.evalQuadraticBezier(p0, ctrl, p1, u)
            val env = sin(u * PI.toFloat()).coerceAtLeast(0.30f) * (1f - idx * 0.19f)
            bead.components.set(
                TransformComponent(Vector3(pt.x, pt.y, pt.z), EulerAngles(0f, 0f, 0f), Vector3(env, env, env))
            )
        } else {
            bead.enabled = false
        }
    }
}

private fun kanbanArgbToColor4(argb: Long): Color4 {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    return Color4(r, g, b, 1f)
}
