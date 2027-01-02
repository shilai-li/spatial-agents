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
import com.spatialagents.app.backend.GraphEdgeKind
import com.spatialagents.app.backend.GraphNodeState
import com.spatialagents.app.backend.TeamOrbitHelper
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

private const val GRAPH_WIRE_SEGMENTS = 10
private const val GRAPH_PHOTON_COUNT = 4
private const val MAX_GRAPH_EDGES = 12
private const val BASE_SLAB_W_M = 0.148f
private const val BASE_SLAB_H_M = 0.088f
private const val BASE_SLAB_D_M = 0.030f
private const val BASE_SLAB_RADIUS_M = 0.014f

data class GraphEdgeTarget3D(
    val id: String,
    val fromNodeId: String,
    val toNodeId: String,
    val fromMeters: WirePoint3f,
    val toMeters: WirePoint3f,
    val kind: GraphEdgeKind,
)

data class GraphCardSlabTarget3D(
    val nodeId: String,
    val centerMeters: WirePoint3f,
    val widthMeters: Float,
    val heightMeters: Float,
    val thicknessMeters: Float,
    val yawDeg: Float,
    val isOrchestrator: Boolean,
    val isReviewGate: Boolean,
    val isSelected: Boolean,
    val isRunning: Boolean,
    val isError: Boolean,
)

data class GraphBotTarget3D(
    val nodeId: String,
    val slotIndex: Int,
    val state: GraphNodeState,
    val positionMeters: WirePoint3f,
    val status: AgentStatus,
    val assetPath: String,
    val accentHex: Long,
    val isSelected: Boolean,
    val isError: Boolean,
)

private class GraphCardSlabRig3D(
    val mesh: ModelEntity,
    val mat: PhysicallyBasedMaterial,
)

private class GraphWireRig3D(
    val root: Entity,
    val segments: List<ModelEntity>,
    val baseMat: PhysicallyBasedMaterial,
    val photons: List<ModelEntity>,
    val photonMat: UnlitMaterial,
)

private class GraphBotRig3D(
    val slotIndex: Int,
    val pivot: Entity,
    val haloRing: ModelEntity,
    val haloMat: UnlitMaterial,
    val beaconRoot: Entity,
    val beaconMat: PhysicallyBasedMaterial,
    val beaconRingMat: UnlitMaterial,
    var podHandle: AgentPod3DHandle? = null,
    var loadedAssetPath: String? = null,
    var currentPos: WirePoint3f? = null,
    var lastTargetPos: WirePoint3f? = null,
    var leapFrom: WirePoint3f? = null,
    var leapTo: WirePoint3f? = null,
    var leapElapsedSec: Float = VibeKanban3DMath.LEAP_DURATION_SEC,
    var tapSquish: Float = 0f,
)

/**
 * Single-`SpatialView` unified 3D ECS scene for the **Orchestrator Auto-Link Agent Graph**.
 *
 * Renders:
 * - The Root **Orchestrator** (`slotIndex = -1`) and up to 4 user-chosen **Specialist 3D Bots**
 *   perched on their respective graph cards with stereo Z stepping (`0dp` Done, `+4dp` Standby,
 *   `+16dp` Running, `+38dp` Review Gate / Error with spinning 3D diamond beacon).
 * - Up to 12 pooled 3D **Optical-Fiber Bezier Edges** connecting the exact Orchestrator-decided
 *   graph links (`ORCHESTRATOR` rose-pink, `NORMAL` PICO blue, `REVIEW_GATE` amber, `FEEDBACK_LOOP`
 *   violet arching higher overhead) with animated glowing light-flow comets.
 */
