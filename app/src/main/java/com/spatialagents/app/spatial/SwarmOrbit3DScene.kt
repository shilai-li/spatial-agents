package com.spatialagents.app.spatial

import android.content.Context
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.spatialagents.app.backend.AgentRolePreset
import com.spatialagents.app.backend.AgentSession
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.OrbitSlotAssignment
import com.spatialagents.app.backend.TeamOrbitHelper
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val THOUGHT_SHARDS_PER_SLOT = 2
private const val MONOLITH_COUNT = 5
private const val CRYSTAL_MICRO_SHARDS = 3

private class AbstractCoreRig(
    val knotRoot: Entity,
    val knotMesh: Entity,
    val knotPearl: ModelEntity,
    val knotPearlMaterial: PhysicallyBasedMaterial,
    val knotHalo: ModelEntity,
    val knotHaloMaterial: UnlitMaterial,
    val crystalRoot: Entity,
    val crystalCluster: Entity,
    val crystalMicroShards: List<Entity>,
    val crystalMicroMaterial: PhysicallyBasedMaterial,
    val gyroRoot: Entity,
    val gyroHeart: ModelEntity,
    val gyroHeartMaterial: PhysicallyBasedMaterial,
    val gyroRing1: ModelEntity,
    val gyroRing2: ModelEntity,
    val gyroRing3: ModelEntity,
    val gyroAccentMaterial: UnlitMaterial,
    val monolithRoot: Entity,
    val monolithSlabs: List<Entity>,
    val monolithCenterMaterial: PhysicallyBasedMaterial,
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
    val thoughtShards: List<Entity>,
    val thoughtShardMat: PhysicallyBasedMaterial,
    var podHandle: AgentPod3DHandle? = null,
    var loadedAssetPath: String? = null,
)

/**
 * Reusable pure-ECS 3D Swarm Orbit Sculpture rig shared across:
 * 1. Embedded 2D+3D Hub stage (`SwarmOrbit3DView`, tilted 18° toward user, elliptical orbit)
 * 2. Freestanding Shared Space Tabletop Sculpture (`SwarmOrbitDeskScreen`, flat horizontal circular
 *    sculpture ready to rest directly on a physical desk surface!)
 * 3. Full Space MR Room Mode (`RoomModeStageScreen`, anchored to a real detected `TABLE` plane!)
 */
