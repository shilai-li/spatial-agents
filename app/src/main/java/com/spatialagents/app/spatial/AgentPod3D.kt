package com.spatialagents.app.spatial

import android.content.Context
import android.util.Log
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.ModelFormat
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
    val usingGlbAsset: Boolean = false,
    private val onStatusChanged: (AgentStatus) -> Unit,
) {
    fun updateStatus(status: AgentStatus) {
        onStatusChanged(status)
    }
}

/**
 * Swappable 3D renderer contract for Agent Pods.
 */
interface AgentPod3DRenderer {
    fun createPod(
        context: Context? = null,
        initialStatus: AgentStatus,
        scale: Float = 1.0f,
        assetPath: String = AgentPod3D.DEFAULT_GLB_ASSET_PATH,
    ): AgentPod3DHandle
}

object AgentPod3D {
    const val DEFAULT_GLB_ASSET_PATH = "models/agent_pod.glb"

    @Volatile
    var renderer: AgentPod3DRenderer = GlbAgentPod3DRenderer()

    fun createPod(
        context: Context? = null,
        initialStatus: AgentStatus,
        scale: Float = 1.0f,
        assetPath: String = DEFAULT_GLB_ASSET_PATH,
    ): AgentPod3DHandle {
        return renderer.createPod(
            context = context,
            initialStatus = initialStatus,
            scale = scale,
            assetPath = assetPath,
        )
    }

    /**
     * Attaches a balanced 3-point soft studio lighting rig (Key + Fill + Rim) to a SpatialView
     * root entity so PBR `.glb` bot models render bright, vivid, and softly shaded on PICO OS 6.3.
     */
    fun attachStudioLights(parent: Entity) {
        val keyLight = Entity().apply {
            setName("studio_key_light")
            components.set(
                TransformComponent(
                    Vector3(0f, 0f, 0f),
                    EulerAngles(-24f, 22f, 0f),
                    Vector3(1f, 1f, 1f),
                )
            )
            components.set(DirectionalLightComponent(Color4(1.0f, 0.99f, 0.97f, 1.0f), 3200f, false))
        }
        val fillLight = Entity().apply {
            setName("studio_fill_light")
            components.set(
                TransformComponent(
                    Vector3(0f, 0f, 0f),
                    EulerAngles(14f, -36f, 0f),
                    Vector3(1f, 1f, 1f),
                )
            )
            components.set(DirectionalLightComponent(Color4(0.92f, 0.96f, 1.0f, 1.0f), 1900f, false))
        }
        val rimLight = Entity().apply {
            setName("studio_rim_light")
            components.set(
                TransformComponent(
                    Vector3(0f, 0f, 0f),
                    EulerAngles(-18f, 165f, 0f),
                    Vector3(1f, 1f, 1f),
                )
            )
            components.set(DirectionalLightComponent(Color4(0.96f, 0.98f, 1.0f, 1.0f), 1400f, false))
        }
        parent.addChild(keyLight)
        parent.addChild(fillLight)
        parent.addChild(rimLight)
    }
}

/**
 * Loads the Blender-authored `models/agent_pod.glb` asset and binds live status-colored
 * materials onto its named emissive/ring nodes (`pod_status_ring`, `pod_base_glow_ring`,
 * `pod_beacon`, and `pod_core_orb`). Falls back cleanly to [ProceduralAgentPod3DRenderer]
 * if loading fails or no [Context] is supplied.
 */
