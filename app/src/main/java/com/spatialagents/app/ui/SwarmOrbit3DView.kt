package com.spatialagents.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.layout.Box3D
import com.pico.spatial.ui.foundation.layout.requiredDepth
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.spatialagents.app.backend.AgentSession
import com.spatialagents.app.backend.OrbitSlotAssignment
import com.spatialagents.app.backend.QuotaHealth
import com.spatialagents.app.spatial.AbstractSculptureCatalog
import com.spatialagents.app.spatial.BotStyleCatalog
import com.spatialagents.app.spatial.BotStyleController
import com.spatialagents.app.spatial.CoreSculptureController
import com.spatialagents.app.spatial.NeuralChoreographyController
import com.spatialagents.app.spatial.OrbitFreeDragMath
import com.spatialagents.app.spatial.OrbitFreePose
import com.spatialagents.app.spatial.SpatialLaunchAnimator
import com.spatialagents.app.spatial.SwarmOrbit3DScene
import kotlin.math.PI
import kotlin.math.abs

/**
 * Embedded 3D Volumetric-style orbital stage living directly inside the 2D Planar Hub window.
 * Delegates all 3D geometry & living bot animations to [SwarmOrbit3DScene] so the Hub stage,
 * freestanding Desk Orbit sculpture, and Full Space MR Room Mode stay 100% consistent.
 */
