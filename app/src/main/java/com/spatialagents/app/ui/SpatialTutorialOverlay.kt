package com.spatialagents.app.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.layout.offset as spatialOffset
import com.spatialagents.app.spatial.SpatialWindowSpacing
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class TutorialTargetId {
    WORKSPACES,
    ORBIT_STAGE,
    ROLE_ORBIT,
    MISSION_BAR,
    BOTTOM_AUGMENT,
}

data class TutorialStepSpec(
    val id: TutorialTargetId,
    val titleEn: String,
    val titleZh: String,
    val bodyEn: String,
    val bodyZh: String,
) {
    fun title(lang: AppLanguage): String = tr(lang, titleEn, titleZh)
    fun body(lang: AppLanguage): String = tr(lang, bodyEn, bodyZh)
}

object SpatialTutorialCatalog {
    val steps: List<TutorialStepSpec> = listOf(
        TutorialStepSpec(
            id = TutorialTargetId.WORKSPACES,
            titleEn = "Left Wing: Workspaces",
            titleZh = "左侧翼：工作空间",
            bodyEn = "Switch between project workspaces, add remote folders, or long-press any workspace to close it.",
            bodyZh = "在左侧微弯云晶翼切换项目工作空间，点击「+ 添加空间」浏览远程目录，长按可关闭空间。",
        ),
        TutorialStepSpec(
            id = TutorialTargetId.ORBIT_STAGE,
            titleEn = "Step 1: Choose Your Agents",
            titleZh = "第 1 步：选择你的代理",
            bodyEn = "Tap or drag 1–4 specialists onto the 3D spatial canvas beside the root Orchestrator. Long-press any agent chip to change its runtime or model.",
            bodyZh = "点击或拖入 1~4 位专职代理到 3D 画布中，长按任意代理可切换模型或引擎。",
        ),
        TutorialStepSpec(
            id = TutorialTargetId.ROLE_ORBIT,
            titleEn = "Step 2: Orchestrator Auto-Links",
            titleZh = "第 2 步：调度核心自动连线",
            bodyEn = "Give any goal and the Orchestrator decides parallel/sequential 3D links, retry loops, and +38dp Human Gates automatically. Tap any card or 3D bot to inspect Diff & Terminal.",
            bodyZh = "下达任意目标后，调度核心会自动规划并行/串行 3D 连线、失败自愈回环与 +38dp 人工审批门控；点击任意节点或 3D 机器人可在右侧查看代码差异与终端。",
        ),
        TutorialStepSpec(
            id = TutorialTargetId.MISSION_BAR,
            titleEn = "Voice & Goal Launcher",
            titleZh = "语音与目标指令栏",
            bodyEn = "Tap Voice, pick a scenario, or type your own goal and tap Link & Run to let the Orchestrator wire and execute your team.",
            bodyZh = "点击「语音」、选择示例目标或直接输入任务，点击「自动连线并运行」即可启动团队编排。",
        ),
        TutorialStepSpec(
            id = TutorialTargetId.BOTTOM_AUGMENT,
            titleEn = "Mode, SSH, Bot Style, Quota & Sound",
            titleZh = "模式、SSH、外观、额度与音效",
            bodyEn = "Use the floating bar below this window to switch Demo / Live SSH, configure SSH hosts, pick 25 3D bot styles, inspect 3D Quota capsules, toggle 3D Sound, or switch 中文 / EN.",
            bodyZh = "使用窗口下方的悬浮控制栏切换「演示 / 实时 SSH」、配置 SSH 主机、挑选 25 款 3D 机器人外观、查看 3D 额度胶囊、开关空间音效或切换「中文 / EN」。",
        ),
    )
}

internal data class TutorialCalloutPlacement(
    val cardLeftPx: Float,
    val cardTopPx: Float,
    val arrowStart: Offset,
    val arrowControl: Offset,
    val arrowEnd: Offset,
    val highlightRect: Rect?,
)