class GlbAgentPod3DRenderer(
    private val assetPath: String = AgentPod3D.DEFAULT_GLB_ASSET_PATH,
    private val fallback: AgentPod3DRenderer = ProceduralAgentPod3DRenderer(),
) : AgentPod3DRenderer {

    companion object {
        private const val TAG = "GlbAgentPod3D"
        val STATUS_RING_NODE_NAMES = listOf(
            "pod_status_ring",
            "pod_beacon",
            "pod_eye_left",
            "pod_eye_right",
            "pod_base_glow_ring",
        )
        const val CORE_ORB_NODE_NAME = "pod_core_orb"
        const val STATUS_RING_PRIMARY_NODE = "pod_status_ring"
    }

    override fun createPod(
        context: Context?,
        initialStatus: AgentStatus,
        scale: Float,
        assetPath: String,
    ): AgentPod3DHandle {
        if (context == null) {
            return fallback.createPod(
                context = null,
                initialStatus = initialStatus,
                scale = scale,
                assetPath = assetPath,
            )
        }

        val resolvedAsset = assetPath.ifBlank { this.assetPath }
        val loadedModel = runCatching {
            context.assets.open(resolvedAsset).use { stream ->
                Entity.load(stream, ModelFormat.GLTF)
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to load $resolvedAsset; falling back to procedural pod", err)
        }.getOrNull()
            ?: return fallback.createPod(
                context = context,
                initialStatus = initialStatus,
                scale = scale,
                assetPath = resolvedAsset,
            )

        val root = Entity().apply {
            setName("agent_pod_root")
            components.set(
                TransformComponent(
                    Vector3(0f, 0f, 0f),
                    EulerAngles(0f, 0f, 0f),
                    Vector3(scale, scale, scale),
                )
            )
        }
        root.addChild(loadedModel)

        val ringMaterial = UnlitMaterial.create()
        val coreMaterial = PhysicallyBasedMaterial.create().apply {
            setMetallic(0.30f)
            setRoughness(0.18f)
        }

        val ringNodes = STATUS_RING_NODE_NAMES.mapNotNull { loadedModel.findEntity(it) }
        val primaryRingNode = loadedModel.findEntity(STATUS_RING_PRIMARY_NODE)
        val coreNode = loadedModel.findEntity(CORE_ORB_NODE_NAME)

        for (node in ringNodes) {
            bindMaterial(node, ringMaterial)
        }
        if (coreNode != null) {
            bindMaterial(coreNode, coreMaterial)
        }

        // If the GLB had none of the expected named emissive nodes, add a subtle halo ring overlay
        // so status color feedback always stays unmistakable.
        val overlayRing: ModelEntity? = if (ringNodes.isEmpty()) {
            ModelEntity(MeshResource.createTorus(0.108f, 0.092f), ringMaterial).apply {
                setName("pod_status_ring_overlay")
                components.set(
                    TransformComponent(
                        Vector3(0f, 0.006f, 0f),
                        EulerAngles(14f, 0f, 8f),
                        Vector3(1f, 1f, 1f),
                    )
                )
            }.also { root.addChild(it) }
        } else {
            null
        }

        fun applyStatus(status: AgentStatus) {
            val ringC = SpatialPodStyle.ringColorFor(status).toColor4()
            val coreC = SpatialPodStyle.coreColorFor(status).toColor4()
            val pulse = SpatialPodStyle.pulseScaleFor(status)

            ringMaterial.setBaseColor(ringC)
            coreMaterial.setBaseColor(coreC)
            coreMaterial.setEmissiveColor(ringC.adjustBrightness(0.85f))

            val pulseTarget = primaryRingNode ?: overlayRing
            if (pulseTarget != null) {
                val existing = pulseTarget.components.get(TransformComponent::class.java)
                val pos = existing?.position ?: Vector3(0f, 0.006f, 0f)
                val rot = existing?.eulerAngles ?: EulerAngles(0f, 0f, 0f)
                pulseTarget.components.set(
                    TransformComponent(pos, rot, Vector3(pulse, pulse, pulse))
                )
            }
        }

        applyStatus(initialStatus)
        return AgentPod3DHandle(
            root = root,
            usingGlbAsset = true,
            onStatusChanged = ::applyStatus,
        )
    }

    private fun bindMaterial(entity: Entity, material: com.pico.spatial.core.ecs.resource.Material) {
        val modelComp = entity.components.get(ModelComponent::class.java) ?: return
        runCatching {
            val materials = modelComp.materials
            if (materials.size > 0) {
                materials[0] = material
            } else {
                materials.add(material)
            }
        }
    }
}

/**
 * Procedural 3D fallback pod built from PICO Spatial SDK 6.3.4 primitives:
 * - Metallic cylindrical chassis pedestal
 * - Glowing central core orb (PBR base + emissive colored by [AgentStatus])
 * - Floating glowing torus status ring (Unlit colored by [AgentStatus])
 * - Top status beacon sphere
 */
class ProceduralAgentPod3DRenderer : AgentPod3DRenderer {

    override fun createPod(
        context: Context?,
        initialStatus: AgentStatus,
        scale: Float,
        assetPath: String,
    ): AgentPod3DHandle {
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
        val ringEntity = ModelEntity(MeshResource.createTorus(0.102f, 0.084f), ringMaterial).apply {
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
        return AgentPod3DHandle(
            root = root,
            usingGlbAsset = false,
            onStatusChanged = ::applyStatus,
        )
    }
}

private fun RgbColor.toColor4(): Color4 = Color4(r, g, b, a)
