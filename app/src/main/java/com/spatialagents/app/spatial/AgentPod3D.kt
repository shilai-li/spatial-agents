package com.spatialagents.app.spatial

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.spatialagents.app.backend.AgentStatus

/**
 * Live handle to a 3D Agent Pod entity hierarchy so status color/glow updates can be applied
 * reactively without recreating meshes.
 */
class AgentPod3DHandle(
    val root: Entity,
    private val onStatusChanged: (AgentStatus) -> Unit,
) {
    fun updateStatus(status: AgentStatus) {
        onStatusChanged(status)
    }
}

/**
 * Swappable 3D renderer contract for Agent Pods.
 * Step 3 uses [ProceduralAgentPod3DRenderer]; Step 4 can drop in a Blender `.glb` renderer
 * via [AgentPod3D.setRenderer] without changing any window or Stage UI.
 */
interface AgentPod3DRenderer {
    fun createPod(initialStatus: AgentStatus, scale: Float = 1.0f): AgentPod3DHandle
}

object AgentPod3D {
    @Volatile
    var renderer: AgentPod3DRenderer = ProceduralAgentPod3DRenderer()

    fun createPod(initialStatus: AgentStatus, scale: Float = 1.0f): AgentPod3DHandle {
        return renderer.createPod(initialStatus, scale)
    }
}

/**
 * Procedural 3D placeholder pod built from PICO Spatial SDK 6.3.4 primitives:
 * - Metallic cylindrical chassis pedestal
 * - Glowing central core orb (PBR base + emissive colored by [AgentStatus])
 * - Floating glowing torus status ring (Unlit colored by [AgentStatus])
 * - Top status beacon sphere
 */
class ProceduralAgentPod3DRenderer : AgentPod3DRenderer {

    override fun createPod(initialStatus: AgentStatus, scale: Float): AgentPod3DHandle {
        val root = Entity()
        root.setName("agent_pod_root")
        root.components.set(
            TransformComponent(
                Vector3(0f, 0f, 0f),
                EulerAngles(0f, 0f, 0f),
                Vector3(scale, scale, scale),
            )
        )

        // 1. Metallic dark chassis base
        val baseMaterial = PhysicallyBasedMaterial.create().apply {
            setBaseColor(SpatialPodStyle.chassisColor().toColor4())
            setMetallic(0.72f)
            setRoughness(0.28f)
        }
        val baseEntity = ModelEntity(MeshResource.createCylinder(0.088f, 0.024f), baseMaterial).apply {
            setName("pod_chassis")
            components.set(
                TransformComponent(
                    Vector3(0f, -0.072f, 0f),
                    EulerAngles(0f, 0f, 0f),
                    Vector3(1f, 1f, 1f),
                )
            )
        }
        root.addChild(baseEntity)

        // 2. Central glowing core orb
        val coreMaterial = PhysicallyBasedMaterial.create().apply {
            setMetallic(0.35f)
            setRoughness(0.20f)
        }
        val coreEntity = ModelEntity(MeshResource.createSphere(0.056f), coreMaterial).apply {
            setName("pod_core_orb")
            components.set(
                TransformComponent(
                    Vector3(0f, 0.005f, 0f),
                    EulerAngles(0f, 0f, 0f),
                    Vector3(1f, 1f, 1f),
                )
            )
        }
        root.addChild(coreEntity)

        // 3. Outer glowing status ring (tilted slightly for 3D depth)
        val ringMaterial = UnlitMaterial.create()
        val ringEntity = ModelEntity(MeshResource.createTorus(0.098f, 0.011f), ringMaterial).apply {
            setName("pod_status_ring")
            components.set(
                TransformComponent(
                    Vector3(0f, 0.005f, 0f),
                    EulerAngles(18f, 0f, 12f),
                    Vector3(1f, 1f, 1f),
                )
            )
        }
        root.addChild(ringEntity)

        // 4. Top beacon orb
        val beaconMaterial = UnlitMaterial.create()
        val beaconEntity = ModelEntity(MeshResource.createSphere(0.016f), beaconMaterial).apply {
            setName("pod_beacon")
            components.set(
                TransformComponent(
                    Vector3(0f, 0.085f, 0f),
                    EulerAngles(0f, 0f, 0f),
                    Vector3(1f, 1f, 1f),
                )
            )
        }
        root.addChild(beaconEntity)

        fun applyStatus(status: AgentStatus) {
            val ringC = SpatialPodStyle.ringColorFor(status).toColor4()
            val coreC = SpatialPodStyle.coreColorFor(status).toColor4()
            val pulse = SpatialPodStyle.pulseScaleFor(status)

            ringMaterial.setBaseColor(ringC)
            beaconMaterial.setBaseColor(ringC)
            coreMaterial.setBaseColor(coreC)
            coreMaterial.setEmissiveColor(ringC.adjustBrightness(0.65f))

            ringEntity.components.set(
                TransformComponent(
                    Vector3(0f, 0.005f, 0f),
                    EulerAngles(18f, 0f, 12f),
                    Vector3(pulse, pulse, pulse),
                )
            )
        }

        applyStatus(initialStatus)
        return AgentPod3DHandle(root = root, onStatusChanged = ::applyStatus)
    }

    private fun RgbColor.toColor4(): Color4 = Color4(r, g, b, a)
}
