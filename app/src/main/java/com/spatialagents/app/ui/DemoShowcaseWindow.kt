package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.geometry.DpOffset3D
import com.pico.spatial.ui.foundation.geometry.NormalizedPoint3D
import com.pico.spatial.ui.foundation.geometry.Rotation3D
import com.pico.spatial.ui.foundation.geometry.RotationAxis3D
import com.pico.spatial.ui.foundation.window.Augment
import com.pico.spatial.ui.foundation.window.AugmentContentAlignment
import com.pico.spatial.ui.foundation.window.WindowSizeBehaviors
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DemoShowcaseAction {
    TOGGLE_GUIDED_TOUR,
    RUN_STORY,
    LIVE_COLLAB,
    TRIGGER_APPROVAL,
    TRIGGER_ERROR,
    LOW_QUOTA,
    CYCLE_MISSION_IDEA,
    RESET_DEMO,
}

data class DemoShowcaseStatus(
    val isTourRunning: Boolean = false,
    val isStoryRunning: Boolean = false,
    val activeCaption: String? = null,
)

/**
 * Shared action bus for the Left-Attached Demo Showcase Augment.
 */
object DemoShowcaseController {
    private val _actions = MutableSharedFlow<DemoShowcaseAction>(extraBufferCapacity = 8)
    val actions: SharedFlow<DemoShowcaseAction> = _actions.asSharedFlow()

    private val _status = MutableStateFlow(DemoShowcaseStatus())
    val status: StateFlow<DemoShowcaseStatus> = _status.asStateFlow()

    fun dispatch(action: DemoShowcaseAction) {
        _actions.tryEmit(action)
    }

    fun updateStatus(
        isTourRunning: Boolean = _status.value.isTourRunning,
        isStoryRunning: Boolean = _status.value.isStoryRunning,
        activeCaption: String? = _status.value.activeCaption,
    ) {
        _status.value = DemoShowcaseStatus(
            isTourRunning = isTourRunning,
            isStoryRunning = isStoryRunning,
            activeCaption = activeCaption,
        )
    }
}

private data class DemoMenuItem(
    val action: DemoShowcaseAction,
    val icon: String,
    val accent: Color,
    val titleEn: String,
    val titleZh: String,
    val descEn: String,
    val descZh: String,
)

/**
 * Left-side Cloud Crystal `Augment` physically attached to the left edge of the main Hub window
 * (`NormalizedPoint3D.LeftFront` + `AugmentContentAlignment.CenterRight` + `(-24).dp` X offset).
 * Because it is a compositor-level `Augment`, it moves and rotates 1:1 with the main Hub window
 * whenever the user repositions the Hub anywhere in 3D space.
 */
