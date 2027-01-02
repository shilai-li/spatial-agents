package com.spatialagents.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.foundation.layout.Box3D
import com.pico.spatial.ui.foundation.layout.requiredDepth
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.spatialagents.app.backend.AgentSession
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.KanbanColumn
import com.spatialagents.app.backend.KanbanTicket
import com.spatialagents.app.backend.OrbitSlotAssignment
import com.spatialagents.app.backend.TeamOrbitHelper
import com.spatialagents.app.spatial.BotStyleCatalog
import com.spatialagents.app.spatial.BotStyleController
import com.spatialagents.app.spatial.CoreSculptureController
import com.spatialagents.app.spatial.KanbanAnchorPx
import com.spatialagents.app.spatial.KanbanBotPlacement
import com.spatialagents.app.spatial.KanbanBotTarget
import com.spatialagents.app.spatial.KanbanViewportPx
import com.spatialagents.app.spatial.NeuralChoreographyController
import com.spatialagents.app.spatial.VibeKanban3DMath
import com.spatialagents.app.spatial.VibeKanban3DScene

/**
 * Single full-board `SpatialView` rendering all 3D bots (Top Bench Orchestrator + 4 Specialists)
 * and glowing `+Z` Bezier neural handoff arcs over the Cloud Crystal Vibe Kanban columns.
 *
 * Placed behind the 2D Compose Kanban columns in Compose tree order so 2D button clicks never get
 * swallowed by empty 3D viewport space, while 3D bots protruding in `+Z` inside `Box3D(220.dp)`
 * still render in true stereo 3D in front of cards and receive direct `detectSpatialTapGesture`
 * + `HoverEffectComponent` raycasts!
 */
