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
import com.spatialagents.app.backend.AgentGraphEdge
import com.spatialagents.app.backend.AgentGraphNode
import com.spatialagents.app.backend.AgentSession
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.GraphEdgeKind
import com.spatialagents.app.backend.GraphNodeState
import com.spatialagents.app.backend.OrbitSlotAssignment
import com.spatialagents.app.backend.OrchestratorAutoLinker
import com.spatialagents.app.backend.TeamOrbitHelper
import com.spatialagents.app.spatial.AgentGraph3DScene
import com.spatialagents.app.spatial.BotStyleCatalog
import com.spatialagents.app.spatial.BotStyleController
import com.spatialagents.app.spatial.CoreSculptureController
import com.spatialagents.app.spatial.GraphBotTarget3D
import com.spatialagents.app.spatial.GraphCardSlabTarget3D
import com.spatialagents.app.spatial.GraphEdgeTarget3D
import com.spatialagents.app.spatial.KanbanAnchorPx
import com.spatialagents.app.spatial.KanbanViewportPx
import com.spatialagents.app.spatial.NeuralChoreographyController
import com.spatialagents.app.spatial.VibeKanban3DMath

private const val GRAPH_BOX3D_DEPTH_DP = 120f
private const val GRAPH_BOX3D_HALF_DEPTH_DP = GRAPH_BOX3D_DEPTH_DP * 0.5f

/**
 * Exact 2D canvas-relative pixel anchors and card rect reported by each [AgentGraphNodeCard]:
 * - [botPerch]: sits in the empty `42.dp` roof shelf strictly **above** the card's top border so
 *   the 3D bot, halo ring, and beacon never overlap or occlude a single character of card text.
 * - [leftPort] / [rightPort]: midpoints on the card's outer side borders for port-to-port 3D edges.
 * - [topPort]: midpoint on the card's top border for high-arching feedback-loop edges.
 * - [cardLeft]..[cardBottom]: exact card body bounds driving both projected `z = 0` ground shadows
 *   and thin `5 mm` procedural 3D crystal backing slabs behind every floating card.
 */
data class GraphNodeAnchorsPx(
    val botPerch: KanbanAnchorPx,
    val leftPort: KanbanAnchorPx,
    val rightPort: KanbanAnchorPx,
    val topPort: KanbanAnchorPx,
    val cardLeft: Float,
    val cardTop: Float,
    val cardRight: Float,
    val cardBottom: Float,
)

/**
 * Unified single-`SpatialView` 3D renderer for the **Orchestrator Auto-Link Agent Graph**.
 *
 * Depth discipline (`Box3D(requiredDepth = 120.dp)`):
 * - `z = 0dp`: Projected soft ground shadows on the frosted glass canvas.
 * - `z = +4dp..+6dp`: 3D optical-fiber wires & travelling 3D photon dots routed port-to-port.
 * - `z = cardZ - 2.4mm .. cardZ - 7.6mm`: Thin `5.2 mm` procedural rounded 3D crystal backing slab.
 * - `z = +14dp..+40dp`: Crisp Jetpack Compose Cloud Crystal cards (`rotate3D` inward cockpit yaw).
 * - `z = cardZ + 4dp` (above top roof): 3D GLB bots perched cleanly in open air above each card.
 */