@Composable
fun SwarmOrbit3DView(
    slots: List<OrbitSlotAssignment?>,
    agentsById: Map<String, AgentSession>,
    focusedSlotIndex: Int?,
    isTeamRunning: Boolean,
    isDragHovering: Boolean,
    workspacePath: String = "",
    isOccluded: Boolean = false,
    lowQuotaSlotIndex: Int = -2,
    quotaHealth: QuotaHealth = QuotaHealth.HEALTHY,
    launchElapsedSec: Float = SpatialLaunchAnimator.LAUNCH_DURATION_SEC,
    freePose: OrbitFreePose = OrbitFreePose(),
    onFreePoseChange: (OrbitFreePose) -> Unit = {},
    onDetachToDeskWindow: () -> Unit = {},
    onSceneReady: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lengthConverter = LocalPhysicalLengthConverter.current
    val latestFreePose by rememberUpdatedState(freePose)
    val latestOnFreePoseChange by rememberUpdatedState(onFreePoseChange)
    val latestOnDetachToDeskWindow by rememberUpdatedState(onDetachToDeskWindow)
    val selectedBotStyle by BotStyleController.style.collectAsState()
    val selectedCoreStyle by CoreSculptureController.coreStyle.collectAsState()
    val showThoughtShards by CoreSculptureController.showThoughtShards.collectAsState()
    val showRoleHalos by CoreSculptureController.showRoleHalos.collectAsState()
    val showRippleBase by CoreSculptureController.showRippleBase.collectAsState()
    val celebrationSeq by NeuralChoreographyController.celebrationSeq.collectAsState()
    val pulseEvent by NeuralChoreographyController.pulseEvent.collectAsState()

    val activeCore = remember(selectedCoreStyle, workspacePath) {
        AbstractSculptureCatalog.resolveConcreteSculpture(selectedCoreStyle, workspacePath)
    }

    var orbitScene by remember { mutableStateOf<SwarmOrbit3DScene?>(null) }
    var orbitAngle by remember { mutableFloatStateOf(0.45f) }
    var lifeClockSec by remember { mutableFloatStateOf(0f) }

    // Immediately hide the 3D orbit whenever a 2D modal overlay (SSH Host Profile / Bot Picker) is open
    // so 3D entities extruded forward in +Z never poke through or overlap the dialog.
    LaunchedEffect(orbitScene, isOccluded) {
        orbitScene?.root?.enabled = !isOccluded
    }

    // Vsync-locked orbital motion & living eye/body animation; pauses while occluded by a modal dialog.
    LaunchedEffect(isTeamRunning, isDragHovering, isOccluded) {
        if (isOccluded) return@LaunchedEffect
        var lastFrameNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastFrameNs != 0L) {
                    val dt = ((frameNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    val omega = when {
                        isDragHovering -> 0.15f
                        isTeamRunning -> 0.58f
                        else -> 0.26f
                    }
                    orbitAngle = (orbitAngle + omega * dt) % (PI.toFloat() * 2f)
                    lifeClockSec += dt
                }
                lastFrameNs = frameNs
            }
        }
    }

    Box3D(modifier = modifier.requiredDepth(240.dp)) {
        val currentOrbitAngle = orbitAngle
        val currentClockSec = lifeClockSec
        val occludedNow = isOccluded
        val coreNow = activeCore
        val shardsOn = showThoughtShards
        val halosOn = showRoleHalos
        val baseOn = showRippleBase
        val celSeq = celebrationSeq
        val pulseNow = pulseEvent
        val lowQuotaIdxNow = lowQuotaSlotIndex
        val quotaHealthNow = quotaHealth
        val launchSecNow = launchElapsedSec
        val freePoseNow = freePose

        SpatialView(
            modifier = Modifier
                .fillMaxSize()
                .requiredDepth(240.dp)
                .pointerInput(context, orbitScene, lengthConverter) {
                    val target = orbitScene?.let { TargetEntity.hit(it.root) } ?: TargetEntity.any()
                    fun pxToMeters(px: Float): Float {
                        if (px == 0f) return 0f
                        val mag = with(lengthConverter) { dpToLength(abs(px).toDp(), LengthUnit.Meters) }
                        return if (px < 0f) -mag else mag
                    }
                    detectSpatialDragGesture(
                        context = context,
                        targetedToEntity = target,
                        onDragStart = { _, _ ->
                            val started = latestFreePose.copy(
                                isDragging = true,
                                overX = 0f,
                                overY = 0f,
                                overZ = 0f,
                                pullBeyondMeters = 0f,
                            )
                            orbitScene?.applyExternalOffset(started)
                            latestOnFreePoseChange(started)
                        },
                        onDrag = { value ->
                            val d = value.dragAmount
                            val next = OrbitFreeDragMath.applySpatialDeltaMeters(
                                current = latestFreePose.copy(isDragging = true),
                                dxMeters = pxToMeters(d.x),
                                dyMeters = -pxToMeters(d.y),
                                dzMeters = pxToMeters(d.z),
                            )
                            orbitScene?.applyExternalOffset(next)
                            latestOnFreePoseChange(next)
                        },
                        onDragEnd = {
                            if (latestFreePose.wantsDetach) {
                                val home = OrbitFreePose()
                                orbitScene?.applyExternalOffset(home)
                                latestOnFreePoseChange(home)
                                latestOnDetachToDeskWindow()
                            } else {
                                val ended = latestFreePose.copy(
                                    isDragging = false,
                                    overX = 0f,
                                    overY = 0f,
                                    overZ = 0f,
                                    pullBeyondMeters = 0f,
                                )
                                orbitScene?.applyExternalOffset(ended)
                                latestOnFreePoseChange(ended)
                            }
                        },
                        onDragCancel = {
                            val cancelled = latestFreePose.copy(
                                isDragging = false,
                                overX = 0f,
                                overY = 0f,
                                overZ = 0f,
                                pullBeyondMeters = 0f,
                            )
                            orbitScene?.applyExternalOffset(cancelled)
                            latestOnFreePoseChange(cancelled)
                        },
                    )
                },
            update = { _, _ ->
                val scene = orbitScene ?: return@SpatialView
                scene.root.enabled = !occludedNow
                if (occludedNow) return@SpatialView

                scene.update(
                    context = context,
                    orbitAngleRad = currentOrbitAngle,
                    clockSec = currentClockSec,
                    slots = slots,
                    agentsById = agentsById,
                    focusedSlotIndex = focusedSlotIndex,
                    selectedBotStyle = selectedBotStyle,
                    activeCore = coreNow,
                    isTeamRunning = isTeamRunning,
                    isDragHovering = isDragHovering,
                    showThoughtShards = shardsOn,
                    showRoleHalos = halosOn,
                    showRippleBase = baseOn,
                    celebrationSeq = celSeq,
                    pulseEvent = pulseNow,
                    lowQuotaSlotIndex = lowQuotaIdxNow,
                    quotaHealth = quotaHealthNow,
                    launchElapsedSec = launchSecNow,
                    freePose = freePoseNow,
                )
            },
        ) { content, _ ->
            val scene = SwarmOrbit3DScene.create(
                context = context,
                tabletopMode = false,
                scale = 1.0f,
                attachLights = true,
                initialOrchestratorAsset = BotStyleCatalog.resolveOrchestratorAssetPath(selectedBotStyle),
            )
            content.addEntity(scene.root)
            orbitScene = scene
            onSceneReady()
        }
    }
}
