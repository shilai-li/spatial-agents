package com.spatialagents.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.layout.Box3D
import com.pico.spatial.ui.foundation.layout.requiredDepth
import com.spatialagents.app.backend.AgentSession
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.OrbitSlotAssignment
import com.spatialagents.app.backend.TeamOrbitHelper
import com.spatialagents.app.spatial.AgentPod3D
import com.spatialagents.app.spatial.AgentPod3DHandle
import com.spatialagents.app.spatial.BotStyleCatalog
import com.spatialagents.app.spatial.BotStyleController
import com.spatialagents.app.spatial.RgbColor
import kotlinx.coroutines.delay
import kotlin.math.sin

private class OrbitSlotRig(
    val pivot: Entity,
    val emptyMarker: ModelEntity,
    val emptyMarkerMaterial: UnlitMaterial,
    val roleHalo: ModelEntity,
    val roleHaloMaterial: UnlitMaterial,
    var podHandle: AgentPod3DHandle? = null,
    var loadedAssetPath: String? = null,
)

private class SwarmOrbitSceneRig(
    val orbitRoot: Entity,
    val coreSphere: ModelEntity,
    val coreMaterial: PhysicallyBasedMaterial,
    val coreRing: ModelEntity,
    val coreRingMaterial: UnlitMaterial,
    val trackRing: ModelEntity,
    val trackMaterial: UnlitMaterial,
    val slotRigs: List<OrbitSlotRig>,
)

/**
 * Embedded 3D Volumetric-style orbital stage living directly inside the 2D Planar Hub window.
 * Uses PICO OS 6.3's native 640dp Planar Z-depth via [Box3D] + [SpatialView] to render:
 * - A central glowing Project Core orb
 * - An angled 3D orbital track ring (highlights bright cyan when dragging a role over it)
 * - 4 orbital slots displaying either empty drop pads or live orbiting Blender `.glb` Cute Dot bots
 *   colored by both their live [AgentStatus] and their assigned role halo.
 */