class AgentGraph3DScene private constructor(
    val root: Entity,
    private val orchestratorRig: GraphBotRig3D,
    private val specialistRigs: List<GraphBotRig3D>,
    private val wirePool: List<GraphWireRig3D>,
    private val slabPool: List<GraphCardSlabRig3D>,
) {
    private val statusAlertTracker = SpatialAlertTracker(minCooldownMs = 4_000L, alertOnInitialState = false)
    private var lastClockSec = 0f
    private var lastCelebrationSeq = 0L
    private var celebrationTimer = 0f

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
        orchestratorTarget: GraphBotTarget3D,
        specialistTargets: List<GraphBotTarget3D?>,
        edges: List<GraphEdgeTarget3D>,
        cardSlabs: List<GraphCardSlabTarget3D> = emptyList(),
        showEdges: Boolean = true,
        showRoleHalos: Boolean = true,
        celebrationSeq: Long = 0L,
    ) {
        val dt = (clockSec - lastClockSec).coerceIn(0.004f, 0.08f)
        lastClockSec = clockSec

        if (celebrationSeq > lastCelebrationSeq) {
            lastCelebrationSeq = celebrationSeq
            celebrationTimer = 1.5f
            orchestratorRig.tapSquish = 1.0f
            SpatialAudioAlerts.playApproveCelebration(orchestratorRig.pivot)
        }
        if (celebrationTimer > 0f) celebrationTimer = max(0f, celebrationTimer - dt)

        val livePosByNodeId = HashMap<String, WirePoint3f>(6)
        val reviewTarget = specialistTargets.firstOrNull { it != null && it.state == GraphNodeState.REVIEW }

        // 1. Update Root Orchestrator
        val orchPos = updateBotRig(
            context = context,
            rig = orchestratorRig,
            target = orchestratorTarget,
            dt = dt,
            clockSec = clockSec,
            lookTarget = reviewTarget?.positionMeters,
            showRoleHalos = showRoleHalos,
            isOrchestrator = true,
        )
        livePosByNodeId[orchestratorTarget.nodeId] = orchPos

        // 2. Update User-Chosen Specialist Bots
        for (i in 0 until TeamOrbitHelper.ORBIT_CAPACITY) {
            val rig = specialistRigs[i]
            val target = specialistTargets.getOrNull(i)
            if (target == null) {
                rig.pivot.enabled = false
                rig.lastTargetPos = null
                continue
            }
            rig.pivot.enabled = true
            statusAlertTracker.onAgentStatus(target.nodeId, target.status)?.let { cue ->
                SpatialAudioAlerts.playAlertOnEntity(rig.pivot, cue)
            }
            val pos = updateBotRig(
                context = context,
                rig = rig,
                target = target,
                dt = dt,
                clockSec = clockSec,
                lookTarget = null,
                showRoleHalos = showRoleHalos,
                isOrchestrator = false,
            )
            livePosByNodeId[target.nodeId] = pos
        }

        // 3. Render Dynamic Orchestrator-Decided 3D Optical-Fiber Bezier Edges
        // Routed strictly port-to-port (or high overhead for feedback loops) behind card Z planes
        // so neither wires nor travelling 3D photon dots can ever hide card text.
        for (eIdx in wirePool.indices) {
            val wire = wirePool[eIdx]
            val edge = if (showEdges) edges.getOrNull(eIdx) else null
            val active = edge != null &&
                livePosByNodeId.containsKey(edge.fromNodeId) &&
                livePosByNodeId.containsKey(edge.toNodeId)
            wire.root.enabled = active
            if (!active) continue

            val (baseCol, pulseCol, opacity) = when (edge!!.kind) {
                GraphEdgeKind.ORCHESTRATOR -> Triple(
                    Color4(0.78f, 0.14f, 0.42f, 1f),
                    Color4(0.96f, 0.30f, 0.62f, 1f),
                    0.76f,
                )
                GraphEdgeKind.REVIEW_GATE -> Triple(
                    Color4(0.88f, 0.44f, 0.06f, 1f),
                    Color4(0.98f, 0.64f, 0.12f, 1f),
                    0.82f,
                )
                GraphEdgeKind.FEEDBACK_LOOP -> Triple(
                    Color4(0.46f, 0.22f, 0.86f, 1f),
                    Color4(0.64f, 0.38f, 0.98f, 1f),
                    0.74f,
                )
                GraphEdgeKind.NORMAL,
                GraphEdgeKind.MANUAL,
                -> Triple(
                    Color4(0.14f, 0.39f, 0.92f, 1f),
                    Color4(0.14f, 0.78f, 0.48f, 1f),
                    0.68f,
                )
            }
            val isLoop = edge.kind == GraphEdgeKind.FEEDBACK_LOOP
            val pulseU = (clockSec * (if (isLoop) 0.48f else 0.68f) + eIdx * 0.21f) % 1.0f
            updateGraphWireRig(
                wire = wire,
                p0 = edge.fromMeters,
                p1 = edge.toMeters,
                archY = if (isLoop) 0.052f else 0.006f,
                archZ = if (isLoop) 0.003f else 0.002f,
                baseColor = baseCol,
                baseOpacity = opacity,
                pulseU = pulseU,
                pulseColor = pulseCol,
                clockSec = clockSec,
            )
        }

        // 4. Render Thin Procedural 3D Rounded Crystal Backing Slabs Behind Cards
        // Front face sits >= 2.4 mm behind each Compose card so side edges catch studio light
        // as real 3D physical thickness without ever touching or hiding a single pixel of text.
        for (sIdx in slabPool.indices) {
            val rig = slabPool[sIdx]
            val target = cardSlabs.getOrNull(sIdx)
            if (target == null || target.widthMeters <= 0.01f || target.heightMeters <= 0.01f) {
                rig.mesh.enabled = false
                continue
            }
            rig.mesh.enabled = true
            val (baseCol, emissiveCol, opacity) = when {
                target.isError -> Triple(
                    Color4(0.95f, 0.72f, 0.74f, 1f),
                    Color4(0.28f, 0.05f, 0.06f, 1f),
                    0.56f,
                )
                target.isReviewGate -> Triple(
                    Color4(0.98f, 0.84f, 0.58f, 1f),
                    Color4(0.28f, 0.16f, 0.03f, 1f),
                    0.62f,
                )
                target.isOrchestrator -> Triple(
                    Color4(0.96f, 0.78f, 0.88f, 1f),
                    Color4(0.22f, 0.04f, 0.12f, 1f),
                    0.58f,
                )
                target.isSelected -> Triple(
                    Color4(0.76f, 0.87f, 0.99f, 1f),
                    Color4(0.06f, 0.14f, 0.30f, 1f),
                    0.56f,
                )
                target.isRunning -> Triple(
                    Color4(0.84f, 0.91f, 0.99f, 1f),
                    Color4(0.04f, 0.09f, 0.22f, 1f),
                    0.48f,
                )
                else -> Triple(
                    Color4(0.91f, 0.94f, 0.98f, 1f),
                    Color4(0.03f, 0.04f, 0.06f, 1f),
                    0.38f,
                )
            }
            rig.mat.setBaseColor(baseCol)
            rig.mat.setEmissiveColor(emissiveCol)
            rig.mat.setOpacity(opacity)
            val sx = (target.widthMeters * 0.99f) / BASE_SLAB_W_M
            val sy = (target.heightMeters * 0.99f) / BASE_SLAB_H_M
            val sz = (target.thicknessMeters / BASE_SLAB_D_M).coerceIn(0.08f, 0.35f)
            rig.mesh.components.set(
                TransformComponent(
                    Vector3(target.centerMeters.x, target.centerMeters.y, target.centerMeters.z),
                    EulerAngles(0f, target.yawDeg, 0f),
                    Vector3(sx, sy, sz),
                )
            )
        }
    }

    private fun updateBotRig(
        context: Context,
        rig: GraphBotRig3D,
        target: GraphBotTarget3D,
        dt: Float,
        clockSec: Float,
        lookTarget: WirePoint3f?,
        showRoleHalos: Boolean,
        isOrchestrator: Boolean,
    ): WirePoint3f {
        if (rig.podHandle == null || rig.loadedAssetPath != target.assetPath) {
            rig.podHandle?.root?.let { old ->
                old.removeFromParent()
                old.destroy(true)
            }
            val created = AgentPod3D.createPod(
                context = context,
                initialStatus = target.status,
                scale = if (isOrchestrator) 0.30f else 0.24f,
                assetPath = target.assetPath,
            )
            rig.pivot.addChild(created.root)
            rig.podHandle = created
            rig.loadedAssetPath = target.assetPath
        }

        val desired = target.positionMeters
        val prevTarget = rig.lastTargetPos
        if (prevTarget == null || rig.currentPos == null) {
            rig.currentPos = desired
            rig.leapElapsedSec = VibeKanban3DMath.LEAP_DURATION_SEC
        } else {
            val dist = VibeKanban3DMath.distanceMeters(prevTarget, desired)
            if (dist >= 0.06f && rig.leapElapsedSec >= VibeKanban3DMath.LEAP_DURATION_SEC) {
                rig.leapFrom = rig.currentPos
                rig.leapTo = desired
                rig.leapElapsedSec = 0f
                SpatialAudioAlerts.playSpawn(rig.pivot)
            } else if (rig.leapElapsedSec < VibeKanban3DMath.LEAP_DURATION_SEC) {
                rig.leapTo = desired
            }
        }
        rig.lastTargetPos = desired

        if (rig.tapSquish > 0f) rig.tapSquish = max(0f, rig.tapSquish - dt * 3.4f)

        val isLeaping = rig.leapElapsedSec < VibeKanban3DMath.LEAP_DURATION_SEC &&
            rig.leapFrom != null && rig.leapTo != null
        val livePos: WirePoint3f
        var leapYaw = 0f
        var sx = 1f
        var sy = 1f
        var sz = 1f

        if (isLeaping) {
            rig.leapElapsedSec = (rig.leapElapsedSec + dt).coerceAtMost(VibeKanban3DMath.LEAP_DURATION_SEC)
            val u = (rig.leapElapsedSec / VibeKanban3DMath.LEAP_DURATION_SEC).coerceIn(0f, 1f)
            val pose = VibeKanban3DMath.evaluateParabolicLeap(
                from = rig.leapFrom!!,
                to = rig.leapTo!!,
                progress = u,
                arcHeightY = 0.044f,
                arcPopZ = 0.052f,
                celebrateFlip = false,
            )
            livePos = pose.position
            leapYaw = pose.spinYawDeg
            sx = pose.scaleX
            sy = pose.scaleY
            sz = pose.scaleZ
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

        val isGate = target.state == GraphNodeState.REVIEW
        val bobY = if (isLeaping) 0f else sin(clockSec * (if (isGate) 4.4f else 2.2f) + (rig.slotIndex + 2) * 1.1f) *
            (if (isGate) 0.006f else 0.0036f)
        val celJump = if (isOrchestrator && celebrationTimer > 0f) {
            max(0f, sin((1.5f - celebrationTimer) * PI.toFloat() * 2.5f)) * 0.022f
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
        handle.animateLife(timeSec = clockSec, status = target.status, phaseOffset = (rig.slotIndex + 2) * 0.85f)

        val baseScale = when {
            isOrchestrator -> 0.30f
            isGate -> 0.28f
            target.isSelected -> 0.27f
            target.state == GraphNodeState.RUNNING -> 0.25f
            else -> 0.24f
        }
        val sqY = 1f - sin(rig.tapSquish * PI.toFloat()) * 0.16f
        val sqXZ = 1f + sin(rig.tapSquish * PI.toFloat()) * 0.12f
        val yaw = when {
            isLeaping -> leapYaw
            lookTarget != null -> NeuralSwarmMath.yawDegreesFacing(livePos, lookTarget).coerceIn(-34f, 34f)
            isGate -> sin(clockSec * 3.0f) * 8f
            else -> sin(clockSec * 0.85f + rig.slotIndex * 1.3f) * 10f
        }
        val pitch = if (isGate) -4f else -11f
        handle.root.components.set(
            TransformComponent(
                Vector3(0f, 0.004f, 0f),
                EulerAngles(pitch, yaw, 0f),
                Vector3(baseScale * sx * sqXZ, baseScale * sy * sqY, baseScale * sz * sqXZ),
            )
        )

        val haloVisible = showRoleHalos && !isLeaping
        rig.haloRing.enabled = haloVisible
        if (haloVisible) {
            val haloCol = when {
                target.isError -> Color4(0.86f, 0.16f, 0.16f, 1f)
                isGate -> Color4(0.92f, 0.48f, 0.05f, 1f)
                isOrchestrator -> Color4(0.80f, 0.14f, 0.44f, 1f)
                target.isSelected -> Color4(0.14f, 0.39f, 0.92f, 1f)
                else -> graphArgbToColor4(target.accentHex)
            }
            rig.haloMat.setBaseColor(haloCol)
            val hs = if (isOrchestrator) 1.0f else if (isGate) 0.96f else 0.78f
            rig.haloRing.components.set(
                TransformComponent(
                    Vector3(0f, -0.019f, 0f),
                    EulerAngles(0f, clockSec * 22f, 0f),
                    Vector3(hs, 1f, hs * 0.58f),
                )
            )
        }

        val showBeacon = !isLeaping && (isGate || target.isError)
        rig.beaconRoot.enabled = showBeacon
        if (showBeacon) {
            val bCol = if (target.isError) Color4(0.90f, 0.18f, 0.18f, 1f) else Color4(0.96f, 0.58f, 0.08f, 1f)
            rig.beaconMat.setBaseColor(bCol)
            rig.beaconMat.setEmissiveColor(bCol.adjustBrightness(0.82f))
            rig.beaconRingMat.setBaseColor(bCol)
            val by = 0.042f + sin(clockSec * 4.6f + rig.slotIndex) * 0.004f
            rig.beaconRoot.components.set(
                TransformComponent(Vector3(0f, by, 0f), EulerAngles(0f, clockSec * 92f, 0f), Vector3(0.76f, 0.76f, 0.76f))
            )
        }

        return livePos
    }

    companion object {
        fun create(
            context: Context,
            initialOrchestratorAsset: String? = null,
        ): AgentGraph3DScene {
            val root = Entity().apply {
                setName("agent_graph_3d_root")
                components.set(
                    TransformComponent(Vector3(0f, 0f, 0f), EulerAngles(0f, 0f, 0f), Vector3(1f, 1f, 1f))
                )
            }
            AgentPod3D.attachStudioLights(root)

            val orchRig = createBotRig(context, root, -1)
            if (!initialOrchestratorAsset.isNullOrBlank()) {
                val created = AgentPod3D.createPod(
                    context = context,
                    initialStatus = AgentStatus.RUNNING,
                    scale = 0.30f,
                    assetPath = initialOrchestratorAsset,
                )
                orchRig.pivot.addChild(created.root)
                orchRig.podHandle = created
                orchRig.loadedAssetPath = initialOrchestratorAsset
            }

            val specRigs = List(TeamOrbitHelper.ORBIT_CAPACITY) { idx -> createBotRig(context, root, idx) }

            val segMesh = MeshResource.createCylinder(height = 1.0f, radius = 0.0014f)
            val photonMesh = MeshResource.createSphere(0.0034f)
            val wires = List(MAX_GRAPH_EDGES) { idx -> createGraphWireRig(root, segMesh, photonMesh, "ag_wire_$idx") }

            // Un-squashed 30mm box with 14mm corner radius scaled down in Z (~5mm) keeps crisp
            // 20dp rounded XY corners matching RoundedCornerShape(20.dp) with smooth chamfered sides.
            val slabMesh = MeshResource.createBox(
                Vector3(BASE_SLAB_W_M, BASE_SLAB_H_M, BASE_SLAB_D_M),
                BASE_SLAB_RADIUS_M,
            )
            val slabs = List(TeamOrbitHelper.ORBIT_CAPACITY + 1) { idx ->
                val mat = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
                    setBaseColor(Color4(0.90f, 0.94f, 0.99f, 1f))
                    setEmissiveColor(Color4(0.04f, 0.06f, 0.12f, 1f))
                    setRoughness(0.14f)
                    setMetallic(0.08f)
                    setOpacity(0.46f)
                    setDepthWrite(false)
                }
                val entity = ModelEntity(slabMesh, mat).apply {
                    setName("ag_card_slab_$idx")
                    enabled = false
                }
                root.addChild(entity)
                GraphCardSlabRig3D(entity, mat)
            }

            return AgentGraph3DScene(
                root = root,
                orchestratorRig = orchRig,
                specialistRigs = specRigs,
                wirePool = wires,
                slabPool = slabs,
            )
        }

        private fun createBotRig(context: Context, parent: Entity, slotIndex: Int): GraphBotRig3D {
            val hitRadius = if (slotIndex < 0) 0.056f else 0.048f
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

            val haloMat = UnlitMaterial.create().apply { setBaseColor(Color4(0.14f, 0.39f, 0.92f, 1f)) }
            val haloRing = ModelEntity(MeshResource.createTorus(0.028f, 0.0245f), haloMat).apply {
                setName("ag_halo_$slotIndex")
                enabled = false
            }

            val beaconRoot = Entity().apply { setName("ag_beacon_$slotIndex"); enabled = false }
            val beaconMat = PhysicallyBasedMaterial.create().apply {
                setBaseColor(Color4(0.96f, 0.58f, 0.08f, 1f))
                setEmissiveColor(Color4(0.84f, 0.48f, 0.06f, 1f))
                setRoughness(0.10f)
            }
            val shard = AgentPod3D.loadGlbOrNull(context, AbstractSculptureCatalog.ASSET_THOUGHT_SHARD)?.apply {
                setName("ag_beacon_shard_$slotIndex")
                AgentPod3D.bindMaterialRecursive(this, beaconMat)
            } ?: ModelEntity(MeshResource.createBox(Vector3(0.010f, 0.014f, 0.010f), 0.002f), beaconMat).apply {
                setName("ag_beacon_shard_$slotIndex")
                components.set(TransformComponent(Vector3(0f, 0f, 0f), EulerAngles(45f, 0f, 45f), Vector3(1f, 1f, 1f)))
            }
            val beaconRingMat = UnlitMaterial.create().apply { setBaseColor(Color4(0.96f, 0.58f, 0.08f, 1f)) }
            val beaconRing = ModelEntity(MeshResource.createTorus(0.014f, 0.012f), beaconRingMat)
            beaconRoot.addChild(shard)
            beaconRoot.addChild(beaconRing)

            pivot.addChild(haloRing)
            pivot.addChild(beaconRoot)
            parent.addChild(pivot)

            return GraphBotRig3D(
                slotIndex = slotIndex,
                pivot = pivot,
                haloRing = haloRing,
                haloMat = haloMat,
                beaconRoot = beaconRoot,
                beaconMat = beaconMat,
                beaconRingMat = beaconRingMat,
            )
        }
    }
}

