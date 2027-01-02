package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.layout.offset as spatialOffset
import com.spatialagents.app.backend.AgentRuntimeOption
import com.spatialagents.app.backend.KanbanColumn
import com.spatialagents.app.backend.KanbanTicket
import com.spatialagents.app.backend.OrbitSlotAssignment
import com.spatialagents.app.backend.TeamOrbitHelper
import com.spatialagents.app.spatial.KanbanAnchorPx

/**
 * Open-air Top 3D Agent Bench hovering above the 4 Vibe Kanban columns.
 *
 * The real 3D squishy GLB bots render in [VibeKanban3DView] right at these reported anchor coordinates,
 * while clean glass tags beneath each perch allow 1-tap assignment, drag-onto-Backlog, or model switching.
 */
@Composable
fun VibeKanbanBenchStrip(
    slots: List<OrbitSlotAssignment?>,
    deployedSlotIndices: Set<Int>,
    orchestratorRuntime: AgentRuntimeOption,
    orchestratorSummary: String,
    whisperText: String,
    hasReviewGate: Boolean,
    boardRootTopLeft: Offset,
    onBenchAnchorReported: (slotIndex: Int, anchor: KanbanAnchorPx) -> Unit,
    onOrchestratorClick: () -> Unit,
    onOrchestratorModelClick: () -> Unit,
    onBenchBotClick: (slotIndex: Int) -> Unit,
    onBenchBotModelClick: (slotIndex: Int) -> Unit,
    onBotDragStart: (slotIndex: Int, startRootOffset: Offset) -> Unit,
    onBotDragMove: (delta: Offset) -> Unit,
    onBotDragEnd: () -> Unit,
    onBotDragCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lang = currentAppLanguage()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(126.dp),
    ) {
        // Subtle open-air translucent Cloud Crystal bench ledge resting behind the bots' feet
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(0.94f)
                .height(34.dp)
                .padding(bottom = 4.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x3DFFFFFF))
                .border(0.75.dp, SpatialPalette.CardBorder, RoundedCornerShape(999.dp))
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Left Standby Specialist Bench (Slots 0 & 1)
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom,
            ) {
                BenchSpecialistPerch(
                    slotIndex = 0,
                    slot = slots.getOrNull(0),
                    isDeployed = 0 in deployedSlotIndices,
                    boardRootTopLeft = boardRootTopLeft,
                    onAnchorReported = onBenchAnchorReported,
                    onClick = { onBenchBotClick(0) },
                    onLongClick = { onBenchBotModelClick(0) },
                    onDragStart = { off -> onBotDragStart(0, off) },
                    onDragMove = onBotDragMove,
                    onDragEnd = onBotDragEnd,
                    onDragCancel = onBotDragCancel,
                )
                BenchSpecialistPerch(
                    slotIndex = 1,
                    slot = slots.getOrNull(1),
                    isDeployed = 1 in deployedSlotIndices,
                    boardRootTopLeft = boardRootTopLeft,
                    onAnchorReported = onBenchAnchorReported,
                    onClick = { onBenchBotClick(1) },
                    onLongClick = { onBenchBotModelClick(1) },
                    onDragStart = { off -> onBotDragStart(1, off) },
                    onDragMove = onBotDragMove,
                    onDragEnd = onBotDragEnd,
                    onDragCancel = onBotDragCancel,
                )
            }

            // Center Hero Orchestrator Perch (slotIndex = -1)
            Column(
                modifier = Modifier
                    .width(248.dp)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Live whisper badge above Orchestrator
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(SpatialPalette.HoverCapsuleBg)
                        .border(
                            width = 0.85.dp,
                            color = if (hasReviewGate) {
                                SpatialPalette.StatusApproval.copy(alpha = 0.45f)
                            } else {
                                SpatialPalette.CardBorder
                            },
                            shape = RoundedCornerShape(999.dp),
                        )
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (hasReviewGate) SpatialPalette.StatusApproval else SpatialPalette.Accent)
                    )
                    Text(
                        text = whisperText,
                        color = if (hasReviewGate) SpatialPalette.StatusApproval else SpatialPalette.TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Transparent 3D Bot Perch Target (Center Orchestrator renders right here in VibeKanban3DView)
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .size(64.dp, 52.dp)
                        .onGloballyPositioned { coords ->
                            val r = coords.boundsInRoot()
                            onBenchAnchorReported(
                                -1,
                                KanbanAnchorPx(
                                    centerX = (r.left + r.right) * 0.5f - boardRootTopLeft.x,
                                    centerY = (r.top + r.bottom) * 0.5f - boardRootTopLeft.y,
                                ),
                            )
                        }
                )

                // Clean eye-focus-only tag on the bench ledge
                CrystalEyeItemContainer(
                    selected = false,
                    cornerRadius = 999.dp,
                    hoverKey = "bench_orch_tag_${orchestratorRuntime.cliName}",
                    onClick = onOrchestratorClick,
                    onLongClick = onOrchestratorModelClick,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = tr(lang, "★ Orchestrator", "★ 调度核心"),
                            color = SpatialPalette.Accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                        Text(
                            text = "· $orchestratorSummary",
                            color = SpatialPalette.TextSecondary,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Right Standby Specialist Bench (Slots 2 & 3)
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom,
            ) {
                BenchSpecialistPerch(
                    slotIndex = 2,
                    slot = slots.getOrNull(2),
                    isDeployed = 2 in deployedSlotIndices,
                    boardRootTopLeft = boardRootTopLeft,
                    onAnchorReported = onBenchAnchorReported,
                    onClick = { onBenchBotClick(2) },
                    onLongClick = { onBenchBotModelClick(2) },
                    onDragStart = { off -> onBotDragStart(2, off) },
                    onDragMove = onBotDragMove,
                    onDragEnd = onBotDragEnd,
                    onDragCancel = onBotDragCancel,
                )
                BenchSpecialistPerch(
                    slotIndex = 3,
                    slot = slots.getOrNull(3),
                    isDeployed = 3 in deployedSlotIndices,
                    boardRootTopLeft = boardRootTopLeft,
                    onAnchorReported = onBenchAnchorReported,
                    onClick = { onBenchBotClick(3) },
                    onLongClick = { onBenchBotModelClick(3) },
                    onDragStart = { off -> onBotDragStart(3, off) },
                    onDragMove = onBotDragMove,
                    onDragEnd = onBotDragEnd,
                    onDragCancel = onBotDragCancel,
                )
            }
        }
    }
}

