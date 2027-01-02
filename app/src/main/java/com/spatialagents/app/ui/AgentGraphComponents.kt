package com.spatialagents.app.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.effect3d.rotate3D
import com.pico.spatial.ui.foundation.geometry.Rotation3D
import com.pico.spatial.ui.foundation.geometry.RotationAxis3D
import com.pico.spatial.ui.foundation.hover.SpatialHoverEffectGroup
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.hover.spatialHoverEffectGroup
import com.pico.spatial.ui.foundation.hover.spring as hoverSpring
import com.pico.spatial.ui.foundation.layout.offset as spatialOffset
import com.spatialagents.app.backend.AgentGraphEdge
import com.spatialagents.app.backend.AgentGraphNode
import com.spatialagents.app.backend.AgentRolePreset
import com.spatialagents.app.backend.AgentRuntimeOption
import com.spatialagents.app.backend.GraphEdgeKind
import com.spatialagents.app.backend.GraphNodeState
import com.spatialagents.app.backend.OrbitSlotAssignment
import com.spatialagents.app.backend.OrchestratorAutoLinker
import com.spatialagents.app.spatial.KanbanAnchorPx
import com.spatialagents.app.spatial.KanbanViewportPx
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private val ORCH_ROSE = Color(0xFFC81E68)
private val LOOP_VIOLET = Color(0xFF6D28D9)

/**
 * Step 1: User-selectable Agent Roster Strip above the open 3D Spatial Graph Canvas.
 * Single-pointer click toggles an agent onto/off the canvas; dragging drops it directly onto
 * the canvas; long-pressing opens the runtime & model picker for that specialist.
 */