class SwarmOrbit3DScene private constructor(
    val root: Entity,
    private val coreRig: AbstractCoreRig,
    private val trackRing: ModelEntity,
    private val trackMaterial: UnlitMaterial,
    private val rippleBaseRoot: Entity,
    private val rippleDish: Entity?,
    private val rippleOuterRing: ModelEntity,
    private val slotRigs: List<OrbitSlotRig>,
    private val tabletopMode: Boolean,
) {
    private val orbitRadiusX = 0.130f
    private val orbitRadiusZ = if (tabletopMode) 0.130f else 0.060f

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
    ) {
        val hasApproval = slots.any { s ->
            val ag = s?.boundAgentId?.let { agentsById[it] }
            ag?.status == AgentStatus.NEEDS_APPROVAL
        }

        // 1. Accent palette driven by live swarm state
        val trackColor = when {
            isDragHovering -> Color4(0.06f, 0.78f, 0.96f, 1f)
            hasApproval -> Color4(0.95f, 0.62f, 0.14f, 1f)
            isTeamRunning -> Color4(0.10f, 0.76f, 0.56f, 1f)
            else -> Color4(0.24f, 0.52f, 0.92f, 1f)
        }
        trackMaterial.setBaseColor(trackColor)

        // 2. Animate active Kinetic Abstract Workspace Core
        coreRig.knotRoot.enabled = (activeCore == CoreSculptureOption.TORUS_KNOT)
        coreRig.crystalRoot.enabled = (activeCore == CoreSculptureOption.CRYSTAL_PRISM)
        coreRig.gyroRoot.enabled = (activeCore == CoreSculptureOption.GYRO_RINGS)
        coreRig.monolithRoot.enabled = (activeCore == CoreSculptureOption.MONOLITHS)

        val breath = 1.0f + sin(clockSec * (if (isTeamRunning) 3.0f else 1.6f)) * 0.048f
        val coreBobY = (if (tabletopMode) 0.042f else 0.012f) + sin(clockSec * 1.7f) * 0.0045f
        val spinRate = if (isTeamRunning) 38f else 16f

        when (activeCore) {
            CoreSculptureOption.TORUS_KNOT -> {
                coreRig.knotPearlMaterial.setBaseColor(trackColor)
                coreRig.knotPearlMaterial.setEmissiveColor(trackColor.adjustBrightness(0.85f))
                coreRig.knotHaloMaterial.setBaseColor(trackColor)
                coreRig.knotMesh.components.set(
                    TransformComponent(
                        Vector3(0f, coreBobY, 0f),
                        EulerAngles(20f + sin(clockSec) * 9f, clockSec * spinRate, 12f),
                        Vector3(breath, breath, breath),
                    )
                )
                coreRig.knotPearl.components.set(
                    TransformComponent(Vector3(0f, coreBobY, 0f), EulerAngles(0f, 0f, 0f), Vector3(1f, 1f, 1f))
                )
                coreRig.knotHalo.components.set(
                    TransformComponent(Vector3(0f, coreBobY, 0f), EulerAngles(62f, -clockSec * 46f, 18f), Vector3(1f, 1f, 1f))
                )
            }

            CoreSculptureOption.CRYSTAL_PRISM -> {
                coreRig.crystalMicroMaterial.setBaseColor(trackColor)
                coreRig.crystalMicroMaterial.setEmissiveColor(trackColor.adjustBrightness(0.8f))
                coreRig.crystalCluster.components.set(
                    TransformComponent(
                        Vector3(0f, coreBobY, 0f),
                        EulerAngles(8f, clockSec * spinRate, 6f),
                        Vector3(breath, breath * 1.06f, breath),
                    )
                )
                for (m in coreRig.crystalMicroShards.indices) {
                    val ma = clockSec * 1.6f + m * (PI.toFloat() * 2f / CRYSTAL_MICRO_SHARDS)
                    coreRig.crystalMicroShards[m].components.set(
                        TransformComponent(
                            Vector3(cos(ma) * 0.042f, coreBobY + sin(ma * 2f) * 0.009f, sin(ma) * 0.042f),
                            EulerAngles(ma * 42f, ma * 80f, 0f),
                            Vector3(0.68f, 0.85f, 0.68f),
                        )
                    )
                }
            }

            CoreSculptureOption.GYRO_RINGS -> {
                coreRig.gyroHeartMaterial.setBaseColor(trackColor)
                coreRig.gyroHeartMaterial.setEmissiveColor(trackColor.adjustBrightness(0.85f))
                coreRig.gyroAccentMaterial.setBaseColor(trackColor)
                coreRig.gyroHeart.components.set(
                    TransformComponent(Vector3(0f, coreBobY, 0f), EulerAngles(0f, 0f, 0f), Vector3(breath, breath, breath))
                )
                coreRig.gyroRing1.components.set(
                    TransformComponent(Vector3(0f, coreBobY, 0f), EulerAngles(clockSec * 48f, clockSec * 28f, 0f), Vector3(1f, 1f, 1f))
                )
                coreRig.gyroRing2.components.set(
                    TransformComponent(Vector3(0f, coreBobY, 0f), EulerAngles(-clockSec * 34f, 45f, clockSec * 40f), Vector3(1f, 1f, 1f))
                )
                coreRig.gyroRing3.components.set(
                    TransformComponent(Vector3(0f, coreBobY, 0f), EulerAngles(70f, -clockSec * 26f, 22f), Vector3(1f, 1f, 1f))
                )
            }

            CoreSculptureOption.MONOLITHS,
            CoreSculptureOption.AUTO_WORKSPACE,
            -> {
                coreRig.monolithCenterMaterial.setBaseColor(trackColor)
                coreRig.monolithCenterMaterial.setEmissiveColor(trackColor.adjustBrightness(0.85f))
                for (k in coreRig.monolithSlabs.indices) {
                    val offset = k - 2
                    val slabY = coreBobY + offset * 0.0115f + sin(clockSec * 2.2f + k * 0.8f) * 0.0028f
                    val rotY = clockSec * (if (isTeamRunning) 34f else 14f) + k * 34f
                    val sx = 1.0f - abs(offset) * 0.12f
                    coreRig.monolithSlabs[k].components.set(
                        TransformComponent(
                            Vector3(sin(clockSec + k) * 0.003f, slabY, cos(clockSec + k) * 0.003f),
                            EulerAngles(4f, rotY, 0f),
                            Vector3(sx, 1f, sx),
                        )
                    )
                }
            }
        }

        // 3. Translucent Cloud Crystal Topographic Ripple Base (circular on tabletop, elliptical in 2D hub)
        rippleBaseRoot.enabled = showRippleBase
        if (showRippleBase) {
            val swayYaw = sin(clockSec * 0.45f) * 6.5f
            val baseY = if (tabletopMode) 0.006f else -0.028f
            val dishScaleZ = if (tabletopMode) 1.95f else 1.0f
            rippleDish?.components?.set(
                TransformComponent(
                    Vector3(0f, baseY, 0f),
                    EulerAngles(0f, swayYaw, 0f),
                    Vector3(1f, 1f, dishScaleZ),
                )
            )
            rippleOuterRing.components.set(
                TransformComponent(
                    Vector3(0f, baseY - 0.005f, 0f),
                    EulerAngles(0f, -swayYaw * 0.6f, 0f),
                    Vector3(1.0f, 1.0f, if (tabletopMode) 1.0f else 0.51f),
                )
            )
        }

        // 4. Update each of the 4 orbital slots
        val baseBotLiftY = if (tabletopMode) 0.032f else 0.0f
        for (i in 0 until TeamOrbitHelper.ORBIT_CAPACITY) {
            val slotRig = slotRigs[i]
            val assignment = slots.getOrNull(i)
            val bobY = baseBotLiftY + sin(orbitAngleRad * 2f + i * 1.57f) * 0.007f
            val pos = TeamOrbitHelper.computeOrbitLocalPosition(
                slotIndex = i,
                totalSlots = TeamOrbitHelper.ORBIT_CAPACITY,
                angleRad = orbitAngleRad,
                radiusX = orbitRadiusX,
                radiusZ = orbitRadiusZ,
                bobY = bobY,
            )
            slotRig.pivot.components.set(
                TransformComponent(Vector3(pos.x, pos.y, pos.z), EulerAngles(0f, 0f, 0f), Vector3(1f, 1f, 1f))
            )

            if (assignment == null) {
                slotRig.emptyMarker.enabled = true
                slotRig.roleHalo.enabled = false
                slotRig.roleCrownRoot.enabled = false
                slotRig.statusBeaconRoot.enabled = false
                slotRig.thoughtShards.forEach { it.enabled = false }
                slotRig.podHandle?.root?.enabled = false

                val padColor = if (isDragHovering) {
                    Color4(0.08f, 0.82f, 0.98f, 1f)
                } else {
                    Color4(0.42f, 0.56f, 0.74f, 1f)
                }
                slotRig.emptyMarkerMaterial.setBaseColor(padColor)
                val padScale = if (isDragHovering) 1.22f else 1.0f
                slotRig.emptyMarker.components.set(
                    TransformComponent(
                        Vector3(0f, -0.010f, 0f),
                        EulerAngles(0f, orbitAngleRad * 28f, 0f),
                        Vector3(padScale, padScale, padScale),
                    )
                )
            } else {
                slotRig.emptyMarker.enabled = false
                slotRig.roleHalo.enabled = true

                val boundAgent = assignment.boundAgentId?.let { agentsById[it] }
                val liveStatus = boundAgent?.status
                    ?: if (isTeamRunning) AgentStatus.RUNNING else AgentStatus.IDLE

                val desiredAsset = BotStyleCatalog.resolveAssetPath(
                    selectedStyle = selectedBotStyle,
                    role = assignment.role,
                    agentId = boundAgent?.id,
                    agentName = boundAgent?.name,
                    agentRole = boundAgent?.role,
                )

                if (slotRig.podHandle == null || slotRig.loadedAssetPath != desiredAsset) {
                    slotRig.podHandle?.root?.let { oldRoot ->
                        oldRoot.removeFromParent()
                        oldRoot.destroy(true)
                    }
                    val created = AgentPod3D.createPod(
                        context = context,
                        initialStatus = liveStatus,
                        scale = 0.44f,
                        assetPath = desiredAsset,
                    )
                    slotRig.pivot.addChild(created.root)
                    slotRig.podHandle = created
                    slotRig.loadedAssetPath = desiredAsset
                }
                val handle = slotRig.podHandle!!
                handle.root.enabled = true
                handle.updateStatus(liveStatus)
                handle.animateLife(
                    timeSec = clockSec,
                    status = liveStatus,
                    phaseOffset = i * 1.15f,
                )

                val isFocused = focusedSlotIndex == i
                val podScale = if (isFocused) 0.51f else 0.43f
                // On tabletop, bots gently face outward around the sculpture; in 2D hub, face viewer
                val pitch = if (tabletopMode) -4f else -16f
                val yaw = if (tabletopMode) {
                    -((orbitAngleRad + i * PI.toFloat() * 0.5f) * 180f / PI.toFloat()) + 90f
                } else {
                    sin(orbitAngleRad + i * 1.57f) * 14f
                }
                handle.root.components.set(
                    TransformComponent(
                        Vector3(0f, 0.016f, 0f),
                        EulerAngles(pitch, yaw, 0f),
                        Vector3(podScale, podScale, podScale),
                    )
                )

                val roleCol = assignment.role.accentRgb.toColor4()
                slotRig.roleHaloMaterial.setBaseColor(roleCol)
                val haloScale = if (isFocused) 1.18f else 1.0f
                slotRig.roleHalo.components.set(
                    TransformComponent(
                        Vector3(0f, -0.022f, 0f),
                        EulerAngles(0f, 0f, 0f),
                        Vector3(haloScale, haloScale, haloScale),
                    )
                )

                slotRig.roleCrownRoot.enabled = showRoleHalos
                if (showRoleHalos) {
                    slotRig.roleCrownRingMat.setBaseColor(roleCol)
                    slotRig.roleCrownSatMat.setBaseColor(roleCol)
                    slotRig.roleCrownSatMat.setEmissiveColor(roleCol.adjustBrightness(0.85f))
                    animateRoleCrown(slotRig, assignment.role, clockSec, i)
                }

                val showBeacon = showThoughtShards &&
                    (liveStatus == AgentStatus.NEEDS_APPROVAL || liveStatus == AgentStatus.ERROR)
                slotRig.statusBeaconRoot.enabled = showBeacon
                if (showBeacon) {
                    val isErr = liveStatus == AgentStatus.ERROR
                    val beaconCol = if (isErr) {
                        Color4(0.95f, 0.24f, 0.26f, 1f)
                    } else {
                        Color4(0.99f, 0.64f, 0.12f, 1f)
                    }
                    slotRig.statusBeaconMat.setBaseColor(beaconCol)
                    slotRig.statusBeaconMat.setEmissiveColor(beaconCol.adjustBrightness(0.95f))
                    slotRig.statusBeaconRingMat.setBaseColor(beaconCol)

                    val hoverY = 0.070f + sin(clockSec * 4.5f + i) * 0.0045f
                    slotRig.statusBeaconShard.components.set(
                        TransformComponent(
                            Vector3(0f, hoverY, 0f),
                            EulerAngles(if (isErr) 22f else 0f, clockSec * 120f, if (isErr) 22f else 0f),
                            Vector3(0.95f, 1.20f, 0.95f),
                        )
                    )
                    slotRig.statusBeaconRing.components.set(
                        TransformComponent(
                            Vector3(0f, hoverY, 0f),
                            EulerAngles(74f, -clockSec * 95f, 0f),
                            Vector3(1f, 1f, 1f),
                        )
                    )
                }

                val emitShards = showThoughtShards && (liveStatus == AgentStatus.RUNNING)
                slotRig.thoughtShardMat.setBaseColor(roleCol)
                slotRig.thoughtShardMat.setEmissiveColor(roleCol.adjustBrightness(0.9f))
                val apexY = if (tabletopMode) 0.112f else 0.068f
                val targetY = if (tabletopMode) 0.044f else 0.014f
                for (k in slotRig.thoughtShards.indices) {
                    val shard = slotRig.thoughtShards[k]
                    shard.enabled = emitShards
                    if (emitShards) {
                        val u = ((clockSec * 0.56f + i * 0.23f + k.toFloat() / THOUGHT_SHARDS_PER_SLOT) % 1.0f)
                        val inv = 1.0f - u
                        val sx = inv * inv * pos.x + 2f * inv * u * (pos.x * 0.5f)
                        val sy = inv * inv * (pos.y + 0.022f) + 2f * inv * u * apexY + u * u * targetY
                        val sz = inv * inv * pos.z + 2f * inv * u * (pos.z * 0.5f)
                        val envelope = sin(u * PI.toFloat()).coerceAtLeast(0.05f) * 0.65f
                        shard.components.set(
                            TransformComponent(
                                Vector3(sx, sy, sz),
                                EulerAngles(clockSec * 145f + k * 60f, clockSec * 190f, u * 180f),
                                Vector3(envelope, envelope * 1.25f, envelope),
                            )
                        )
                    }
                }
            }
        }
    }

    companion object {
        fun create(
            context: Context,
            tabletopMode: Boolean,
            scale: Float = 1.0f,
            attachLights: Boolean = true,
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
            }

            val coreRig = buildAbstractCoreRig(context, orbitRoot)

            val trackMaterial = UnlitMaterial.create().apply {
                setBaseColor(Color4(0.24f, 0.52f, 0.92f, 1f))
            }
            val trackRing = ModelEntity(
                MeshResource.createTorus(outerRingRadius = 0.133f, innerRingRadius = 0.128f),
                trackMaterial,
            ).apply {
                setName("orbit_track_ring")
                components.set(
                    TransformComponent(
                        Vector3(0f, if (tabletopMode) 0.018f else -0.012f, 0f),
                        EulerAngles(0f, 0f, 0f),
                        Vector3(1.0f, 1.0f, if (tabletopMode) 1.0f else 0.46f),
                    )
                )
            }
            orbitRoot.addChild(trackRing)

            // Cloud Crystal Translucent Topographic Ripple Pedestal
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
            val rippleOuterMat = UnlitMaterial.create().apply {
                setBaseColor(Color4(0.76f, 0.88f, 1.0f, 1f))
            }
            val rippleOuterRing = ModelEntity(
                MeshResource.createTorus(outerRingRadius = 0.168f, innerRingRadius = 0.165f),
                rippleOuterMat,
            ).apply { setName("ripple_outer_ring") }
            rippleBaseRoot.addChild(rippleOuterRing)
            orbitRoot.addChild(rippleBaseRoot)

            val slotRigs = List(TeamOrbitHelper.ORBIT_CAPACITY) { idx ->
                val pivot = Entity().apply { setName("orbit_slot_$idx") }
                val emptyMat = UnlitMaterial.create().apply {
                    setBaseColor(Color4(0.42f, 0.56f, 0.74f, 1f))
                }
                val emptyMarker = ModelEntity(
                    MeshResource.createTorus(outerRingRadius = 0.024f, innerRingRadius = 0.019f),
                    emptyMat,
                ).apply { setName("orbit_slot_empty_$idx") }

                val roleHaloMat = UnlitMaterial.create().apply {
                    setBaseColor(Color4(0.20f, 0.75f, 0.95f, 1f))
                }
                val roleHalo = ModelEntity(
                    MeshResource.createTorus(outerRingRadius = 0.035f, innerRingRadius = 0.030f),
                    roleHaloMat,
                ).apply {
                    setName("orbit_slot_role_halo_$idx")
                    enabled = false
                }

                val roleCrownRoot = Entity().apply {
                    setName("orbit_slot_crown_$idx")
                    enabled = false
                }
                val roleCrownRingMat = UnlitMaterial.create().apply {
                    setBaseColor(Color4(0.20f, 0.75f, 0.95f, 1f))
                }
                val roleCrownRing1 = ModelEntity(
                    MeshResource.createTorus(outerRingRadius = 0.019f, innerRingRadius = 0.017f),
                    roleCrownRingMat,
                ).apply { setName("crown_ring1_$idx") }
                val roleCrownRing2 = ModelEntity(
                    MeshResource.createTorus(outerRingRadius = 0.015f, innerRingRadius = 0.0132f),
                    roleCrownRingMat,
                ).apply { setName("crown_ring2_$idx") }

                val roleCrownSatMat = PhysicallyBasedMaterial.create().apply {
                    setBaseColor(Color4(0.20f, 0.75f, 0.95f, 1f))
                    setEmissiveColor(Color4(0.18f, 0.65f, 0.85f, 1f))
                    setRoughness(0.14f)
                    setMetallic(0.12f)
                }
                val roleCrownSatellites = List(3) { sIdx ->
                    ModelEntity(
                        MeshResource.createBox(Vector3(0.0055f, 0.0055f, 0.0055f), 0.001f),
                        roleCrownSatMat,
                    ).apply { setName("crown_sat_${idx}_$sIdx") }
                }
                roleCrownRoot.addChild(roleCrownRing1)
                roleCrownRoot.addChild(roleCrownRing2)
                roleCrownSatellites.forEach { roleCrownRoot.addChild(it) }

                val statusBeaconRoot = Entity().apply {
                    setName("status_beacon_$idx")
                    enabled = false
                }
                val statusBeaconMat = PhysicallyBasedMaterial.create().apply {
                    setBaseColor(Color4(0.99f, 0.64f, 0.12f, 1f))
                    setEmissiveColor(Color4(0.95f, 0.56f, 0.08f, 1f))
                    setRoughness(0.10f)
                    setMetallic(0.15f)
                }
                val statusBeaconShard = loadShardOrFallback(context, statusBeaconMat, "beacon_shard_$idx")
                val statusBeaconRingMat = UnlitMaterial.create().apply {
                    setBaseColor(Color4(0.99f, 0.64f, 0.12f, 1f))
                }
                val statusBeaconRing = ModelEntity(
                    MeshResource.createTorus(outerRingRadius = 0.016f, innerRingRadius = 0.014f),
                    statusBeaconRingMat,
                ).apply { setName("beacon_ring_$idx") }
                statusBeaconRoot.addChild(statusBeaconShard)
                statusBeaconRoot.addChild(statusBeaconRing)

                val thoughtShardMat = PhysicallyBasedMaterial.create().apply {
                    setBaseColor(Color4(0.22f, 0.68f, 0.98f, 1f))
                    setEmissiveColor(Color4(0.20f, 0.60f, 0.92f, 1f))
                    setRoughness(0.08f)
                    setMetallic(0.14f)
                }
                val thoughtShards = List(THOUGHT_SHARDS_PER_SLOT) { k ->
                    loadShardOrFallback(context, thoughtShardMat, "thought_shard_${idx}_$k").apply {
                        enabled = false
                        orbitRoot.addChild(this)
                    }
                }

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
                    thoughtShards = thoughtShards,
                    thoughtShardMat = thoughtShardMat,
                )
            }

            if (attachLights) {
                AgentPod3D.attachStudioLights(orbitRoot)
            }

            return SwarmOrbit3DScene(
                root = orbitRoot,
                coreRig = coreRig,
                trackRing = trackRing,
                trackMaterial = trackMaterial,
                rippleBaseRoot = rippleBaseRoot,
                rippleDish = rippleDish,
                rippleOuterRing = rippleOuterRing,
                slotRigs = slotRigs,
                tabletopMode = tabletopMode,
            )
        }
    }
}