@Composable
private fun BenchSpecialistPerch(
    slotIndex: Int,
    slot: OrbitSlotAssignment?,
    isDeployed: Boolean,
    boardRootTopLeft: Offset,
    onAnchorReported: (slotIndex: Int, anchor: KanbanAnchorPx) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val lang = currentAppLanguage()
    var originInRoot by remember { mutableStateOf(Offset.Zero) }

    Column(
        modifier = Modifier
            .width(152.dp)
            .fillMaxHeight()
            .onGloballyPositioned { originInRoot = it.positionInRoot() }
            .pointerInput(slotIndex, slot, isDeployed) {
                if (slot != null && !isDeployed) {
                    detectDragGestures(
                        onDragStart = { local -> onDragStart(originInRoot + local) },
                        onDrag = { change, amount ->
                            change.consume()
                            onDragMove(amount)
                        },
                        onDragEnd = onDragEnd,
                        onDragCancel = onDragCancel,
                    )
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom,
    ) {
        // 3D Bot Perch Anchor above the bench tag
        Box(
            modifier = Modifier
                .size(64.dp, 64.dp)
                .onGloballyPositioned { coords ->
                    val r = coords.boundsInRoot()
                    onAnchorReported(
                        slotIndex,
                        KanbanAnchorPx(
                            centerX = (r.left + r.right) * 0.5f - boardRootTopLeft.x,
                            centerY = (r.top + r.bottom) * 0.5f - boardRootTopLeft.y,
                        ),
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            // Subtle ghost ring when the 3D bot has leaped onto an active Kanban card
            if (slot != null && isDeployed) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .border(1.dp, Color(slot.role.accentHex).copy(alpha = 0.28f), CircleShape)
                )
            }
        }

        // Clean eye-focus-only bench tag
        CrystalEyeItemContainer(
            selected = false,
            cornerRadius = 999.dp,
            hoverKey = "bench_slot_${slotIndex}_${slot?.role?.id}_$isDeployed",
            onClick = onClick,
            onLongClick = if (slot != null) onLongClick else null,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (slot != null) {
                    Box(
                        modifier = Modifier
                            .size(6.5.dp)
                            .clip(CircleShape)
                            .background(
                                if (isDeployed) SpatialPalette.TextMuted.copy(alpha = 0.45f)
                                else Color(slot.role.accentHex)
                            )
                    )
                    val roleLbl = AppStrings.roleName(lang, slot.role)
                    val statusSuffix = if (isDeployed) {
                        tr(lang, " (on card)", " (作业中)")
                    } else {
                        " · ${slot.runtime.label}"
                    }
                    Text(
                        text = "$roleLbl$statusSuffix",
                        color = if (isDeployed) SpatialPalette.TextMuted else SpatialPalette.TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = if (isDeployed) FontWeight.Normal else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(
                        text = tr(lang, "+ Add Bot", "+ 添加机器人"),
                        color = SpatialPalette.Accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Single stepped-depth Vibe Kanban column (`Plan` 0dp · `In Progress` +12dp · `Needs Review` +28dp · `Shipped` 0dp).
 */
@Composable
fun VibeKanbanColumnView(
    column: KanbanColumn,
    tickets: List<KanbanTicket>,
    slots: List<OrbitSlotAssignment?>,
    selectedTicketId: String?,
    isDropHighlighted: Boolean,
    boardRootTopLeft: Offset,
    onColumnBoundsReported: (KanbanColumn, Rect) -> Unit,
    onCardBoundsReported: (ticketId: String, Rect) -> Unit,
    onCardBotPerchReported: (ticketId: String, KanbanAnchorPx) -> Unit,
    onSelectTicket: (KanbanTicket) -> Unit,
    onStartTicket: (KanbanTicket) -> Unit,
    onPromoteToReview: (KanbanTicket) -> Unit,
    onApproveTicket: (KanbanTicket) -> Unit,
    onRejectTicket: (KanbanTicket) -> Unit,
    onRetryTicket: (KanbanTicket) -> Unit,
    onOpenDiff: (KanbanTicket) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lang = currentAppLanguage()
    val dotColor = when (column) {
        KanbanColumn.PLAN -> SpatialPalette.StatusIdle
        KanbanColumn.CODING -> SpatialPalette.Accent
        KanbanColumn.REVIEW -> SpatialPalette.StatusApproval
        KanbanColumn.SHIPPED -> SpatialPalette.StatusRunning
    }
    val title = when (column) {
        KanbanColumn.PLAN -> tr(lang, "Backlog / Plan", "规划待办")
        KanbanColumn.CODING -> tr(lang, "In Progress", "代理编码中")
        KanbanColumn.REVIEW -> tr(lang, "Needs Review", "差异审批")
        KanbanColumn.SHIPPED -> tr(lang, "Shipped", "已合入交付")
    }
    val zTag = if (column.zElevationDp > 0) "z: +${column.zElevationDp}dp" else "z: 0dp"

    val colFill = when {
        isDropHighlighted -> SpatialPalette.Accent.copy(alpha = 0.12f)
        column == KanbanColumn.REVIEW -> Color(0x52FFFBF0)
        else -> SpatialPalette.SubCardBg
    }
    val colBorder = when {
        isDropHighlighted -> SpatialPalette.Accent
        column == KanbanColumn.REVIEW -> SpatialPalette.StatusApproval.copy(alpha = 0.34f)
        else -> SpatialPalette.CardBorder
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .spatialOffset(z = column.zElevationDp.dp)
            .onGloballyPositioned { onColumnBoundsReported(column, it.boundsInRoot()) }
            .crystalSurface(
                cornerRadius = 20.dp,
                fill = colFill,
                borderColor = colBorder,
                borderWidth = if (isDropHighlighted || column == KanbanColumn.REVIEW) 1.1.dp else 0.75.dp,
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Column Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = "$title (${tickets.size})",
                    color = if (column == KanbanColumn.REVIEW) SpatialPalette.StatusApproval else SpatialPalette.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = zTag,
                color = if (column.zElevationDp > 0) dotColor else SpatialPalette.TextMuted,
                fontSize = 10.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
            )
        }

        if (tickets.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = when (column) {
                        KanbanColumn.PLAN -> tr(
                            lang,
                            "Speak or add a task below,\nthen drag a 3D bot here.",
                            "在下方语音或输入新建任务，\n拖入顶部 3D 机器人启动。",
                        )
                        KanbanColumn.CODING -> tr(lang, "No active worktrees", "暂无编码中的工作树")
                        KanbanColumn.REVIEW -> tr(lang, "All clear · 0 gates waiting ✓", "暂无待审批项 ✓")
                        KanbanColumn.SHIPPED -> tr(lang, "Approved patches settle here", "已批准合入的任务将归档至此")
                    },
                    color = SpatialPalette.TextMuted,
                    fontSize = 12.sp,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 4.dp),
            ) {
                items(tickets, key = { it.id }) { ticket ->
                    VibeKanbanCard(
                        ticket = ticket,
                        assignedSlot = ticket.assignedSlotIndex?.let { slots.getOrNull(it) },
                        isSelected = ticket.id == selectedTicketId,
                        isDropTarget = isDropHighlighted && column == KanbanColumn.PLAN,
                        boardRootTopLeft = boardRootTopLeft,
                        onCardBoundsReported = { rect -> onCardBoundsReported(ticket.id, rect) },
                        onBotPerchReported = { anchor -> onCardBotPerchReported(ticket.id, anchor) },
                        onClick = { onSelectTicket(ticket) },
                        onStart = { onStartTicket(ticket) },
                        onPromoteToReview = { onPromoteToReview(ticket) },
                        onApprove = { onApproveTicket(ticket) },
                        onReject = { onRejectTicket(ticket) },
                        onRetry = { onRetryTicket(ticket) },
                        onOpenDiff = { onOpenDiff(ticket) },
                    )
                }
            }
        }
    }
}

@Composable
private fun VibeKanbanCard(
    ticket: KanbanTicket,
    assignedSlot: OrbitSlotAssignment?,
    isSelected: Boolean,
    isDropTarget: Boolean,
    boardRootTopLeft: Offset,
    onCardBoundsReported: (Rect) -> Unit,
    onBotPerchReported: (KanbanAnchorPx) -> Unit,
    onClick: () -> Unit,
    onStart: () -> Unit,
    onPromoteToReview: () -> Unit,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onRetry: () -> Unit,
    onOpenDiff: () -> Unit,
) {
    val lang = currentAppLanguage()
    val isActiveBotCard = (ticket.column == KanbanColumn.CODING || ticket.column == KanbanColumn.REVIEW) &&
        ticket.assignedSlotIndex != null
    val isReview = ticket.column == KanbanColumn.REVIEW
    val cardAccent = when {
        ticket.isError -> SpatialPalette.StatusError
        isReview -> SpatialPalette.StatusApproval
        ticket.column == KanbanColumn.SHIPPED -> SpatialPalette.StatusRunning
        else -> SpatialPalette.Accent
    }

    val cardFill = when {
        isDropTarget -> Color(0x88EBF3FF)
        isSelected -> Color(0xB8FFFFFF)
        isReview -> Color(0x9CFFFDF7)
        else -> SpatialPalette.CardBg
    }
    val borderColor = when {
        isDropTarget -> SpatialPalette.Accent
        isSelected -> SpatialPalette.Accent.copy(alpha = 0.72f)
        ticket.isError -> SpatialPalette.StatusError.copy(alpha = 0.55f)
        isReview -> SpatialPalette.StatusApproval.copy(alpha = 0.52f)
        else -> SpatialPalette.CardBorder
    }

    CrystalEyeItemContainer(
        selected = isSelected,
        showSelectedCapsule = false,
        cornerRadius = 16.dp,
        hoverKey = "kb_card_${ticket.id}",
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { onCardBoundsReported(it.boundsInRoot()) }
            .crystalSurface(
                cornerRadius = 16.dp,
                fill = cardFill,
                borderColor = borderColor,
                borderWidth = if (isSelected || isReview || isDropTarget) 1.15.dp else 0.75.dp,
            ),
        onClick = onClick,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Dedicated top-right 3D bot perch anchor shifted slightly inward so +Z parallax
            // keeps the bot cleanly inside its own card shoulder with zero neighbor overlap!
            if (isActiveBotCard) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 10.dp, end = 12.dp)
                        .size(44.dp)
                        .onGloballyPositioned { coords ->
                            val r = coords.boundsInRoot()
                            onBotPerchReported(
                                KanbanAnchorPx(
                                    centerX = (r.left + r.right) * 0.5f - boardRootTopLeft.x,
                                    centerY = (r.top + r.bottom) * 0.5f - boardRootTopLeft.y,
                                ),
                            )
                        }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 11.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Card title (reserves clean right pocket for the perched 3D bot)
                Text(
                    text = ticket.title,
                    color = SpatialPalette.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = if (isActiveBotCard) 58.dp else 0.dp),
                )

                // Worktree branch & live Diff stat
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = if (isActiveBotCard) 58.dp else 0.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = ticket.worktreeLabel,
                        color = SpatialPalette.TextSecondary,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = ticket.diffStatLabel,
                        color = cardAccent,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }

                // Pending approval command / error line on Needs Review cards
                if (isReview && !ticket.pendingCommand.isNullOrBlank()) {
                    Text(
                        text = ticket.pendingCommand,
                        color = if (ticket.isError) SpatialPalette.StatusError else SpatialPalette.StatusApproval,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Slim progress strip for Coding & Needs Review cards
                if (ticket.column == KanbanColumn.CODING || ticket.column == KanbanColumn.REVIEW) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0x161C1E21))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth((ticket.progressPercent.coerceIn(8, 100)) / 100f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(cardAccent)
                        )
                    }
                }

                // Footer: assigned bot label + eye-focus-only workflow actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val assignedText = when {
                        assignedSlot != null -> {
                            val roleLbl = AppStrings.roleName(lang, assignedSlot.role)
                            "$roleLbl · ${assignedSlot.runtime.label}"
                        }
                        ticket.column == KanbanColumn.PLAN -> tr(lang, "Drop 3D bot", "拖入 3D 机器人")
                        else -> tr(lang, "Clean 2D", "已归档")
                    }
                    Text(
                        text = assignedText,
                        color = SpatialPalette.TextMuted,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        when (ticket.column) {
                            KanbanColumn.PLAN -> {
                                CrystalEyeButton(
                                    label = tr(lang, "▶ Start", "▶ 启动"),
                                    contentColor = SpatialPalette.Accent,
                                    fontSize = 12.sp,
                                    height = 28.dp,
                                    horizontalPadding = 8.dp,
                                    onClick = onStart,
                                    hoverKey = "kb_start_${ticket.id}",
                                )
                            }
                            KanbanColumn.CODING -> {
                                CrystalEyeButton(
                                    label = tr(lang, "→ Review", "→ 提审"),
                                    contentColor = SpatialPalette.StatusApproval,
                                    fontSize = 12.sp,
                                    height = 28.dp,
                                    horizontalPadding = 8.dp,
                                    onClick = onPromoteToReview,
                                    hoverKey = "kb_rev_${ticket.id}",
                                )
                            }
                            KanbanColumn.REVIEW -> {
                                if (ticket.isError) {
                                    CrystalEyeButton(
                                        label = tr(lang, "↻ Retry", "↻ 重试"),
                                        contentColor = SpatialPalette.Accent,
                                        fontSize = 12.sp,
                                        height = 28.dp,
                                        horizontalPadding = 8.dp,
                                        onClick = onRetry,
                                        hoverKey = "kb_retry_${ticket.id}",
                                    )
                                } else {
                                    CrystalEyeButton(
                                        label = tr(lang, "✓ Approve", "✓ 批准"),
                                        contentColor = SpatialPalette.StatusRunning,
                                        fontSize = 12.sp,
                                        height = 28.dp,
                                        horizontalPadding = 8.dp,
                                        onClick = onApprove,
                                        hoverKey = "kb_approve_${ticket.id}",
                                    )
                                    CrystalEyeButton(
                                        label = tr(lang, "Diff", "变更"),
                                        contentColor = SpatialPalette.Accent,
                                        fontSize = 11.5.sp,
                                        height = 28.dp,
                                        horizontalPadding = 7.dp,
                                        onClick = onOpenDiff,
                                        hoverKey = "kb_diff_${ticket.id}",
                                    )
                                    CrystalEyeButton(
                                        label = "×",
                                        contentColor = SpatialPalette.StatusError,
                                        fontSize = 13.sp,
                                        height = 28.dp,
                                        horizontalPadding = 6.dp,
                                        onClick = onReject,
                                        hoverKey = "kb_reject_${ticket.id}",
                                    )
                                }
                            }
                            KanbanColumn.SHIPPED -> {
                                CrystalEyeButton(
                                    label = tr(lang, "Diff", "变更"),
                                    contentColor = SpatialPalette.TextSecondary,
                                    fontSize = 11.5.sp,
                                    height = 26.dp,
                                    horizontalPadding = 7.dp,
                                    onClick = onOpenDiff,
                                    hoverKey = "kb_shipped_diff_${ticket.id}",
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