@Composable
fun AgentChoiceTray(
    slots: List<OrbitSlotAssignment?>,
    defaultRuntime: AgentRuntimeOption,
    onToggleRole: (AgentRolePreset) -> Unit,
    onConfigureRoleModel: (slotIndex: Int) -> Unit,
    onRoleDragStart: (AgentRolePreset, Offset) -> Unit,
    onRoleDragMove: (Offset) -> Unit,
    onRoleDragEnd: () -> Unit,
    onRoleDragCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lang = currentAppLanguage()
    val assignedByRole = remember(slots) {
        slots.filterNotNull().associateBy { it.role }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .crystalSurface(
                cornerRadius = 22.dp,
                fill = Color(0x78FFFFFF),
                borderColor = SpatialPalette.CardBorder,
                borderWidth = 0.85.dp,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.padding(end = 6.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = tr(lang, "STEP 1 · AGENTS", "第 1 步 · 选代理"),
                color = SpatialPalette.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = tr(lang, "Tap or drag", "点击或拖入"),
                color = SpatialPalette.Accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        CrystalBarDivider()

        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (role in AgentRolePreset.entries) {
                val slot = assignedByRole[role]
                val isSelected = slot != null
                val roleColor = Color(role.accentHex)
                var originRoot by remember { mutableStateOf(Offset.Zero) }

                CrystalEyeItemContainer(
                    selected = isSelected,
                    showSelectedCapsule = true,
                    cornerRadius = 999.dp,
                    hoverKey = "roster_role_${role.id}_$isSelected",
                    modifier = Modifier
                        .onGloballyPositioned { originRoot = it.positionInRoot() }
                        .border(
                            width = if (isSelected) 1.1.dp else 0.75.dp,
                            color = if (isSelected) SpatialPalette.Accent.copy(alpha = 0.45f) else SpatialPalette.CardBorder,
                            shape = RoundedCornerShape(999.dp),
                        )
                        .pointerInput(role, isSelected) {
                            if (!isSelected) {
                                detectDragGestures(
                                    onDragStart = { local -> onRoleDragStart(role, originRoot + local) },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        onRoleDragMove(amount)
                                    },
                                    onDragEnd = onRoleDragEnd,
                                    onDragCancel = onRoleDragCancel,
                                )
                            }
                        },
                    onClick = { onToggleRole(role) },
                    onLongClick = if (slot != null) {
                        { onConfigureRoleModel(slot.slotIndex) }
                    } else {
                        null
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(roleColor)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    text = AppStrings.roleName(lang, role),
                                    color = SpatialPalette.TextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                                Text(
                                    text = if (isSelected) "✓" else "+",
                                    color = if (isSelected) SpatialPalette.StatusRunning else SpatialPalette.Accent,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Text(
                                text = (slot?.runtime ?: defaultRuntime).label,
                                color = SpatialPalette.TextMuted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 2D Cloud Crystal Graph Overlay layered cleanly atop [AgentGraph3DView]:
 * draws the calm dot grid, subtle 2D guide curves + edge pill labels, the Orchestrator reasoning
 * banner, and draggable stepped-Z Agent Cards whose top-right perches drive the live 3D bots.
 */
@Composable
fun AgentGraphCanvasOverlay(
    viewportPx: KanbanViewportPx,
    canvasRootTopLeft: Offset,
    nodes: List<AgentGraphNode>,
    edges: List<AgentGraphEdge>,
    selectedNodeId: String?,
    isDropHighlighted: Boolean,
    isOrchestratorThinking: Boolean,
    orchestratorReasoning: String,
    isOccluded: Boolean = false,
    onNodeAnchorsReported: (nodeId: String, anchors: GraphNodeAnchorsPx) -> Unit,
    onMoveNodeNorm: (nodeId: String, nextNormX: Float, nextNormY: Float) -> Unit,
    onSelectNode: (AgentGraphNode) -> Unit,
    onRemoveNode: (AgentGraphNode) -> Unit,
    onApproveNode: (AgentGraphNode) -> Unit,
    onRetryNode: (AgentGraphNode) -> Unit,
    onOpenNodeDiff: (AgentGraphNode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lang = currentAppLanguage()
    val density = LocalDensity.current
    val distinctColumns = remember(nodes) {
        nodes.map { (it.normX * 10f).roundToInt() }.distinct().size
    }
    val cardWidthDp = if (distinctColumns >= 5) 186.dp else 204.dp
    val perchBayHeightDp = 42.dp
    val cardWidthPx = with(density) { cardWidthDp.toPx() }
    val perchBayHeightPx = with(density) { perchBayHeightDp.toPx() }
    val cardBodyEstPx = with(density) { 108.dp.toPx() }
    val totalNodeHeightEstPx = perchBayHeightPx + cardBodyEstPx

    fun clampNodeCenter(node: AgentGraphNode, w: Float, h: Float): Offset {
        val cx = (node.normX * w).coerceIn(cardWidthPx * 0.5f, (w - cardWidthPx * 0.5f).coerceAtLeast(cardWidthPx * 0.5f))
        val minY = totalNodeHeightEstPx * 0.5f + with(density) { 26.dp.toPx() }
        val maxY = (h - totalNodeHeightEstPx * 0.5f - with(density) { 14.dp.toPx() }).coerceAtLeast(minY)
        val cy = (node.normY * h).coerceIn(minY, maxY)
        return Offset(cx, cy)
    }

    fun evalCubic(p0: Offset, c1: Offset, c2: Offset, p3: Offset, t: Float): Offset {
        val u = 1f - t
        val u2 = u * u
        val t2 = t * t
        val x = u2 * u * p0.x + 3f * u2 * t * c1.x + 3f * u * t2 * c2.x + t2 * t * p3.x
        val y = u2 * u * p0.y + 3f * u2 * t * c1.y + 3f * u * t2 * c2.y + t2 * t * p3.y
        return Offset(x, y)
    }

    fun buildEdgeBezier(
        edge: AgentGraphEdge,
        aCenter: Offset,
        bCenter: Offset,
    ): List<Offset> {
        val aCardMidY = aCenter.y + perchBayHeightPx * 0.5f
        val bCardMidY = bCenter.y + perchBayHeightPx * 0.5f
        return if (edge.kind == GraphEdgeKind.FEEDBACK_LOOP) {
            val archY = min(aCenter.y, bCenter.y) - totalNodeHeightEstPx * 0.5f - with(density) { 36.dp.toPx() }
            val topY1 = aCardMidY - cardBodyEstPx * 0.5f
            val topY2 = bCardMidY - cardBodyEstPx * 0.5f
            listOf(
                Offset(aCenter.x, topY1),
                Offset(aCenter.x, archY),
                Offset(bCenter.x, archY),
                Offset(bCenter.x, topY2),
            )
        } else {
            val x1 = aCenter.x + cardWidthPx * 0.5f
            val x2 = bCenter.x - cardWidthPx * 0.5f
            val spanX = abs(x2 - x1)
            val spanY = abs(bCardMidY - aCardMidY)
            // Wide diagonal edges (e.g., 3-branch diamond outer wings -> Gate) bow smoothly along
            // the outer rim so they clear any staggered center card and its 3D roof bot.
            val isWideOuterWing = spanX > with(density) { 300.dp.toPx() } && spanY > with(density) { 72.dp.toPx() }
            val dx1 = if (isWideOuterWing) spanX * 0.72f else maxOf(with(density) { 32.dp.toPx() }, spanX * 0.44f)
            val dx2 = if (isWideOuterWing) spanX * 0.28f else maxOf(with(density) { 32.dp.toPx() }, spanX * 0.44f)
            listOf(
                Offset(x1, aCardMidY),
                Offset(x1 + dx1, aCardMidY),
                Offset(x2 - dx2, bCardMidY),
                Offset(x2, bCardMidY),
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .crystalSurface(
                cornerRadius = 24.dp,
                fill = if (isDropHighlighted) Color(0x5CEBF3FF) else Color(0x36FFFFFF),
                borderColor = if (isDropHighlighted) SpatialPalette.Accent else SpatialPalette.CardBorder,
                borderWidth = if (isDropHighlighted) 1.5.dp else 0.85.dp,
            ),
    ) {
        // 1. Calm architectural dot grid + projected z=0 soft ground shadows + 2D Bezier guides
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 28.dp.toPx()
            var gx = step
            while (gx < size.width) {
                var gy = step
                while (gy < size.height) {
                    drawCircle(
                        color = Color(0x1614171A),
                        radius = 1.25.dp.toPx(),
                        center = Offset(gx, gy),
                    )
                    gy += step
                }
                gx += step
            }

            // Projected multi-band soft ground shadows on the z=0 glass plane directly beneath each
            // elevated card (+14..+40dp) — gives instant stereo levitation depth at near-zero GPU cost.
            for (node in nodes) {
                val center = clampNodeCenter(node, size.width, size.height)
                val cx = center.x
                val cy = center.y
                val cardMidY = cy + perchBayHeightPx * 0.5f
                val elevDp = if (node.isOrchestrator) OrchestratorAutoLinker.ORCHESTRATOR_ELEVATION_DP else node.state.zElevationDp
                val yDrop = (elevDp * 0.30f).dp.toPx()
                val spreadBase = (elevDp * 0.22f).dp.toPx()
                val baseLeft = cx - cardWidthPx * 0.5f
                val baseTop = cardMidY - cardBodyEstPx * 0.5f + yDrop
                val tint = when {
                    node.isError -> Color(0xFFB91C1C)
                    node.state == GraphNodeState.REVIEW -> Color(0xFFB45309)
                    node.isOrchestrator -> ORCH_ROSE
                    node.state == GraphNodeState.RUNNING -> Color(0xFF1D4ED8)
                    else -> Color(0xFF0F172A)
                }
                // 3 nested feathered shadow bands (outer soft halo -> inner core)
                val bands = listOf(
                    Triple(spreadBase * 1.4f, 0.045f, 26.dp.toPx()),
                    Triple(spreadBase * 0.75f, 0.070f, 23.dp.toPx()),
                    Triple(spreadBase * 0.20f, 0.095f, 20.dp.toPx()),
                )
                for ((expand, alpha, cr) in bands) {
                    drawRoundRect(
                        color = tint.copy(alpha = alpha),
                        topLeft = Offset(baseLeft - expand * 0.5f, baseTop - expand * 0.35f),
                        size = Size(cardWidthPx + expand, cardBodyEstPx + expand * 0.75f),
                        cornerRadius = CornerRadius(cr, cr),
                    )
                }
            }

            val nodeMap = nodes.associateBy { it.id }
            for (edge in edges) {
                val a = nodeMap[edge.fromNodeId] ?: continue
                val b = nodeMap[edge.toNodeId] ?: continue
                val aCenter = clampNodeCenter(a, size.width, size.height)
                val bCenter = clampNodeCenter(b, size.width, size.height)
                val (p0, c1, c2, p3) = buildEdgeBezier(edge, aCenter, bCenter)

                val strokeCol = when (edge.kind) {
                    GraphEdgeKind.ORCHESTRATOR -> ORCH_ROSE.copy(alpha = 0.40f)
                    GraphEdgeKind.REVIEW_GATE -> Color(0x99B45309)
                    GraphEdgeKind.FEEDBACK_LOOP -> LOOP_VIOLET.copy(alpha = 0.44f)
                    GraphEdgeKind.NORMAL, GraphEdgeKind.MANUAL -> Color(0x582563EB)
                }

                val path = Path().apply {
                    moveTo(p0.x, p0.y)
                    cubicTo(c1.x, c1.y, c2.x, c2.y, p3.x, p3.y)
                }
                if (edge.kind == GraphEdgeKind.FEEDBACK_LOOP) {
                    drawPath(
                        path = path,
                        color = strokeCol,
                        style = Stroke(
                            width = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)),
                        ),
                    )
                } else {
                    drawPath(
                        path = path,
                        color = strokeCol,
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
        }

        // 2. Floating Edge Label Pills (centered accurately on the open segment between cards)
        val nodeMap = remember(nodes) { nodes.associateBy { it.id } }
        if (viewportPx.widthPx > 100f && viewportPx.heightPx > 100f) {
            val allCenters = nodes.associate { it.id to clampNodeCenter(it, viewportPx.widthPx, viewportPx.heightPx) }
            val padX = with(density) { 18.dp.toPx() }
            val padY = with(density) { 12.dp.toPx() }

            fun hitsOtherNode(pt: Offset, fromId: String, toId: String): Boolean {
                for (other in nodes) {
                    if (other.id == fromId || other.id == toId) continue
                    val oc = allCenters[other.id] ?: continue
                    val left = oc.x - cardWidthPx * 0.5f - padX
                    val right = oc.x + cardWidthPx * 0.5f + padX
                    val top = oc.y - totalNodeHeightEstPx * 0.5f - padY
                    val bottom = oc.y + totalNodeHeightEstPx * 0.5f + padY
                    if (pt.x in left..right && pt.y in top..bottom) return true
                }
                return false
            }

            val minPillY = with(density) { 42.dp.toPx() }
            for (edge in edges) {
                val aCenter = allCenters[edge.fromNodeId] ?: continue
                val bCenter = allCenters[edge.toNodeId] ?: continue
                val (p0, c1, c2, p3) = buildEdgeBezier(edge, aCenter, bCenter)

                val candidateTs = if (edge.kind == GraphEdgeKind.FEEDBACK_LOOP) {
                    listOf(0.50f)
                } else {
                    listOf(0.50f, 0.34f, 0.66f, 0.24f, 0.76f)
                }
                val chosenPt = candidateTs
                    .map { t -> evalCubic(p0, c1, c2, p3, t) }
                    .firstOrNull { !hitsOtherNode(it, edge.fromNodeId, edge.toNodeId) }
                    ?: evalCubic(p0, c1, c2, p3, 0.50f)

                val mx = chosenPt.x
                val my = chosenPt.y.coerceAtLeast(minPillY)
                val lblColor = when (edge.kind) {
                    GraphEdgeKind.ORCHESTRATOR -> ORCH_ROSE
                    GraphEdgeKind.REVIEW_GATE -> SpatialPalette.StatusApproval
                    GraphEdgeKind.FEEDBACK_LOOP -> LOOP_VIOLET
                    GraphEdgeKind.NORMAL, GraphEdgeKind.MANUAL -> SpatialPalette.Accent
                }
                Box(
                    modifier = Modifier
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            val px = (mx - placeable.width * 0.5f).roundToInt()
                                .coerceIn(8, (viewportPx.widthPx - placeable.width - 8f).roundToInt().coerceAtLeast(8))
                            val py = (my - placeable.height * 0.5f).roundToInt().coerceAtLeast(40)
                            layout(placeable.width, placeable.height) {
                                placeable.place(px, py)
                            }
                        }
                        .clip(RoundedCornerShape(999.dp))
                        .background(SpatialPalette.HoverCapsuleBg)
                        .border(0.75.dp, lblColor.copy(alpha = 0.34f), RoundedCornerShape(999.dp))
                        .padding(horizontal = if (distinctColumns >= 5) 6.dp else 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = tr(lang, edge.labelEn, edge.labelZh),
                        color = lblColor,
                        fontSize = if (distinctColumns >= 5) 10.sp else 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        // 3. Top-Center Orchestrator Brain Status Pill
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp, start = 16.dp, end = 16.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(SpatialPalette.HoverCapsuleBg)
                .border(
                    width = if (isOrchestratorThinking) 1.2.dp else 0.85.dp,
                    color = if (isOrchestratorThinking) ORCH_ROSE.copy(alpha = 0.6f) else SpatialPalette.CardBorder,
                    shape = RoundedCornerShape(999.dp),
                )
                .padding(horizontal = 14.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(ORCH_ROSE)
            )
            Text(
                text = orchestratorReasoning,
                color = SpatialPalette.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // 4. Empty Team Hint when only Root Orchestrator is present
        if (nodes.size <= 1) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(start = 140.dp)
                    .width(320.dp)
                    .crystalSurface(
                        cornerRadius = 20.dp,
                        fill = Color(0x94FFFFFF),
                        borderColor = SpatialPalette.Accent.copy(alpha = 0.36f),
                        borderWidth = 1.dp,
                    )
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = tr(lang, "Choose Your Agents Above", "从上方选择你的专职代理"),
                    color = SpatialPalette.Accent,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = tr(
                        lang,
                        "Tap or drag 1–4 specialists onto the canvas, then enter any goal so the Orchestrator can link them automatically.",
                        "点击或拖入 1~4 位专职代理到画布中，输入目标后调度核心将自动决定拓扑并连线。",
                    ),
                    color = SpatialPalette.TextSecondary,
                    fontSize = 12.sp,
                )
            }
        }

        // 5. Draggable Stepped-Z Agent Cards (3D bot perched strictly ABOVE top border)
        if (viewportPx.widthPx > 100f && viewportPx.heightPx > 100f) {
            for (node in nodes) {
                val center = clampNodeCenter(node, viewportPx.widthPx, viewportPx.heightPx)
                val leftPx = (center.x - cardWidthPx * 0.5f).roundToInt()
                val topPx = (center.y - totalNodeHeightEstPx * 0.5f).roundToInt()

                val targetZDp = (if (node.isOrchestrator) OrchestratorAutoLinker.ORCHESTRATOR_ELEVATION_DP else node.state.zElevationDp).dp
                val animatedZ by animateDpAsState(
                    targetValue = targetZDp,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessLow,
                    ),
                    label = "card_z_${node.id}",
                )
                val animatedYaw by animateFloatAsState(
                    targetValue = OrchestratorAutoLinker.cockpitYawDegrees(node.normX),
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "card_yaw_${node.id}",
                )

                // When any 2D modal overlay is open (`isOccluded`), flatten all cards strictly onto
                // the z=0 plane (dropping spatialOffset & rotate3D) so they sit cleanly behind the
                // modal scrim and dialog instead of protruding through it in 3D space.
                val cardSpatialModifier = if (isOccluded) {
                    Modifier
                        .offset { IntOffset(leftPx, topPx) }
                        .width(cardWidthDp)
                } else {
                    Modifier
                        .offset { IntOffset(leftPx, topPx) }
                        .width(cardWidthDp)
                        .spatialOffset(z = animatedZ)
                        .rotate3D { Rotation3D(degree = animatedYaw, axis = RotationAxis3D.Y) }
                }

                AgentGraphNodeCard(
                    node = node,
                    isSelected = node.id == selectedNodeId,
                    isThinking = node.isOrchestrator && isOrchestratorThinking,
                    isOccluded = isOccluded,
                    canvasRootTopLeft = canvasRootTopLeft,
                    viewportPx = viewportPx,
                    perchBayHeightDp = perchBayHeightDp,
                    modifier = cardSpatialModifier,
                    onAnchorsReported = { anchors -> onNodeAnchorsReported(node.id, anchors) },
                    onDragDeltaPx = { dxPx, dyPx ->
                        if (viewportPx.widthPx > 10f && viewportPx.heightPx > 10f) {
                            val nextX = (node.normX + dxPx / viewportPx.widthPx).coerceIn(0.08f, 0.92f)
                            val nextY = (node.normY + dyPx / viewportPx.heightPx).coerceIn(0.22f, 0.80f)
                            onMoveNodeNorm(node.id, nextX, nextY)
                        }
                    },
                    onSelect = { onSelectNode(node) },
                    onRemove = { onRemoveNode(node) },
                    onApprove = { onApproveNode(node) },
                    onRetry = { onRetryNode(node) },
                    onOpenDiff = { onOpenNodeDiff(node) },
                )
            }
        }

        // 6. Bottom-Right Spatial Depth Legend
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(SpatialPalette.HoverCapsuleBg)
                .border(0.75.dp, SpatialPalette.CardBorder, RoundedCornerShape(999.dp))
                .padding(horizontal = 11.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LegendItem(ORCH_ROSE, tr(lang, "Orchestrator", "调度核心"))
            LegendItem(SpatialPalette.Accent, tr(lang, "+26dp Active", "+26dp 执行"))
            LegendItem(SpatialPalette.StatusApproval, tr(lang, "+40dp Gate", "+40dp 门控"))
            LegendItem(LOOP_VIOLET, tr(lang, "Retry Loop", "自愈回环"))
        }
    }
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(text = label, color = SpatialPalette.TextSecondary, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun AgentGraphNodeCard(
    node: AgentGraphNode,
    isSelected: Boolean,
    isThinking: Boolean,
    isOccluded: Boolean,
    canvasRootTopLeft: Offset,
    viewportPx: KanbanViewportPx,
    perchBayHeightDp: androidx.compose.ui.unit.Dp,
    onAnchorsReported: (GraphNodeAnchorsPx) -> Unit,
    onDragDeltaPx: (Float, Float) -> Unit,
    onSelect: () -> Unit,
    onRemove: () -> Unit,
    onApprove: () -> Unit,
    onRetry: () -> Unit,
    onOpenDiff: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lang = currentAppLanguage()
    val density = LocalDensity.current
    val botClearanceAboveTopPx = with(density) { 28.dp.toPx() }
    val isGate = node.state == GraphNodeState.REVIEW
    val accent = when {
        node.isOrchestrator -> ORCH_ROSE
        node.isError -> SpatialPalette.StatusError
        isGate -> SpatialPalette.StatusApproval
        node.state == GraphNodeState.DONE -> SpatialPalette.StatusRunning
        node.state == GraphNodeState.RUNNING -> SpatialPalette.Accent
        else -> SpatialPalette.StatusIdle
    }
    val cardFill = when {
        node.isOrchestrator -> Color(0xECFFFAFD)
        isGate -> Color(0xF2FFFDF5)
        isSelected -> Color(0xEEFFFFFF)
        node.state == GraphNodeState.STANDBY -> Color(0xDCFFFFFF)
        else -> Color(0xE6FFFFFF)
    }
    val borderColor = when {
        isThinking -> ORCH_ROSE
        isSelected -> SpatialPalette.Accent
        node.isOrchestrator -> ORCH_ROSE.copy(alpha = 0.44f)
        node.isError -> SpatialPalette.StatusError.copy(alpha = 0.64f)
        isGate -> SpatialPalette.StatusApproval.copy(alpha = 0.62f)
        else -> SpatialPalette.CardBorder
    }

    val cardHoverGroup = remember(node.id) { SpatialHoverEffectGroup.obtain() }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Dedicated empty roof bay strictly ABOVE the card: 3D bot stands here in open space
        // so it can NEVER overlap or hide any card text regardless of stereo head angle.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(perchBayHeightDp),
        )

        Box(
            modifier = if (isOccluded) {
                Modifier.fillMaxWidth()
            } else {
                Modifier
                    .fillMaxWidth()
                    .spatialHoverEffectGroup(cardHoverGroup.behavior(SpatialHoverEffectGroup.Behavior.TriggerAndResponder))
                    .spatialHoverEffect { ctx ->
                        animation(hoverSpring()) {
                            scale(if (ctx.isActive) 1.028f else 1.0f)
                            offset(y = if (ctx.isActive) (-2).dp else 0.dp)
                        }
                    }
            },
        ) {
        CrystalEyeItemContainer(
            selected = isSelected,
            showSelectedCapsule = false,
            cornerRadius = 20.dp,
            hoverKey = "graph_node_${node.id}",
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    val r = coords.boundsInRoot()
                    val left = r.left - canvasRootTopLeft.x
                    val right = r.right - canvasRootTopLeft.x
                    val top = r.top - canvasRootTopLeft.y
                    val bottom = r.bottom - canvasRootTopLeft.y
                    val midX = (left + right) * 0.5f
                    val midY = (top + bottom) * 0.5f
                    onAnchorsReported(
                        GraphNodeAnchorsPx(
                            botPerch = KanbanAnchorPx(midX, top - botClearanceAboveTopPx),
                            leftPort = KanbanAnchorPx(left, midY),
                            rightPort = KanbanAnchorPx(right, midY),
                            topPort = KanbanAnchorPx(midX, top),
                            cardLeft = left,
                            cardTop = top,
                            cardRight = right,
                            cardBottom = bottom,
                        )
                    )
                }
                .crystalSurface(
                    cornerRadius = 20.dp,
                    fill = cardFill,
                    borderColor = borderColor,
                    borderWidth = if (isSelected || isGate || isThinking) 1.3.dp else 0.85.dp,
                )
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x78FFFFFF),
                            Color(0x18FFFFFF),
                            Color.Transparent,
                        )
                    ),
                    shape = RoundedCornerShape(20.dp),
                )
                .pointerInput(node.id, viewportPx) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onDragDeltaPx(dragAmount.x, dragAmount.y)
                    }
                },
            onClick = onSelect,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                val localizedSubtitle = if (node.isOrchestrator) {
                    tr(lang, "Topology Brain · ${node.runtime.label}", "拓扑大脑 · ${node.runtime.label}")
                } else {
                    val roleLbl = node.role?.let { AppStrings.roleName(lang, it) } ?: node.subtitle
                    "$roleLbl · ${node.runtime.label}"
                }
                val localizedTitle = if (node.isOrchestrator) {
                    tr(lang, "Orchestrator", "调度核心")
                } else {
                    node.title
                }
                val localizedSummary = tr(lang, node.taskSummaryEn, node.taskSummaryZh)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(accent))
                    Text(
                        text = localizedSubtitle,
                        color = SpatialPalette.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }

                Text(
                    text = localizedTitle,
                    color = SpatialPalette.TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Text(
                    text = localizedSummary,
                    color = if (node.isError) SpatialPalette.StatusError else SpatialPalette.TextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                if (node.progressPercent > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0x1414171A))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth((node.progressPercent.coerceIn(8, 100)) / 100f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(accent)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // On REVIEW / ERROR gate cards, engine is already shown in the top subtitle so
                    // keeping the footer depth badge compact (`+40dp`) gives Approve + Diff / Retry
                    // generous room with zero text truncation even in 5-column pipelines.
                    val zText = when {
                        node.isOrchestrator -> "ROOT · +${OrchestratorAutoLinker.ORCHESTRATOR_ELEVATION_DP}dp"
                        isGate -> "+${node.state.zElevationDp}dp"
                        else -> "${node.runtime.label} · +${node.state.zElevationDp}dp"
                    }
                    val zColor = when {
                        node.isOrchestrator -> ORCH_ROSE
                        node.isError -> SpatialPalette.StatusError
                        isGate -> SpatialPalette.StatusApproval
                        else -> SpatialPalette.TextMuted
                    }
                    Text(
                        text = zText,
                        color = zColor,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (isGate) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        softWrap = false,
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isGate) {
                            if (node.isError) {
                                CrystalEyeButton(
                                    label = tr(lang, "Retry", "重试"),
                                    contentColor = SpatialPalette.StatusError,
                                    fontSize = 11.5.sp,
                                    height = 26.dp,
                                    horizontalPadding = 7.dp,
                                    onClick = onRetry,
                                    hoverKey = "gn_retry_${node.id}",
                                )
                                CrystalEyeButton(
                                    label = tr(lang, "Diff", "变更"),
                                    contentColor = SpatialPalette.Accent,
                                    fontSize = 11.5.sp,
                                    height = 26.dp,
                                    horizontalPadding = 6.dp,
                                    onClick = onOpenDiff,
                                    hoverKey = "gn_diff_err_${node.id}",
                                )
                            } else {
                                CrystalEyeButton(
                                    label = tr(lang, "Approve", "批准"),
                                    contentColor = SpatialPalette.StatusRunning,
                                    fontSize = 11.5.sp,
                                    height = 26.dp,
                                    horizontalPadding = 7.dp,
                                    onClick = onApprove,
                                    hoverKey = "gn_approve_${node.id}",
                                )
                                CrystalEyeButton(
                                    label = tr(lang, "Diff", "变更"),
                                    contentColor = SpatialPalette.Accent,
                                    fontSize = 11.5.sp,
                                    height = 26.dp,
                                    horizontalPadding = 6.dp,
                                    onClick = onOpenDiff,
                                    hoverKey = "gn_diff_${node.id}",
                                )
                            }
                        } else if (!node.isOrchestrator) {
                            CrystalEyeCloseButton(
                                onClick = onRemove,
                                hoverKey = "gn_remove_${node.id}",
                            )
                        }
                    }
                }
            }
        }
        }
    }
}