private fun buildAbstractCoreRig(context: Context, orbitRoot: Entity): AbstractCoreRig {
    val knotRoot = Entity().apply { setName("core_knot_root") }
    val knotMesh = AgentPod3D.loadGlbOrNull(context, AbstractSculptureCatalog.ASSET_TORUS_KNOT)
        ?: ModelEntity(
            MeshResource.createTorus(outerRingRadius = 0.032f, innerRingRadius = 0.022f),
            PhysicallyBasedMaterial.create().apply {
                setBaseColor(Color4(0.80f, 0.90f, 1.0f, 1f))
                setEmissiveColor(Color4(0.32f, 0.44f, 0.62f, 1f))
                setRoughness(0.14f)
            },
        )
    knotMesh.setName("core_knot_mesh")
    val knotPearlMaterial = PhysicallyBasedMaterial.create().apply {
        setBaseColor(Color4(0.24f, 0.62f, 0.98f, 1f))
        setEmissiveColor(Color4(0.20f, 0.56f, 0.92f, 1f))
        setRoughness(0.10f)
        setMetallic(0.20f)
    }
    val knotPearl = ModelEntity(MeshResource.createSphere(0.011f), knotPearlMaterial).apply {
        setName("core_knot_pearl")
    }
    val knotHaloMaterial = UnlitMaterial.create().apply {
        setBaseColor(Color4(0.24f, 0.58f, 0.95f, 1f))
    }
    val knotHalo = ModelEntity(
        MeshResource.createTorus(outerRingRadius = 0.046f, innerRingRadius = 0.0435f),
        knotHaloMaterial,
    ).apply { setName("core_knot_halo") }
    knotRoot.addChild(knotMesh)
    knotRoot.addChild(knotPearl)
    knotRoot.addChild(knotHalo)
    orbitRoot.addChild(knotRoot)

    val crystalRoot = Entity().apply {
        setName("core_crystal_root")
        enabled = false
    }
    val crystalCluster = AgentPod3D.loadGlbOrNull(context, AbstractSculptureCatalog.ASSET_CRYSTAL_PRISM)
        ?: ModelEntity(MeshResource.createSphere(0.024f), knotPearlMaterial)
    crystalCluster.setName("core_crystal_cluster")
    val crystalMicroMaterial = PhysicallyBasedMaterial.create().apply {
        setBaseColor(Color4(0.28f, 0.68f, 0.99f, 1f))
        setEmissiveColor(Color4(0.24f, 0.62f, 0.95f, 1f))
        setRoughness(0.10f)
        setMetallic(0.14f)
    }
    val crystalMicroShards = List(CRYSTAL_MICRO_SHARDS) { idx ->
        loadShardOrFallback(context, crystalMicroMaterial, "core_crystal_micro_$idx").also {
            crystalRoot.addChild(it)
        }
    }
    crystalRoot.addChild(crystalCluster)
    orbitRoot.addChild(crystalRoot)

    val gyroRoot = Entity().apply {
        setName("core_gyro_root")
        enabled = false
    }
    val gyroHeartMaterial = PhysicallyBasedMaterial.create().apply {
        setBaseColor(Color4(0.24f, 0.62f, 0.98f, 1f))
        setEmissiveColor(Color4(0.20f, 0.56f, 0.92f, 1f))
        setRoughness(0.08f)
        setMetallic(0.25f)
    }
    val gyroHeart = ModelEntity(MeshResource.createSphere(0.014f), gyroHeartMaterial).apply {
        setName("core_gyro_heart")
    }
    val gyroPorcelainMat = UnlitMaterial.create().apply {
        setBaseColor(Color4(0.90f, 0.95f, 1.0f, 1f))
    }
    val gyroAccentMaterial = UnlitMaterial.create().apply {
        setBaseColor(Color4(0.24f, 0.62f, 0.98f, 1f))
    }
    val gyroRing1 = ModelEntity(MeshResource.createTorus(0.025f, 0.023f), gyroPorcelainMat)
    val gyroRing2 = ModelEntity(MeshResource.createTorus(0.035f, 0.033f), gyroAccentMaterial)
    val gyroRing3 = ModelEntity(MeshResource.createTorus(0.045f, 0.043f), gyroPorcelainMat)
    gyroRoot.addChild(gyroHeart)
    gyroRoot.addChild(gyroRing1)
    gyroRoot.addChild(gyroRing2)
    gyroRoot.addChild(gyroRing3)
    orbitRoot.addChild(gyroRoot)

    val monolithRoot = Entity().apply {
        setName("core_monolith_root")
        enabled = false
    }
    val monolithCenterMaterial = PhysicallyBasedMaterial.create().apply {
        setBaseColor(Color4(0.24f, 0.62f, 0.98f, 1f))
        setEmissiveColor(Color4(0.20f, 0.56f, 0.92f, 1f))
        setRoughness(0.14f)
        setMetallic(0.10f)
    }
    val monolithSlabs = List(MONOLITH_COUNT) { idx ->
        val loaded = AgentPod3D.loadGlbOrNull(context, AbstractSculptureCatalog.ASSET_MONOLITH_SLAB)
            ?: ModelEntity(
                MeshResource.createBox(Vector3(0.042f, 0.0055f, 0.024f), 0.0012f),
                if (idx == 2) monolithCenterMaterial else gyroHeartMaterial,
            )
        loaded.setName("core_monolith_slab_$idx")
        if (idx == 2) {
            AgentPod3D.bindMaterialRecursive(loaded, monolithCenterMaterial)
        }
        monolithRoot.addChild(loaded)
        loaded
    }
    orbitRoot.addChild(monolithRoot)

    return AbstractCoreRig(
        knotRoot = knotRoot,
        knotMesh = knotMesh,
        knotPearl = knotPearl,
        knotPearlMaterial = knotPearlMaterial,
        knotHalo = knotHalo,
        knotHaloMaterial = knotHaloMaterial,
        crystalRoot = crystalRoot,
        crystalCluster = crystalCluster,
        crystalMicroShards = crystalMicroShards,
        crystalMicroMaterial = crystalMicroMaterial,
        gyroRoot = gyroRoot,
        gyroHeart = gyroHeart,
        gyroHeartMaterial = gyroHeartMaterial,
        gyroRing1 = gyroRing1,
        gyroRing2 = gyroRing2,
        gyroRing3 = gyroRing3,
        gyroAccentMaterial = gyroAccentMaterial,
        monolithRoot = monolithRoot,
        monolithSlabs = monolithSlabs,
        monolithCenterMaterial = monolithCenterMaterial,
    )
}

