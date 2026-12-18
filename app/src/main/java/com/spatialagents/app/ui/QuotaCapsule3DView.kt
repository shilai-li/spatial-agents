package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.layout.Box3D
import com.pico.spatial.ui.foundation.layout.requiredDepth
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.spatialagents.app.backend.QuotaHealth
import com.spatialagents.app.spatial.AgentPod3D
import com.spatialagents.app.spatial.CapsuleDimensions
import com.spatialagents.app.spatial.QuotaCapsule3DMath
import kotlin.math.abs

private class QuotaCapsuleRig(
    val root: Entity,
    val liquidEntity: ModelEntity,
    val liquidMat: PhysicallyBasedMaterial,
    val dims: CapsuleDimensions,
) {
    fun apply(percent: Float, health: QuotaHealth) {
        val (scaleY, centerY) = QuotaCapsule3DMath.fillTransform(percent, dims)
        val hasLiquid = scaleY > 0.001f
        liquidEntity.enabled = hasLiquid
        if (hasLiquid) {
            val rgb = QuotaCapsule3DMath.capsuleColorRgb(health)
            liquidMat.setBaseColor(Color4(rgb.r, rgb.g, rgb.b, 1f))
            liquidMat.setEmissiveColor(Color4(rgb.r * 0.35f, rgb.g * 0.35f, rgb.b * 0.35f, 1f))
            liquidEntity.components.set(
                TransformComponent(
                    Vector3(0f, centerY, 0f),
                    EulerAngles(0f, 0f, 0f),
                    Vector3(1f, scaleY, 1f),
                )
            )
        }
    }
}

/**
 * Single minimal, calm, smooth rounded 3D frosted-glass quota capsule embedded flush inside a
 * `40.dp × 56.dp` slot (`26.dp` depth). Contains only 2 meshes (glossy PBR inner liquid capsule +
 * seamless translucent frosted-glass capsule shell) — zero shelf, zero rings, zero bubbles, zero
 * caps, zero wobble.
 */
@Composable
fun QuotaCapsule3DView(
    remainingPercent: Int,
    health: QuotaHealth,
    modifier: Modifier = Modifier,
) {
    val lengthConverter = LocalPhysicalLengthConverter.current
    val dims = remember(lengthConverter) {
        val slotW = lengthConverter.dpToLength(40.dp, LengthUnit.Meters)
        val slotH = lengthConverter.dpToLength(56.dp, LengthUnit.Meters)
        val slotD = lengthConverter.dpToLength(26.dp, LengthUnit.Meters)
        QuotaCapsule3DMath.computeDimensions(
            slotWidthM = slotW,
            slotHeightM = slotH,
            slotDepthM = slotD,
        )
    }

    var rig by remember { mutableStateOf<QuotaCapsuleRig?>(null) }
    var displayedPercent by remember { mutableFloatStateOf(remainingPercent.toFloat()) }

    // Smoothly ease displayed fill ONLY when remainingPercent changes; zero CPU/GPU churn at rest.
    LaunchedEffect(remainingPercent) {
        val target = remainingPercent.toFloat()
        var lastFrameNs = 0L
        while (abs(displayedPercent - target) > 0.15f) {
            withFrameNanos { frameNs ->
                if (lastFrameNs != 0L) {
                    val dt = ((frameNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    val step = (dt * 7.5f).coerceAtMost(1f)
                    displayedPercent += (target - displayedPercent) * step
                }
                lastFrameNs = frameNs
            }
        }
        displayedPercent = target
    }

    Box(
        modifier = modifier.size(40.dp, 56.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Subtle recessed rounded slot shadow at z = 0 so the 3D glass capsule feels embedded flush
        Box(
            modifier = Modifier
                .size(18.dp, 44.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x121C1E21))
        )

        Box3D(
            modifier = Modifier
                .fillMaxSize()
                .requiredDepth(26.dp),
        ) {
            val pctNow = displayedPercent
            val healthNow = health

            SpatialView(
                modifier = Modifier
                    .fillMaxSize()
                    .requiredDepth(26.dp),
                update = { _, _ ->
                    rig?.apply(percent = pctNow, health = healthNow)
                },
            ) { content, _ ->
                val root = Entity().apply {
                    setName("quota_capsule_root")
                    components.set(
                        TransformComponent(
                            Vector3(0f, 0f, 0f),
                            EulerAngles(0f, 0f, 0f),
                            Vector3(1f, 1f, 1f),
                        )
                    )
                }
                AgentPod3D.attachStudioLights(root)

                val rgb = QuotaCapsule3DMath.capsuleColorRgb(healthNow)
                val liquidMat = PhysicallyBasedMaterial.create().apply {
                    setBaseColor(Color4(rgb.r, rgb.g, rgb.b, 1f))
                    setEmissiveColor(Color4(rgb.r * 0.35f, rgb.g * 0.35f, rgb.b * 0.35f, 1f))
                    setRoughness(0.18f)
                    setMetallic(0.05f)
                }
                val liquidEntity = ModelEntity(
                    MeshResource.createCapsule(
                        height = dims.innerMaxHeightM,
                        radius = dims.innerRadiusM,
                    ),
                    liquidMat,
                ).apply {
                    setName("quota_capsule_liquid")
                }

                val glassMat = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
                    setBaseColor(Color4(0.94f, 0.97f, 1.0f, 1f))
                    setEmissiveColor(Color4(0.12f, 0.14f, 0.18f, 1f))
                    setOpacity(0.26f)
                    setDepthWrite(false)
                    setRoughness(0.08f)
                    setMetallic(0.08f)
                }
                val glassShell = ModelEntity(
                    MeshResource.createCapsule(
                        height = dims.outerHeightM,
                        radius = dims.outerRadiusM,
                    ),
                    glassMat,
                ).apply {
                    setName("quota_capsule_glass_shell")
                }

                root.addChild(liquidEntity)
                root.addChild(glassShell)

                val created = QuotaCapsuleRig(
                    root = root,
                    liquidEntity = liquidEntity,
                    liquidMat = liquidMat,
                    dims = dims,
                )
                created.apply(percent = pctNow, health = healthNow)
                content.addEntity(root)
                rig = created
            }
        }
    }
}