internal object SpatialTutorialLayout {
    /**
     * Computes a non-overlapping Cloud Crystal callout position and curved floating arrow from
     * the callout card to the target widget inside a container of [containerWidthPx] × [containerHeightPx].
     */
    fun computePlacement(
        targetId: TutorialTargetId,
        targetRect: Rect?,
        containerWidthPx: Float,
        containerHeightPx: Float,
        cardWidthPx: Float,
        cardHeightPx: Float,
        marginPx: Float,
        gapPx: Float,
    ): TutorialCalloutPlacement {
        val safeW = containerWidthPx.coerceAtLeast(cardWidthPx + marginPx * 2f)
        val safeH = containerHeightPx.coerceAtLeast(cardHeightPx + marginPx * 2f)

        fun clampX(x: Float): Float = x.coerceIn(marginPx, (safeW - cardWidthPx - marginPx).coerceAtLeast(marginPx))
        fun clampY(y: Float): Float = y.coerceIn(marginPx, (safeH - cardHeightPx - marginPx).coerceAtLeast(marginPx))

        if (targetId == TutorialTargetId.BOTTOM_AUGMENT) {
            val cardLeft = clampX((safeW - cardWidthPx) * 0.5f)
            val cardTop = clampY(safeH - cardHeightPx - marginPx - gapPx * 2.1f)
            val start = Offset(cardLeft + cardWidthPx * 0.5f, cardTop + cardHeightPx)
            val end = Offset(safeW * 0.5f, safeH - marginPx * 0.45f)
            val ctrl = Offset((start.x + end.x) * 0.5f + gapPx * 0.45f, (start.y + end.y) * 0.5f)
            return TutorialCalloutPlacement(cardLeft, cardTop, start, ctrl, end, highlightRect = null)
        }

        val fallbackRect = when (targetId) {
            TutorialTargetId.WORKSPACES -> Rect(marginPx, safeH * 0.14f, safeW * 0.20f, safeH * 0.84f)
            TutorialTargetId.ORBIT_STAGE -> Rect(safeW * 0.22f, safeH * 0.14f, safeW * 0.72f, safeH * 0.84f)
            TutorialTargetId.ROLE_ORBIT -> Rect(safeW * 0.74f, safeH * 0.14f, safeW - marginPx, safeH * 0.84f)
            TutorialTargetId.MISSION_BAR -> Rect(marginPx, safeH * 0.87f, safeW - marginPx, safeH - marginPx)
            TutorialTargetId.BOTTOM_AUGMENT -> Rect(safeW * 0.3f, safeH - 12f, safeW * 0.7f, safeH)
        }
        val rect = targetRect?.takeIf { it.width > 8f && it.height > 8f } ?: fallbackRect

        return when (targetId) {
            TutorialTargetId.WORKSPACES -> {
                val cardLeft = clampX(rect.right + gapPx * 2.15f)
                val cardTop = clampY(rect.center.y - cardHeightPx * 0.5f)
                val start = Offset(cardLeft, cardTop + cardHeightPx * 0.48f)
                val end = Offset(rect.right + 6f, rect.center.y)
                val ctrl = Offset((start.x + end.x) * 0.5f, minOf(start.y, end.y) - gapPx * 0.9f)
                TutorialCalloutPlacement(cardLeft, cardTop, start, ctrl, end, highlightRect = rect)
            }

            TutorialTargetId.ORBIT_STAGE -> {
                // Float near the top-right inside/beside the stage so the arrow points crisply into the 3D orbit center
                val cardLeft = clampX(rect.right - cardWidthPx - gapPx * 0.35f)
                val cardTop = clampY(rect.top + gapPx * 0.7f)
                val start = Offset(cardLeft + cardWidthPx * 0.28f, cardTop + cardHeightPx)
                val end = Offset(rect.center.x, rect.center.y + rect.height * 0.04f)
                val ctrl = Offset(start.x - gapPx * 0.6f, (start.y + end.y) * 0.5f + gapPx * 0.35f)
                TutorialCalloutPlacement(cardLeft, cardTop, start, ctrl, end, highlightRect = rect)
            }

            TutorialTargetId.ROLE_ORBIT -> {
                val cardLeft = clampX(rect.left - cardWidthPx - gapPx * 2.15f)
                val cardTop = clampY(rect.center.y - cardHeightPx * 0.5f)
                val start = Offset(cardLeft + cardWidthPx, cardTop + cardHeightPx * 0.48f)
                val end = Offset(rect.left - 6f, rect.center.y)
                val ctrl = Offset((start.x + end.x) * 0.5f, minOf(start.y, end.y) - gapPx * 0.9f)
                TutorialCalloutPlacement(cardLeft, cardTop, start, ctrl, end, highlightRect = rect)
            }

            TutorialTargetId.MISSION_BAR -> {
                val cardLeft = clampX(rect.center.x - cardWidthPx * 0.5f)
                val cardTop = clampY(rect.top - cardHeightPx - gapPx * 1.55f)
                val start = Offset(cardLeft + cardWidthPx * 0.5f, cardTop + cardHeightPx)
                val end = Offset(rect.center.x, rect.top - 6f)
                val ctrl = Offset(start.x + gapPx * 0.65f, (start.y + end.y) * 0.5f)
                TutorialCalloutPlacement(cardLeft, cardTop, start, ctrl, end, highlightRect = rect)
            }

            TutorialTargetId.BOTTOM_AUGMENT -> {
                val cardLeft = clampX((safeW - cardWidthPx) * 0.5f)
                val cardTop = clampY(safeH - cardHeightPx - marginPx - gapPx * 2.1f)
                val start = Offset(cardLeft + cardWidthPx * 0.5f, cardTop + cardHeightPx)
                val end = Offset(safeW * 0.5f, safeH - marginPx * 0.45f)
                val ctrl = Offset((start.x + end.x) * 0.5f + gapPx * 0.45f, (start.y + end.y) * 0.5f)
                TutorialCalloutPlacement(cardLeft, cardTop, start, ctrl, end, highlightRect = null)
            }
        }
    }
}