private fun animateRoleCrown(
    slotRig: OrbitSlotRig,
    role: AgentRolePreset,
    t: Float,
    slotIndex: Int,
) {
    val crownY = 0.052f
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
                        TransformComponent(
                            Vector3(0f, crownY + 0.008f + sin(t * 3f + slotIndex) * 0.0025f, 0f),
                            EulerAngles(45f, -t * 90f, 45f),
                            Vector3(1f, 1f, 1f),
                        )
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
                    TransformComponent(
                        Vector3(cos(ca) * 0.024f, crownY + sin(ca * 2f) * 0.003f, sin(ca) * 0.020f),
                        EulerAngles(t * 72f, t * 52f, sIdx * 30f),
                        Vector3(0.9f, 0.9f, 0.9f),
                    )
                )
            }
        }

        AgentRolePreset.QA -> {
            slotRig.roleCrownRing1.enabled = true
            slotRig.roleCrownRing2.enabled = true
            slotRig.roleCrownSatellites.forEach { it.enabled = false }
            slotRig.roleCrownRing1.components.set(
                TransformComponent(Vector3(0f, crownY, 0f), EulerAngles(42f, t * 78f, 0f), Vector3(0.95f, 0.95f, 0.95f))
            )
            slotRig.roleCrownRing2.components.set(
                TransformComponent(Vector3(0f, crownY, 0f), EulerAngles(-42f, -t * 78f, 45f), Vector3(0.95f, 0.95f, 0.95f))
            )
        }

        AgentRolePreset.REVIEWER -> {
            slotRig.roleCrownRing1.enabled = true
            slotRig.roleCrownRing2.enabled = false
            slotRig.roleCrownSatellites.forEach { it.enabled = false }
            slotRig.roleCrownRing1.components.set(
                TransformComponent(Vector3(0f, crownY, 0f), EulerAngles(72f, t * 46f, 18f), Vector3(1.05f, 1.05f, 1.05f))
            )
        }

        AgentRolePreset.RESEARCHER -> {
            slotRig.roleCrownRing1.enabled = false
            slotRig.roleCrownRing2.enabled = false
            slotRig.roleCrownSatellites.forEachIndexed { sIdx, sat ->
                sat.enabled = (sIdx < 2)
                if (sIdx < 2) {
                    val side = if (sIdx == 0) -1f else 1f
                    sat.components.set(
                        TransformComponent(
                            Vector3(side * 0.013f, crownY + side * sin(t * 2.8f) * 0.003f, 0f),
                            EulerAngles(35f, side * t * 80f, 45f),
                            Vector3(0.85f, 1.25f, 0.85f),
                        )
                    )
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

private fun RgbColor.toColor4(): Color4 = Color4(r, g, b, a)