@Composable
fun DemoShowcaseAugment(
    onAction: (DemoShowcaseAction) -> Unit,
    onClose: () -> Unit,
    contentAlpha: Float = 1f,
    language: AppLanguage = currentAppLanguage(),
) {
    val demoStatus by DemoShowcaseController.status.collectAsState()

    Augment(
        anchor = NormalizedPoint3D.LeftFront,
        alignment = AugmentContentAlignment.CenterRight,
        offset = DpOffset3D((-24).dp, 0.dp, 8.dp),
        rotation3D = Rotation3D(
            degree = 16f,
            axis = RotationAxis3D.Y,
            pivot = NormalizedPoint3D.Right,
        ),
        cornerRadius = 32.dp,
        enableMaterialBackground = true,
        focusable = false,
        windowSizeBehaviors = WindowSizeBehaviors.Adaptive,
    ) {
        PicoTheme {
            val items = listOf(
                DemoMenuItem(
                    action = DemoShowcaseAction.TOGGLE_GUIDED_TOUR,
                    icon = if (demoStatus.isTourRunning) "■" else "▶",
                    accent = if (demoStatus.isTourRunning) SpatialPalette.StatusError else SpatialPalette.Accent,
                    titleEn = if (demoStatus.isTourRunning) "Stop Guided Tour" else "Guided Showcase Tour",
                    titleZh = if (demoStatus.isTourRunning) "停止全景演示" else "全景引导演示",
                    descEn = "Auto-walkthrough of orbit, approval, 3D quota & desk mode",
                    descZh = "自动串联演示蜂群、审批、3D 额度与桌面悬浮模式",
                ),
                DemoMenuItem(
                    action = DemoShowcaseAction.RUN_STORY,
                    icon = "▶",
                    accent = SpatialPalette.StatusRunning,
                    titleEn = if (demoStatus.isStoryRunning) "Story Running…" else "Collaboration Story",
                    titleZh = if (demoStatus.isStoryRunning) "协作演绎中…" else "协作故事演绎",
                    descEn = "Watch Orchestrator grow wires & hand off tasks peer-to-peer",
                    descZh = "观看调度核心建立神经连线与机器人点对点协作交接",
                ),
                DemoMenuItem(
                    action = DemoShowcaseAction.LIVE_COLLAB,
                    icon = "⚡",
                    accent = SpatialPalette.StatusRunning,
                    titleEn = "Live 4-Bot Collab",
                    titleZh = "4 机器人协同",
                    descEn = "Dispatch a shared mission with real green message pips",
                    descZh = "向 4 个专职机器人分发任务并触发真实绿色消息流",
                ),
                DemoMenuItem(
                    action = DemoShowcaseAction.TRIGGER_APPROVAL,
                    icon = "⚠",
                    accent = SpatialPalette.StatusApproval,
                    titleEn = "Approval Gate (+Z)",
                    titleZh = "审批拦截突出",
                    descEn = "Step a bot forward in +Z for Approve celebration shockwave",
                    descZh = "触发高风险操作门控，机器人向前突出等待审批",
                ),
                DemoMenuItem(
                    action = DemoShowcaseAction.TRIGGER_ERROR,
                    icon = "✕",
                    accent = SpatialPalette.StatusError,
                    titleEn = "Error & Retry",
                    titleZh = "故障与自愈",
                    descEn = "Trigger coral error wire & stack trace to test Retry recovery",
                    descZh = "模拟超时故障与错误堆栈，体验一键重试恢复",
                ),
                DemoMenuItem(
                    action = DemoShowcaseAction.LOW_QUOTA,
                    icon = "◔",
                    accent = SpatialPalette.Accent,
                    titleEn = "Low Quota (3D)",
                    titleZh = "3D 额度告警",
                    descEn = "Open 3D glass-capsule Quota window (Claude 0%) & fallback",
                    descZh = "打开 3D 玻璃胶囊额度窗口（Claude 0%）体验切换备用模型",
                ),
                DemoMenuItem(
                    action = DemoShowcaseAction.CYCLE_MISSION_IDEA,
                    icon = "✦",
                    accent = SpatialPalette.Accent,
                    titleEn = "Cycle Mission Idea",
                    titleZh = "切换任务灵感",
                    descEn = "Rotate curated EN / 中文 prompts in the Mission bar",
                    descZh = "轮换底部协同任务栏中的精选双语示范指令",
                ),
                DemoMenuItem(
                    action = DemoShowcaseAction.RESET_DEMO,
                    icon = "↻",
                    accent = SpatialPalette.TextSecondary,
                    titleEn = "Reset Demo",
                    titleZh = "重置演示",
                    descEn = "Restore healthy quotas and the initial 4-agent demo swarm",
                    descZh = "恢复健康额度与初始 4 代理演示状态",
                ),
            )

            // Keep root background Color.Transparent so native PICO OS 6.3 Cloud Crystal frosted glass refracts cleanly
            Column(
                modifier = Modifier
                    .width(296.dp)
                    .height(620.dp)
                    .graphicsLayer { alpha = contentAlpha }
                    .background(Color.Transparent)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(SpatialPalette.StatusRunning),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = tr(language, "Demo Showcase", "演示控制台"),
                                color = SpatialPalette.TextPrimary,
                                style = PicoTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = tr(language, "Offline interactive presets", "离线交互场景列表"),
                                color = SpatialPalette.TextMuted,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    CrystalEyeButton(
                        label = tr(language, "Close", "关闭"),
                        contentColor = SpatialPalette.StatusError,
                        fontSize = 12.sp,
                        height = 30.dp,
                        horizontalPadding = 10.dp,
                        onClick = onClose,
                        hoverKey = "demo_aug_close",
                    )
                }

                HorizontalDivider(color = SpatialPalette.DividerColor)

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                ) {
                    items(items.size, key = { items[it].action.name }) { idx ->
                        val item = items[idx]
                        val isSelected =
                            (item.action == DemoShowcaseAction.TOGGLE_GUIDED_TOUR && demoStatus.isTourRunning) ||
                                (item.action == DemoShowcaseAction.RUN_STORY && demoStatus.isStoryRunning)
                        CrystalEyeItemContainer(
                            selected = isSelected,
                            showSelectedCapsule = true,
                            cornerRadius = 16.dp,
                            hoverKey = "demo_aug_${item.action.name}",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onAction(item.action) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 11.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = item.icon,
                                    color = item.accent,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = tr(language, item.titleEn, item.titleZh),
                                        color = if (isSelected) item.accent else SpatialPalette.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = tr(language, item.descEn, item.descZh),
                                        color = SpatialPalette.TextSecondary,
                                        fontSize = 10.5.sp,
                                        lineHeight = 14.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