/**
 * Interactive PICO OS 6.3 Cloud Crystal floating tutorial overlay with target highlight rings,
 * animated curved directional arrows, and bilingual EN / 中文 guidance cards.
 */
@Composable
fun SpatialTutorialOverlay(
    stepIndex: Int,
    targetBounds: Map<TutorialTargetId, Rect>,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onDismiss: () -> Unit,
) {
    val lang = currentAppLanguage()
    val steps = SpatialTutorialCatalog.steps
    val safeIdx = stepIndex.coerceIn(0, steps.lastIndex)
    val step = steps[safeIdx]
    val isFirst = safeIdx == 0
    val isLast = safeIdx == steps.lastIndex

    val infiniteTransition = rememberInfiniteTransition(label = "tutorial_float")
    val floatBobDp by infiniteTransition.animateFloat(
        initialValue = -4f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "tutorial_bob",
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "tutorial_pulse",
    )

    val density = LocalDensity.current
    val scrimInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x280F172A))
            .clickable(
                interactionSource = scrimInteraction,
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        val containerW = with(density) { maxWidth.toPx() }
        val containerH = with(density) { maxHeight.toPx() }
        val cardWidthDp = 360.dp
        val cardWidthPx = with(density) { cardWidthDp.toPx() }
        val cardEstHeightPx = with(density) { 188.dp.toPx() }
        val marginPx = with(density) { 20.dp.toPx() }
        val gapPx = with(density) { 28.dp.toPx() }
        val bobPx = with(density) { floatBobDp.dp.toPx() }

        val placement = remember(step.id, targetBounds[step.id], containerW, containerH) {
            SpatialTutorialLayout.computePlacement(
                targetId = step.id,
                targetRect = targetBounds[step.id],
                containerWidthPx = containerW,
                containerHeightPx = containerH,
                cardWidthPx = cardWidthPx,
                cardHeightPx = cardEstHeightPx,
                marginPx = marginPx,
                gapPx = gapPx,
            )
        }

        val accent = SpatialPalette.Accent

        // Floating target highlight ring + curved directional PICO blue arrow
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .spatialOffset(z = (SpatialWindowSpacing.MODAL_LIFT_Z_DP - 4f).dp),
        ) {
            val highlight = placement.highlightRect
            if (highlight != null) {
                val pad = 5.dp.toPx()
                val topLeft = Offset(highlight.left - pad, highlight.top - pad)
                val size = Size(highlight.width + pad * 2f, highlight.height + pad * 2f)
                val cr = CornerRadius(22.dp.toPx(), 22.dp.toPx())
                drawRoundRect(
                    color = accent.copy(alpha = 0.10f * pulseAlpha),
                    topLeft = topLeft,
                    size = size,
                    cornerRadius = cr,
                )
                drawRoundRect(
                    color = accent.copy(alpha = 0.88f * pulseAlpha),
                    topLeft = topLeft,
                    size = size,
                    cornerRadius = cr,
                    style = Stroke(width = 2.4.dp.toPx()),
                )
            }

            // Curved Bezier shaft gently floating with the card
            val p0 = placement.arrowStart + Offset(0f, bobPx)
            val p1 = placement.arrowControl + Offset(0f, bobPx * 0.5f)
            val p2 = placement.arrowEnd

            val shaftPath = Path().apply {
                moveTo(p0.x, p0.y)
                quadraticTo(p1.x, p1.y, p2.x, p2.y)
            }

            // Soft white halo behind arrow for crisp legibility on Cloud Crystal glass
            drawPath(
                path = shaftPath,
                color = Color(0xCCFFFFFF),
                style = Stroke(
                    width = 6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            drawPath(
                path = shaftPath,
                color = accent,
                style = Stroke(
                    width = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )

            // Crisp arrowhead tangent to quadratic Bezier endpoint (tangent = p2 - p1)
            val angle = atan2((p2.y - p1.y).toDouble(), (p2.x - p1.x).toDouble())
            val headLen = 13.dp.toPx()
            val spread = 0.48
            val tipLeft = Offset(
                x = p2.x - (headLen * cos(angle - spread)).toFloat(),
                y = p2.y - (headLen * sin(angle - spread)).toFloat(),
            )
            val tipRight = Offset(
                x = p2.x - (headLen * cos(angle + spread)).toFloat(),
                y = p2.y - (headLen * sin(angle + spread)).toFloat(),
            )
            val headPath = Path().apply {
                moveTo(p2.x, p2.y)
                lineTo(tipLeft.x, tipLeft.y)
                lineTo(tipRight.x, tipRight.y)
                close()
            }
            drawPath(path = headPath, color = accent)

            // Glowing anchor pulse dot right at the arrow target tip
            drawCircle(
                color = accent.copy(alpha = 0.24f * pulseAlpha),
                radius = 10.dp.toPx(),
                center = p2,
            )
            drawCircle(
                color = accent,
                radius = 4.dp.toPx(),
                center = p2,
            )
        }

        // Floating Cloud Crystal Callout Card (+48.dp Z)
        Column(
            modifier = Modifier
                .offset {
                    IntOffset(
                        x = placement.cardLeftPx.roundToInt(),
                        y = (placement.cardTopPx + bobPx).roundToInt(),
                    )
                }
                .spatialOffset(z = SpatialWindowSpacing.MODAL_LIFT_Z_DP.dp)
                .width(cardWidthDp)
                .crystalSurface(
                    cornerRadius = 22.dp,
                    fill = SpatialPalette.PanelBg,
                    borderColor = SpatialPalette.Accent.copy(alpha = 0.55f),
                    borderWidth = 1.25.dp,
                )
                .clickable(
                    interactionSource = cardInteraction,
                    indication = null,
                    onClick = {},
                )
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${safeIdx + 1} / ${steps.size}",
                        color = SpatialPalette.Accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(SpatialPalette.Accent.copy(alpha = 0.12f))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                    Text(
                        text = step.title(lang),
                        color = SpatialPalette.TextPrimary,
                        style = PicoTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                CrystalEyeCloseButton(
                    onClick = onDismiss,
                    hoverKey = "tutorial_close",
                )
            }

            Text(
                text = step.body(lang),
                color = SpatialPalette.TextSecondary,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
            )

            HorizontalDivider(color = SpatialPalette.DividerColor)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Step progress dots
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    steps.forEachIndexed { idx, _ ->
                        Box(
                            modifier = Modifier
                                .size(if (idx == safeIdx) 8.dp else 6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (idx == safeIdx) SpatialPalette.Accent
                                    else SpatialPalette.TextMuted.copy(alpha = 0.45f)
                                )
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (!isFirst) {
                        CrystalEyeButton(
                            label = tr(lang, "Prev", "上一步"),
                            contentColor = SpatialPalette.TextSecondary,
                            fontSize = 12.sp,
                            height = 30.dp,
                            horizontalPadding = 10.dp,
                            onClick = onPrev,
                            hoverKey = "tutorial_prev",
                        )
                        CrystalBarDivider()
                    } else {
                        CrystalEyeButton(
                            label = tr(lang, "Skip", "跳过"),
                            contentColor = SpatialPalette.TextMuted,
                            fontSize = 12.sp,
                            height = 30.dp,
                            horizontalPadding = 10.dp,
                            onClick = onDismiss,
                            hoverKey = "tutorial_skip",
                        )
                        CrystalBarDivider()
                    }
                    CrystalEyeButton(
                        label = if (isLast) tr(lang, "Done", "完成") else tr(lang, "Next →", "下一步 →"),
                        contentColor = SpatialPalette.Accent,
                        fontSize = 12.sp,
                        height = 30.dp,
                        horizontalPadding = 12.dp,
                        onClick = if (isLast) onDismiss else onNext,
                        hoverKey = "tutorial_next",
                    )
                }
            }
        }
    }
}