@Composable
fun SwarmOrbit3DView(
    slots: List<OrbitSlotAssignment?>,
    agentsById: Map<String, AgentSession>,
    focusedSlotIndex: Int?,
    isTeamRunning: Boolean,
    isDragHovering: Boolean,
    isOccluded: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val selectedBotStyle by BotStyleController.style.collectAsState()
    var sceneRig by remember { mutableStateOf<SwarmOrbitSceneRig?>(null) }
    var orbitAngle by remember { mutableFloatStateOf(0.45f) }

    // Immediately hide the 3D orbit whenever a 2D modal overlay (SSH Host Profile / Bot Picker) is open
    // so 3D entities extruded forward in +Z never poke through or overlap the dialog.
    LaunchedEffect(sceneRig, isOccluded) {
        sceneRig?.orbitRoot?.enabled = !isOccluded
    }

    // Smooth ~30 FPS orbital motion; pauses while occluded by a modal dialog.
    LaunchedEffect(isTeamRunning, isDragHovering, isOccluded) {
        if (isOccluded) return@LaunchedEffect
        while (true) {
            delay(33L)
            val step = when {
                isDragHovering -> 0.005f
                isTeamRunning -> 0.022f
                else -> 0.009f
            }
            orbitAngle = (orbitAngle + step) % (Math.PI.toFloat() * 2f)
        }
    }

    Box3D(modifier = modifier.requiredDepth(240.dp)) {
        // Observe orbitAngle & isOccluded in composition so SpatialView's update runs immediately.
        val currentOrbitAngle = orbitAngle
        val occludedNow = isOccluded

        SpatialView(
            modifier = Modifier
                .fillMaxSize()
                .requiredDepth(240.dp),
            update = { _, _ ->
                val rig = sceneRig ?: return@SpatialView
                rig.orbitRoot.enabled = !occludedNow
                if (occludedNow) return@SpatialView

                // 1. Update core & orbital track glow based on drag-hover / running state
                val trackColor = when {
                    isDragHovering -> Color4(0.06f, 0.78f, 0.96f, 1f)
                    isTeamRunning -> Color4(0.10f, 0.76f, 0.56f, 1f)
                    else -> Color4(0.24f, 0.48f, 0.86f, 1f)
                }
                rig.trackMaterial.setBaseColor(trackColor)

                val coreEmissive = when {
                    isDragHovering -> Color4(0.08f, 0.72f, 0.95f, 1f)
                    isTeamRunning -> Color4(0.10f, 0.70f, 0.52f, 1f)
                    else -> Color4(0.20f, 0.42f, 0.86f, 1f)
                }
                rig.coreMaterial.setEmissiveColor(coreEmissive)
                rig.coreRingMaterial.setBaseColor(trackColor)

                // Rotate central core halo counter to the orbital bots
                val coreDeg = -(currentOrbitAngle * 180f / Math.PI.toFloat()) * 1.4f
                rig.coreRing.components.set(
                    TransformComponent(
                        Vector3(0f, 0f, 0f),
                        EulerAngles(24f, coreDeg, 12f),
                        Vector3(1f, 1f, 1f),
                    )
                )

                // 2. Update each of the 4 orbital slots
                for (i in 0 until TeamOrbitHelper.ORBIT_CAPACITY) {
                    val slotRig = rig.slotRigs[i]
                    val assignment = slots.getOrNull(i)
                    val bobY = sin(currentOrbitAngle * 2f + i * 1.57f) * 0.008f
                    val pos = TeamOrbitHelper.computeOrbitLocalPosition(
                        slotIndex = i,
                        totalSlots = TeamOrbitHelper.ORBIT_CAPACITY,
                        angleRad = currentOrbitAngle,
                        radiusX = 0.130f,
                        radiusZ = 0.060f,
                        bobY = bobY,
                    )
                    slotRig.pivot.components.set(
                        TransformComponent(
                            Vector3(pos.x, pos.y, pos.z),
                            EulerAngles(0f, 0f, 0f),
                            Vector3(1f, 1f, 1f),
                        )
                    )

                    if (assignment == null) {
                        slotRig.emptyMarker.enabled = true
                        slotRig.roleHalo.enabled = false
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
                                EulerAngles(0f, currentOrbitAngle * 28f, 0f),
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

                        // Hot-swap 3D .glb entity cleanly whenever Bot Style or slot role changes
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

                        val isFocused = focusedSlotIndex == i
                        val podScale = if (isFocused) 0.52f else 0.44f
                        val gentleYaw = sin(currentOrbitAngle + i * 1.57f) * 16f
                        handle.root.components.set(
                            TransformComponent(
                                Vector3(0f, 0.016f, 0f),
                                EulerAngles(-16f, gentleYaw, 0f),
                                Vector3(podScale, podScale, podScale),
                            )
                        )

                        // Role signature halo ring right beneath the Cute Dot
                        slotRig.roleHaloMaterial.setBaseColor(assignment.role.accentRgb.toOrbitColor4())
                        val haloScale = if (isFocused) 1.18f else 1.0f
                        slotRig.roleHalo.components.set(
                            TransformComponent(
                                Vector3(0f, -0.022f, 0f),
                                EulerAngles(0f, 0f, 0f),
                                Vector3(haloScale, haloScale, haloScale),
                            )
                        )
                    }
                }
            },
        ) { content, _ ->
            val orbitRoot = Entity().apply {
                setName("swarm_orbit_root")
                components.set(
                    TransformComponent(
                        Vector3(0f, 0.008f, 0.025f),
                        EulerAngles(18f, 0f, 0f),
                        Vector3(1f, 1f, 1f),
                    )
                )
            }

            // Central Project Core Orb
            val coreMaterial = PhysicallyBasedMaterial.create().apply {
                setBaseColor(Color4(0.16f, 0.36f, 0.78f, 1f))
                setMetallic(0.45f)
                setRoughness(0.18f)
                setEmissiveColor(Color4(0.20f, 0.42f, 0.86f, 1f))
            }
            val coreSphere = ModelEntity(MeshResource.createSphere(0.022f), coreMaterial).apply {
                setName("orbit_project_core")
                components.set(
                    TransformComponent(
                        Vector3(0f, 0f, 0f),
                        EulerAngles(0f, 0f, 0f),
                        Vector3(1f, 1f, 1f),
                    )
                )
            }
            orbitRoot.addChild(coreSphere)

            // Equatorial Core Halo Ring — PICO createTorus(outerRingRadius, innerRingRadius)
            val coreRingMaterial = UnlitMaterial.create().apply {
                setBaseColor(Color4(0.24f, 0.48f, 0.86f, 1f))
            }
            val coreRing = ModelEntity(
                MeshResource.createTorus(outerRingRadius = 0.036f, innerRingRadius = 0.032f),
                coreRingMaterial,
            ).apply {
                setName("orbit_core_halo")
                components.set(
                    TransformComponent(
                        Vector3(0f, 0f, 0f),
                        EulerAngles(24f, 0f, 12f),
                        Vector3(1f, 1f, 1f),
                    )
                )
            }
            orbitRoot.addChild(coreRing)

            // Main Elliptical Orbital Track — crisp thin ring (outer 13.3cm, inner 12.7cm)
            val trackMaterial = UnlitMaterial.create().apply {
                setBaseColor(Color4(0.24f, 0.48f, 0.86f, 1f))
            }
            val trackRing = ModelEntity(
                MeshResource.createTorus(outerRingRadius = 0.133f, innerRingRadius = 0.127f),
                trackMaterial,
            ).apply {
                setName("orbit_track_ring")
                components.set(
                    TransformComponent(
                        Vector3(0f, -0.012f, 0f),
                        EulerAngles(0f, 0f, 0f),
                        Vector3(1.0f, 1.0f, 0.46f),
                    )
                )
            }
            orbitRoot.addChild(trackRing)

            // 4 Orbital Slot Pivots
            val slotRigs = List(TeamOrbitHelper.ORBIT_CAPACITY) { idx ->
                val pivot = Entity().apply {
                    setName("orbit_slot_$idx")
                }
                val emptyMat = UnlitMaterial.create().apply {
                    setBaseColor(Color4(0.42f, 0.56f, 0.74f, 1f))
                }
                val emptyMarker = ModelEntity(
                    MeshResource.createTorus(outerRingRadius = 0.024f, innerRingRadius = 0.019f),
                    emptyMat,
                ).apply {
                    setName("orbit_slot_empty_$idx")
                }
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
                pivot.addChild(emptyMarker)
                pivot.addChild(roleHalo)
                orbitRoot.addChild(pivot)

                OrbitSlotRig(
                    pivot = pivot,
                    emptyMarker = emptyMarker,
                    emptyMarkerMaterial = emptyMat,
                    roleHalo = roleHalo,
                    roleHaloMaterial = roleHaloMat,
                )
            }

            AgentPod3D.attachStudioLights(orbitRoot)
            content.addEntity(orbitRoot)
            sceneRig = SwarmOrbitSceneRig(
                orbitRoot = orbitRoot,
                coreSphere = coreSphere,
                coreMaterial = coreMaterial,
                coreRing = coreRing,
                coreRingMaterial = coreRingMaterial,
                trackRing = trackRing,
                trackMaterial = trackMaterial,
                slotRigs = slotRigs,
            )
        }
    }
}

private fun RgbColor.toOrbitColor4(): Color4 = Color4(r, g, b, a)