@Composable
fun AgentGraph3DView(
    viewportPx: KanbanViewportPx,
    nodeAnchorsPx: Map<String, GraphNodeAnchorsPx>,
    nodes: List<AgentGraphNode>,
    edges: List<AgentGraphEdge>,
    slots: List<OrbitSlotAssignment?>,
    agentsById: Map<String, AgentSession>,
    selectedNodeId: String?,
    isOccluded: Boolean,
    onBotTapped: (slotIndex: Int) -> Unit,
    onSceneReady: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lengthConverter = LocalPhysicalLengthConverter.current
    val selectedBotStyle by BotStyleController.style.collectAsState()
    val showEdges by CoreSculptureController.showThoughtShards.collectAsState()
    val showRoleHalos by CoreSculptureController.showRoleHalos.collectAsState()
    val celebrationSeq by NeuralChoreographyController.celebrationSeq.collectAsState()

    val latestOnBotTapped by rememberUpdatedState(onBotTapped)
    var sceneRef by remember { mutableStateOf<AgentGraph3DScene?>(null) }
    var clockSec by remember { mutableFloatStateOf(0f) }

    val metersPerPx = remember(density, lengthConverter) {
        val m100 = lengthConverter.dpToLength(100.dp, LengthUnit.Meters)
        val px100 = with(density) { 100.dp.toPx() }
        if (px100 > 0f) m100 / px100 else 0.00072f
    }

    val halfDepthMeters = remember(lengthConverter) {
        lengthConverter.dpToLength(GRAPH_BOX3D_HALF_DEPTH_DP.dp, LengthUnit.Meters)
    }

    fun worldZDpToLocalMeters(worldZDp: Float): Float =
        lengthConverter.dpToLength(worldZDp.dp, LengthUnit.Meters) - halfDepthMeters

    val cardHalfWidthPx = with(density) { 103.dp.toPx() }
    val cardHalfHeightPx = with(density) { 54.dp.toPx() }
    val botAboveCenterPx = with(density) { 64.dp.toPx() }

    LaunchedEffect(sceneRef, isOccluded) {
        sceneRef?.root?.enabled = !isOccluded
    }

    DisposableEffect(Unit) {
        onDispose {
            sceneRef?.root?.destroy(true)
            sceneRef = null
        }
    }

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

    fun cardElevationDp(node: AgentGraphNode): Float =
        if (node.isOrchestrator) OrchestratorAutoLinker.ORCHESTRATOR_ELEVATION_DP.toFloat()
        else node.state.zElevationDp.toFloat()

    fun botLocalZ(state: GraphNodeState, isOrch: Boolean): Float {
        val elev = if (isOrch) OrchestratorAutoLinker.ORCHESTRATOR_ELEVATION_DP.toFloat()
        else state.zElevationDp.toFloat()
        return worldZDpToLocalMeters(elev + 4f)
    }

    fun fallbackAnchors(node: AgentGraphNode): GraphNodeAnchorsPx {
        val cx = viewportPx.widthPx * node.normX
        val cy = viewportPx.heightPx * node.normY
        val left = cx - cardHalfWidthPx
        val right = cx + cardHalfWidthPx
        val top = cy - cardHalfHeightPx
        val bottom = cy + cardHalfHeightPx
        return GraphNodeAnchorsPx(
            botPerch = KanbanAnchorPx(cx, cy - botAboveCenterPx),
            leftPort = KanbanAnchorPx(left, cy),
            rightPort = KanbanAnchorPx(right, cy),
            topPort = KanbanAnchorPx(cx, top),
            cardLeft = left,
            cardTop = top,
            cardRight = right,
            cardBottom = bottom,
        )
    }

    fun anchorsForNode(node: AgentGraphNode): GraphNodeAnchorsPx =
        nodeAnchorsPx[node.id] ?: fallbackAnchors(node)

    val orchAsset = remember(selectedBotStyle) {
        BotStyleCatalog.resolveOrchestratorAssetPath(selectedBotStyle)
    }
    val orchNode = nodes.firstOrNull { it.isOrchestrator }
    val anyReview = nodes.any { !it.isOrchestrator && it.state == GraphNodeState.REVIEW }
    val orchPerch = orchNode?.let { anchorsForNode(it).botPerch }
        ?: KanbanAnchorPx(viewportPx.widthPx * 0.12f, viewportPx.heightPx * 0.50f - botAboveCenterPx)
    val orchTarget = GraphBotTarget3D(
        nodeId = OrchestratorAutoLinker.ORCHESTRATOR_NODE_ID,
        slotIndex = -1,
        state = GraphNodeState.RUNNING,
        positionMeters = VibeKanban3DMath.pxAnchorToSceneMeters(
            anchor = orchPerch,
            viewport = viewportPx,
            metersPerPx = metersPerPx,
            zMeters = botLocalZ(GraphNodeState.RUNNING, isOrch = true),
        ),
        status = if (anyReview) AgentStatus.NEEDS_APPROVAL else AgentStatus.RUNNING,
        assetPath = orchAsset,
        accentHex = 0xFFC81E68L,
        isSelected = selectedNodeId == OrchestratorAutoLinker.ORCHESTRATOR_NODE_ID,
        isError = false,
    )

    val nodesBySlot = nodes.filter { !it.isOrchestrator }.associateBy { it.slotIndex }
    val specialistTargets = buildList<GraphBotTarget3D?>(TeamOrbitHelper.ORBIT_CAPACITY) {
        val seenAssets = mutableSetOf(orchAsset)
        for (i in 0 until TeamOrbitHelper.ORBIT_CAPACITY) {
            val node = nodesBySlot[i]
            val slot = slots.getOrNull(i)
            if (node == null || slot == null) {
                add(null)
                continue
            }
            val bound = node.boundAgentId?.let { agentsById[it] }
            val liveStatus = when {
                node.isError -> AgentStatus.ERROR
                node.state == GraphNodeState.REVIEW -> AgentStatus.NEEDS_APPROVAL
                node.state == GraphNodeState.RUNNING -> AgentStatus.RUNNING
                else -> bound?.status ?: AgentStatus.IDLE
            }
            val asset = if (slot.botAssetPath != null && slot.botAssetPath !in seenAssets) {
                seenAssets.add(slot.botAssetPath)
                slot.botAssetPath
            } else {
                BotStyleCatalog.resolveUniqueSubagentAssetPath(
                    selectedStyle = selectedBotStyle,
                    role = slot.role,
                    usedAssets = seenAssets,
                    agentId = bound?.id,
                    agentName = bound?.name,
                    agentRole = bound?.role,
                )
            }
            add(
                GraphBotTarget3D(
                    nodeId = node.id,
                    slotIndex = i,
                    state = node.state,
                    positionMeters = VibeKanban3DMath.pxAnchorToSceneMeters(
                        anchor = anchorsForNode(node).botPerch,
                        viewport = viewportPx,
                        metersPerPx = metersPerPx,
                        zMeters = botLocalZ(node.state, isOrch = false),
                    ),
                    status = liveStatus,
                    assetPath = asset,
                    accentHex = slot.role.accentHex,
                    isSelected = node.id == selectedNodeId,
                    isError = node.isError,
                )
            )
        }
    }

    // Build thin rounded 3D crystal backing slabs seated strictly behind each Compose card face
    val cardSlabTargets = nodes.map { node ->
        val a = anchorsForNode(node)
        val wM = ((a.cardRight - a.cardLeft).coerceAtLeast(120f)) * metersPerPx
        val hM = ((a.cardBottom - a.cardTop).coerceAtLeast(72f)) * metersPerPx
        val thicknessM = when {
            node.state == GraphNodeState.REVIEW -> 0.0064f
            node.isOrchestrator -> 0.0056f
            node.state == GraphNodeState.RUNNING -> 0.0050f
            else -> 0.0040f
        }
        val cardSurfaceZ = worldZDpToLocalMeters(cardElevationDp(node))
        // Front face sits 2.4 mm behind the 2D Compose card face -> zero Z-fighting, zero occlusion
        val slabCenterZ = cardSurfaceZ - (0.0024f + thicknessM * 0.5f)
        val centerPx = KanbanAnchorPx(
            centerX = (a.cardLeft + a.cardRight) * 0.5f,
            centerY = (a.cardTop + a.cardBottom) * 0.5f,
        )
        GraphCardSlabTarget3D(
            nodeId = node.id,
            centerMeters = VibeKanban3DMath.pxAnchorToSceneMeters(centerPx, viewportPx, metersPerPx, slabCenterZ),
            widthMeters = wM,
            heightMeters = hM,
            thicknessMeters = thicknessM,
            yawDeg = OrchestratorAutoLinker.cockpitYawDegrees(node.normX),
            isOrchestrator = node.isOrchestrator,
            isReviewGate = node.state == GraphNodeState.REVIEW,
            isSelected = node.id == selectedNodeId,
            isRunning = node.state == GraphNodeState.RUNNING,
            isError = node.isError,
        )
    }

    // Route 3D optical-fiber wires strictly port-to-port at world z = +4dp (behind all cards & slabs)
    val wireLocalZ = worldZDpToLocalMeters(4f)
    val nodeById = nodes.associateBy { it.id }
    val edgeTargets = edges.mapNotNull { e ->
        val srcNode = nodeById[e.fromNodeId] ?: return@mapNotNull null
        val dstNode = nodeById[e.toNodeId] ?: return@mapNotNull null
        val srcAnchors = anchorsForNode(srcNode)
        val dstAnchors = anchorsForNode(dstNode)
        val (fromPx, toPx) = if (e.kind == GraphEdgeKind.FEEDBACK_LOOP) {
            srcAnchors.topPort to dstAnchors.topPort
        } else if (dstAnchors.leftPort.centerX >= srcAnchors.rightPort.centerX - 18f) {
            srcAnchors.rightPort to dstAnchors.leftPort
        } else {
            srcAnchors.leftPort to dstAnchors.rightPort
        }
        GraphEdgeTarget3D(
            id = e.id,
            fromNodeId = e.fromNodeId,
            toNodeId = e.toNodeId,
            fromMeters = VibeKanban3DMath.pxAnchorToSceneMeters(fromPx, viewportPx, metersPerPx, wireLocalZ),
            toMeters = VibeKanban3DMath.pxAnchorToSceneMeters(toPx, viewportPx, metersPerPx, wireLocalZ),
            kind = e.kind,
        )
    }

    Box3D(modifier = modifier.requiredDepth(GRAPH_BOX3D_DEPTH_DP.dp)) {
        val currentClock = clockSec
        val occludedNow = isOccluded
        val orchNow = orchTarget
        val specsNow = specialistTargets
        val edgesNow = edgeTargets
        val slabsNow = cardSlabTargets
        val edgesOn = showEdges
        val halosOn = showRoleHalos
        val celSeq = celebrationSeq

        SpatialView(
            modifier = Modifier
                .fillMaxSize()
                .requiredDepth(GRAPH_BOX3D_DEPTH_DP.dp)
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
                    edges = edgesNow,
                    cardSlabs = slabsNow,
                    showEdges = edgesOn,
                    showRoleHalos = halosOn,
                    celebrationSeq = celSeq,
                )
            },
        ) { content, _ ->
            val scene = AgentGraph3DScene.create(
                context = context,
                initialOrchestratorAsset = orchAsset,
            )
            content.addEntity(scene.root)
            sceneRef = scene
            onSceneReady()
        }
    }
}