@Composable
fun VibeKanban3DView(
    viewportPx: KanbanViewportPx,
    benchAnchorsPx: Map<Int, KanbanAnchorPx>,
    cardBotAnchorsPx: Map<String, KanbanAnchorPx>,
    slots: List<OrbitSlotAssignment?>,
    tickets: List<KanbanTicket>,
    agentsById: Map<String, AgentSession>,
    selectedTicketId: String?,
    isTeamRunning: Boolean,
    isOccluded: Boolean,
    onBotTapped: (slotIndex: Int) -> Unit,
    onSceneReady: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lengthConverter = LocalPhysicalLengthConverter.current
    val selectedBotStyle by BotStyleController.style.collectAsState()
    val showThoughtShards by CoreSculptureController.showThoughtShards.collectAsState()
    val showRoleHalos by CoreSculptureController.showRoleHalos.collectAsState()
    val celebrationSeq by NeuralChoreographyController.celebrationSeq.collectAsState()

    val latestOnBotTapped by rememberUpdatedState(onBotTapped)
    var sceneRef by remember { mutableStateOf<VibeKanban3DScene?>(null) }
    var clockSec by remember { mutableFloatStateOf(0f) }

    // Meters per pixel derived cleanly from PICO OS 6.3 LocalPhysicalLengthConverter + LocalDensity
    val metersPerPx = remember(density, lengthConverter) {
        val metersPer100Dp = lengthConverter.dpToLength(100.dp, LengthUnit.Meters)
        val pxPer100Dp = with(density) { 100.dp.toPx() }
        if (pxPer100Dp > 0f) metersPer100Dp / pxPer100Dp else 0.00072f
    }

    // Immediately hide all +Z 3D entities whenever a 2D modal dialog is open
    LaunchedEffect(sceneRef, isOccluded) {
        sceneRef?.root?.enabled = !isOccluded
    }

    DisposableEffect(Unit) {
        onDispose {
            sceneRef?.root?.destroy(true)
            sceneRef = null
        }
    }

    // Vsync-locked living life & parabolic leap animation loop; pauses cleanly while occluded
    LaunchedEffect(isOccluded) {
        if (isOccluded) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastNs != 0L) {
                    val dt = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    clockSec += dt
                }
                lastNs = frameNs
            }
        }
    }

    // Resolve all 5 bot targets (-1 Orchestrator + 0..3 Specialists) in SpatialView meters
    val orchAsset = remember(selectedBotStyle) {
        BotStyleCatalog.resolveOrchestratorAssetPath(selectedBotStyle)
    }

    val anyReview = tickets.any { it.column == KanbanColumn.REVIEW }
    val anyError = tickets.any { it.isError }
    val orchAnchorPx = benchAnchorsPx[-1] ?: VibeKanban3DMath.fallbackBenchAnchor(-1, viewportPx)
    val orchTarget = KanbanBotTarget(
        slotIndex = -1,
        placement = KanbanBotPlacement.BENCH_ORCHESTRATOR,
        positionMeters = VibeKanban3DMath.pxAnchorToSceneMeters(
            anchor = orchAnchorPx,
            viewport = viewportPx,
            metersPerPx = metersPerPx,
            zMeters = VibeKanban3DMath.BENCH_ORCHESTRATOR_Z_M,
        ),
        status = when {
            anyError -> AgentStatus.ERROR
            anyReview -> AgentStatus.NEEDS_APPROVAL
            isTeamRunning || tickets.any { it.column == KanbanColumn.CODING } -> AgentStatus.RUNNING
            else -> AgentStatus.IDLE
        },
        assetPath = orchAsset,
        accentHex = 0xFF2563EBL,
        isFocused = false,
        isError = false,
    )

    val specialistTargets = buildList<KanbanBotTarget?>(TeamOrbitHelper.ORBIT_CAPACITY) {
        val seenAssets = mutableSetOf(orchAsset)
        for (i in 0 until TeamOrbitHelper.ORBIT_CAPACITY) {
            val slot = slots.getOrNull(i)
            if (slot == null) {
                add(null)
                continue
            }
            val activeCard = tickets.firstOrNull {
                it.assignedSlotIndex == i &&
                    (it.column == KanbanColumn.REVIEW || it.column == KanbanColumn.CODING)
            }
            val placement = if (activeCard != null) {
                VibeKanban3DMath.placementForColumn(activeCard.column)
            } else {
                KanbanBotPlacement.BENCH_STANDBY
            }
            val rawAnchorPx = when {
                activeCard != null && cardBotAnchorsPx.containsKey(activeCard.id) ->
                    cardBotAnchorsPx.getValue(activeCard.id)
                benchAnchorsPx.containsKey(i) -> benchAnchorsPx.getValue(i)
                else -> VibeKanban3DMath.fallbackBenchAnchor(i, viewportPx)
            }
            val boundAgent = (activeCard?.boundAgentId ?: slot.boundAgentId)?.let { agentsById[it] }
            val liveStatus = when {
                activeCard?.isError == true -> AgentStatus.ERROR
                activeCard?.column == KanbanColumn.REVIEW -> AgentStatus.NEEDS_APPROVAL
                activeCard?.column == KanbanColumn.CODING -> AgentStatus.RUNNING
                else -> boundAgent?.status ?: AgentStatus.IDLE
            }
            val asset = if (slot.botAssetPath != null && slot.botAssetPath !in seenAssets) {
                seenAssets.add(slot.botAssetPath)
                slot.botAssetPath
            } else {
                BotStyleCatalog.resolveUniqueSubagentAssetPath(
                    selectedStyle = selectedBotStyle,
                    role = slot.role,
                    usedAssets = seenAssets,
                    agentId = boundAgent?.id,
                    agentName = boundAgent?.name,
                    agentRole = boundAgent?.role,
                )
            }
            add(
                KanbanBotTarget(
                    slotIndex = i,
                    placement = placement,
                    positionMeters = VibeKanban3DMath.pxAnchorToSceneMeters(
                        anchor = rawAnchorPx,
                        viewport = viewportPx,
                        metersPerPx = metersPerPx,
                        zMeters = VibeKanban3DMath.targetZForPlacement(placement),
                    ),
                    status = liveStatus,
                    assetPath = asset,
                    accentHex = slot.role.accentHex,
                    isFocused = activeCard != null && activeCard.id == selectedTicketId,
                    isError = activeCard?.isError == true || liveStatus == AgentStatus.ERROR,
                    cardId = activeCard?.id,
                )
            )
        }
    }

    Box3D(modifier = modifier.requiredDepth(220.dp)) {
        val currentClock = clockSec
        val occludedNow = isOccluded
        val orchNow = orchTarget
        val specsNow = specialistTargets
        val arcsOn = showThoughtShards
        val halosOn = showRoleHalos
        val celSeq = celebrationSeq

        SpatialView(
            modifier = Modifier
                .fillMaxSize()
                .requiredDepth(220.dp)
                .pointerInput(context, sceneRef) {
                    val scene = sceneRef ?: return@pointerInput
                    detectSpatialTapGesture(
                        context = context,
                        targetedToEntity = TargetEntity.any { scene.resolveTappedSlot(it) != null },
                    ) { tapValue ->
                        val slotIdx = scene.resolveTappedSlot(tapValue.targetEntity)
                        if (slotIdx != null) {
                            scene.triggerBotTapFeedback(slotIdx)
                            latestOnBotTapped(slotIdx)
                        }
                    }
                },
            update = { _, _ ->
                val scene = sceneRef ?: return@SpatialView
                scene.root.enabled = !occludedNow
                if (occludedNow) return@SpatialView
                scene.update(
                    context = context,
                    clockSec = currentClock,
                    orchestratorTarget = orchNow,
                    specialistTargets = specsNow,
                    showNeuralArcs = arcsOn,
                    showRoleHalos = halosOn,
                    celebrationSeq = celSeq,
                )
            },
        ) { content, _ ->
            val scene = VibeKanban3DScene.create(
                context = context,
                initialOrchestratorAsset = orchAsset,
            )
            content.addEntity(scene.root)
            sceneRef = scene
            onSceneReady()
        }
    }
}