private fun createGraphWireRig(
    parent: Entity,
    segMesh: MeshResource,
    photonMesh: MeshResource,
    prefix: String,
): GraphWireRig3D {
    val root = Entity().apply { setName(prefix); enabled = false }
    val baseMat = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(Color4(0.14f, 0.39f, 0.92f, 0.66f))
        setEmissiveColor(Color4(0.06f, 0.14f, 0.32f, 1f))
        setRoughness(0.14f)
        setOpacity(0.66f)
        setDepthWrite(false)
    }
    val segments = List(GRAPH_WIRE_SEGMENTS) { s ->
        ModelEntity(segMesh, baseMat).apply { setName("${prefix}_s_$s"); root.addChild(this) }
    }
    val photonMat = UnlitMaterial.create().apply { setBaseColor(Color4(0.14f, 0.86f, 0.52f, 1f)) }
    val photons = List(GRAPH_PHOTON_COUNT) { idx ->
        ModelEntity(photonMesh, photonMat).apply { setName("${prefix}_p_$idx"); enabled = false; root.addChild(this) }
    }
    parent.addChild(root)
    return GraphWireRig3D(root, segments, baseMat, photons, photonMat)
}

private fun updateGraphWireRig(
    wire: GraphWireRig3D,
    p0: WirePoint3f,
    p1: WirePoint3f,
    archY: Float,
    archZ: Float,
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

    val ctrl = VibeKanban3DMath.neuralArcControlPoint(p0, p1, archY = archY, archZ = archZ)
    for (s in 0 until GRAPH_WIRE_SEGMENTS) {
        val u0 = s.toFloat() / GRAPH_WIRE_SEGMENTS
        val u1 = (s + 1).toFloat() / GRAPH_WIRE_SEGMENTS
        val a = NeuralSwarmMath.evalQuadraticBezier(p0, ctrl, p1, u0)
        val b = NeuralSwarmMath.evalQuadraticBezier(p0, ctrl, p1, u1)
        val tf = NeuralSwarmMath.computeSegmentTransform(a, b)
        val midU = (u0 + u1) * 0.5f
        val d = abs(midU - pulseU)
        val swell = 1.0f + exp(-(d * d) / 0.018f) * 1.45f + sin(midU * 8f - clockSec * 3f) * 0.08f
        wire.segments[s].components.set(
            TransformComponent(Vector3(tf.midX, tf.midY, tf.midZ), tf.toQuat(), Vector3(swell, tf.length * 1.05f, swell))
        )
    }

    for (idx in wire.photons.indices) {
        val u = pulseU - idx * 0.055f
        val bead = wire.photons[idx]
        if (u in 0.02f..0.98f) {
            bead.enabled = true
            val pt = NeuralSwarmMath.evalQuadraticBezier(p0, ctrl, p1, u)
            val env = sin(u * PI.toFloat()).coerceAtLeast(0.32f) * (1f - idx * 0.19f)
            bead.components.set(
                TransformComponent(Vector3(pt.x, pt.y, pt.z), EulerAngles(0f, 0f, 0f), Vector3(env, env, env))
            )
        } else {
            bead.enabled = false
        }
    }
}

private fun graphArgbToColor4(argb: Long): Color4 {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    return Color4(r, g, b, 1f)
}
