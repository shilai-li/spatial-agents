package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.spatialagents.app.backend.AccountQuotaController
import com.spatialagents.app.backend.AccountQuotaState
import com.spatialagents.app.backend.AgentRuntimeOption
import com.spatialagents.app.backend.BackendMode
import com.spatialagents.app.backend.LowQuotaPolicy
import com.spatialagents.app.backend.ProviderAccountQuota
import com.spatialagents.app.backend.QuotaHealth
import com.spatialagents.app.backend.SwitchableAgentBackend
import com.spatialagents.app.spatial.NeuralChoreographyController
import com.spatialagents.app.spatial.SwarmOrbitStateController

/**
 * Semantic daylight color mapping for [QuotaHealth] (Emerald / Amber / Crimson).
 */
@Composable
fun quotaHealthColor(health: QuotaHealth): Color = when (health) {
    QuotaHealth.HEALTHY -> SpatialPalette.StatusRunning
    QuotaHealth.WARNING -> SpatialPalette.StatusApproval
    QuotaHealth.CRITICAL, QuotaHealth.EXHAUSTED -> SpatialPalette.StatusError
}

/**
 * Dedicated PICO OS 6.3 Planar `WindowContainer` screen (`account_quota`, `520×540 dp`, right side)
 * styled after calm native PICO Settings: 4 single-column provider rows each embedding one smooth
 * rounded 3D frosted-glass capsule flush inside the row, plus a compact guardrail footer.
 *
 * Keeps the root transparent (`SpatialPalette.WindowOverlayBg`, ZERO `Modifier.backgroundMaterial`)
 * so PICO's native `enableMaterialBackground = true` frosted glass refracts cleanly behind both
 * the embedded 3D glass capsules and all 2D controls.
 */
@Composable
fun AccountQuotaScreen(
    backend: SwitchableAgentBackend,
    onCloseWindow: () -> Unit,
) {
    val lang = currentAppLanguage()
    val quotaState by AccountQuotaController.state.collectAsState()
    val connectionState by backend.connectionState.collectAsState()
    val isDemoMode = connectionState.mode == BackendMode.DEMO
    val reserveOptions = listOf(10, 15, 20)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SpatialPalette.WindowOverlayBg)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Compact PICO Settings-style Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = tr(lang, "Account Quota", "账号额度"),
                    color = SpatialPalette.TextPrimary,
                    style = PicoTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = tr(lang, "Remaining CLI capacity & guardrails", "CLI 剩余额度与保护策略"),
                    color = SpatialPalette.TextSecondary,
                    fontSize = 12.sp,
                )
            }
            CrystalEyeButton(
                label = tr(lang, "Done", "完成"),
                contentColor = SpatialPalette.Accent,
                fontSize = 13.sp,
                onClick = onCloseWindow,
                hoverKey = "quota_window_done",
            )
        }

        // 4 clean single-column provider rows with flush embedded 3D glass capsules
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (runtime in AgentRuntimeOption.entries) {
                val quota = quotaState.quotaFor(runtime)
                val health = quotaState.healthFor(runtime)
                val healthColor = quotaHealthColor(health)
                val isLowOrEmpty = quota.remainingPercent <= quotaState.reserveFloorPercent

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .crystalSurface(
                            cornerRadius = 18.dp,
                            fill = SpatialPalette.CardBg,
                            borderWidth = 0.75.dp,
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Left: Flush-embedded minimal 3D frosted-glass capsule gauge
                    QuotaCapsule3DView(
                        remainingPercent = quota.remainingPercent,
                        health = health,
                    )

                    // Middle: Provider name + bold % left + concise reset timer
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = runtime.label,
                                color = SpatialPalette.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                            Text(
                                text = tr(lang, "${quota.remainingPercent}% left", "剩余 ${quota.remainingPercent}%"),
                                color = healthColor,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                        val resetText = AppStrings.quotaResetLabel(lang, quota.resetLabel)
                        val statusLine = if (isLowOrEmpty) {
                            val tag = if (quota.remainingPercent <= 0) {
                                tr(lang, "Exhausted", "已耗尽")
                            } else {
                                tr(lang, "Below ${quotaState.reserveFloorPercent}% reserve", "低于 ${quotaState.reserveFloorPercent}% 预留线")
                            }
                            "$resetText · $tag"
                        } else {
                            resetText
                        }
                        Text(
                            text = statusLine,
                            color = if (isLowOrEmpty) healthColor else SpatialPalette.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Right: Minimal eye-focus-only adjustment controls
                    if (isDemoMode) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            CrystalEyeButton(
                                label = "-15%",
                                contentColor = SpatialPalette.TextSecondary,
                                fontSize = 11.sp,
                                height = 28.dp,
                                horizontalPadding = 8.dp,
                                onClick = { AccountQuotaController.adjustQuota(runtime, -15) },
                                hoverKey = "row_dec_${runtime.cliName}",
                            )
                            CrystalEyeButton(
                                label = "+15%",
                                contentColor = SpatialPalette.TextSecondary,
                                fontSize = 11.sp,
                                height = 28.dp,
                                horizontalPadding = 8.dp,
                                onClick = { AccountQuotaController.adjustQuota(runtime, 15) },
                                hoverKey = "row_inc_${runtime.cliName}",
                            )
                        }
                    }
                }
            }
        }

        // Conditional 1-tap fallback recovery strip (shown ONLY when Pause & Ask is active and a provider is at/below reserve)
        val lowRuntime = if (quotaState.policy == LowQuotaPolicy.PAUSE_AND_ASK) {
            AgentRuntimeOption.entries
                .filter { quotaState.quotaFor(it).remainingPercent <= quotaState.reserveFloorPercent }
                .minByOrNull { quotaState.quotaFor(it).remainingPercent }
        } else {
            null
        }
        val lowQuota = lowRuntime?.let { quotaState.quotaFor(it) }
        val fallback = lowRuntime?.let { quotaState.bestFallback(it) }
        if (lowRuntime != null && lowQuota != null && fallback != null) {
            val lowHealthColor = quotaHealthColor(quotaState.healthFor(lowRuntime))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .crystalSurface(
                        cornerRadius = 14.dp,
                        fill = SpatialPalette.HoverCapsuleBg,
                        borderColor = lowHealthColor.copy(alpha = 0.45f),
                        borderWidth = 0.85.dp,
                    )
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = tr(
                        lang,
                        "⚠ ${lowRuntime.label} paused · ${lowQuota.remainingPercent}%",
                        "⚠ ${lowRuntime.label} 已暂停 · ${lowQuota.remainingPercent}%",
                    ),
                    color = lowHealthColor,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                CrystalEyeButton(
                    label = tr(lang, "Switch → ${fallback.runtime.label}", "切换 → ${fallback.runtime.label}"),
                    contentColor = SpatialPalette.StatusRunning,
                    fontSize = 11.5.sp,
                    height = 28.dp,
                    horizontalPadding = 9.dp,
                    onClick = {
                        SwarmOrbitStateController.requestRuntimeMigration(
                            fromRuntime = lowRuntime,
                            toRuntime = fallback.runtime,
                        )
                        NeuralChoreographyController.triggerCelebration(
                            tr(
                                lang,
                                "Switched ${lowRuntime.label} → ${fallback.runtime.label}",
                                "已切换 ${lowRuntime.label} → ${fallback.runtime.label}",
                            )
                        )
                    },
                    hoverKey = "quota_recovery_switch_${lowRuntime.cliName}_${fallback.runtime.cliName}",
                )
            }
        }

        HorizontalDivider(color = SpatialPalette.DividerColor)

        // Compact Guardrail Footer (fits cleanly inside 520×540 dp with zero scrolling)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = tr(lang, "Reserve", "预留线"),
                    color = SpatialPalette.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (pct in reserveOptions) {
                        CrystalEyeButton(
                            label = "$pct%",
                            active = quotaState.reserveFloorPercent == pct,
                            fontSize = 12.sp,
                            height = 28.dp,
                            horizontalPadding = 10.dp,
                            onClick = { AccountQuotaController.setReserveFloor(pct) },
                            hoverKey = "screen_floor_$pct",
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = tr(lang, "When low", "低额度策略"),
                    color = SpatialPalette.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    for (policy in LowQuotaPolicy.entries) {
                        CrystalEyeButton(
                            label = AppStrings.policyLabel(lang, policy),
                            active = quotaState.policy == policy,
                            fontSize = 11.5.sp,
                            height = 28.dp,
                            horizontalPadding = 9.dp,
                            onClick = { AccountQuotaController.setPolicy(policy) },
                            hoverKey = "screen_policy_${policy.id}",
                        )
                    }
                }
            }

            if (isDemoMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = tr(lang, "Demo", "演示预设"),
                        color = SpatialPalette.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        CrystalEyeButton(
                            label = tr(lang, "Healthy", "健康"),
                            contentColor = SpatialPalette.StatusRunning,
                            fontSize = 11.5.sp,
                            height = 28.dp,
                            horizontalPadding = 9.dp,
                            onClick = { AccountQuotaController.applyHealthyPreset() },
                            hoverKey = "screen_demo_healthy",
                        )
                        CrystalBarDivider()
                        CrystalEyeButton(
                            label = "Claude 10%",
                            contentColor = SpatialPalette.StatusApproval,
                            fontSize = 11.5.sp,
                            height = 28.dp,
                            horizontalPadding = 9.dp,
                            onClick = { AccountQuotaController.applyClaudeLowPreset() },
                            hoverKey = "screen_demo_claude_low",
                        )
                        CrystalBarDivider()
                        CrystalEyeButton(
                            label = "Claude 0%",
                            contentColor = SpatialPalette.StatusError,
                            fontSize = 11.5.sp,
                            height = 28.dp,
                            horizontalPadding = 9.dp,
                            onClick = { AccountQuotaController.applyClaudeExhaustedPreset() },
                            hoverKey = "screen_demo_claude_zero",
                        )
                    }
                }
            }
        }
    }
}

/**
 * PICO OS 6.3 Cloud Crystal Day Theme modal for viewing account quota remaining across
 * all agent CLI runtimes, configuring reserve floor & low-quota policy guardrails, and
 * exercising Demo Mode quick-test scenarios.
 */
@Composable
fun AccountQuotaDialog(
    state: AccountQuotaState,
    isDemoMode: Boolean,
    onSelectReserveFloor: (Int) -> Unit,
    onSelectPolicy: (LowQuotaPolicy) -> Unit,
    onApplyHealthy: () -> Unit,
    onApplyClaudeLow: () -> Unit,
    onApplyClaudeExhausted: () -> Unit,
    onAdjustProvider: (AgentRuntimeOption, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val lang = currentAppLanguage()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SpatialPalette.ScrimBg)
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 620.dp, max = 760.dp)
                .heightIn(max = 640.dp)
                .crystalSurface(
                    cornerRadius = 26.dp,
                    fill = SpatialPalette.PanelBg,
                    borderWidth = 1.dp,
                )
                .clickable(enabled = false, onClick = {})
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = tr(lang, "Account Quota & Guardrails", "账号额度与保护策略"),
                        color = SpatialPalette.TextPrimary,
                        style = PicoTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = tr(
                            lang,
                            "Track remaining CLI capacity across providers and avoid mid-task stalls.",
                            "实时追踪各 CLI 供应商剩余额度，避免任务中途受限。",
                        ),
                        color = SpatialPalette.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
                CrystalEyeButton(
                    label = tr(lang, "Done", "完成"),
                    contentColor = SpatialPalette.Accent,
                    fontSize = 13.sp,
                    onClick = onDismiss,
                    hoverKey = "quota_dialog_done",
                )
            }

            HorizontalDivider(color = SpatialPalette.DividerColor)

            AccountQuotaBodyContent(
                state = state,
                isDemoMode = isDemoMode,
                onSelectReserveFloor = onSelectReserveFloor,
                onSelectPolicy = onSelectPolicy,
                onApplyHealthy = onApplyHealthy,
                onApplyClaudeLow = onApplyClaudeLow,
                onApplyClaudeExhausted = onApplyClaudeExhausted,
                onAdjustProvider = onAdjustProvider,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

@Composable
private fun AccountQuotaBodyContent(
    state: AccountQuotaState,
    isDemoMode: Boolean,
    onSelectReserveFloor: (Int) -> Unit,
    onSelectPolicy: (LowQuotaPolicy) -> Unit,
    onApplyHealthy: () -> Unit,
    onApplyClaudeLow: () -> Unit,
    onApplyClaudeExhausted: () -> Unit,
    onAdjustProvider: (AgentRuntimeOption, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lang = currentAppLanguage()
    val providerPairs = AgentRuntimeOption.entries.chunked(2)
    val reserveOptions = listOf(10, 15, 20)

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
                Text(
                    text = tr(lang, "PROVIDER ACCOUNTS", "供应商账号"),
                    color = SpatialPalette.TextMuted,
                    style = PicoTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                )

                // 2-column grid of all 4 provider cards
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (pair in providerPairs) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            for (runtime in pair) {
                                val quota = state.quotaFor(runtime)
                                val health = state.healthFor(runtime)
                                ProviderQuotaCard(
                                    quota = quota,
                                    health = health,
                                    showAdjustControls = isDemoMode,
                                    onAdjust = { delta -> onAdjustProvider(runtime, delta) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                HorizontalDivider(color = SpatialPalette.DividerColor)

                // Guardrails: Reserve Floor + Low-Quota Policy (eye-focus-only controls)
                Text(
                    text = tr(lang, "GUARDRAILS", "保护策略"),
                    color = SpatialPalette.TextMuted,
                    style = PicoTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = tr(lang, "Reserve Floor", "预留线"),
                            color = SpatialPalette.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                        for (pct in reserveOptions) {
                            CrystalEyeButton(
                                label = "$pct%",
                                active = state.reserveFloorPercent == pct,
                                fontSize = 12.sp,
                                height = 30.dp,
                                horizontalPadding = 10.dp,
                                onClick = { onSelectReserveFloor(pct) },
                                hoverKey = "quota_floor_$pct",
                            )
                        }
                    }

                    CrystalBarDivider()

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = tr(lang, "Policy", "策略"),
                            color = SpatialPalette.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                        for (policy in LowQuotaPolicy.entries) {
                            CrystalEyeButton(
                                label = AppStrings.policyLabel(lang, policy),
                                active = state.policy == policy,
                                fontSize = 12.sp,
                                height = 30.dp,
                                horizontalPadding = 10.dp,
                                onClick = { onSelectPolicy(policy) },
                                hoverKey = "quota_policy_${policy.id}",
                            )
                        }
                    }
                }

                Text(
                    text = when (state.policy) {
                        LowQuotaPolicy.PAUSE_AND_ASK -> tr(
                            lang,
                            "Pause & Ask: highlights low-quota slots at or below ${state.reserveFloorPercent}% and offers 1-tap fallback switching.",
                            "暂停并询问：当额度低于或等于 ${state.reserveFloorPercent}% 时高亮提示并提供一键切换。",
                        )
                        LowQuotaPolicy.WARN_ONLY -> tr(
                            lang,
                            "Warn Only: tints the header & 3D orbit amber/crimson without interrupting active slots.",
                            "仅提示：以琥珀/绯红色提示低额度，不中断当前运行槽位。",
                        )
                        LowQuotaPolicy.AUTO_FALLBACK -> tr(
                            lang,
                            "Auto-Fallback: automatically routes slots at or below ${state.reserveFloorPercent}% to the healthiest available runtime.",
                            "自动切换：当额度低于或等于 ${state.reserveFloorPercent}% 时自动切换至最健康的可用运行时。",
                        )
                    },
                    color = SpatialPalette.TextMuted,
                    fontSize = 11.sp,
                )

                // Demo quick-test scenarios
                if (isDemoMode) {
                    HorizontalDivider(color = SpatialPalette.DividerColor)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = tr(lang, "DEMO QUICK-TEST SCENARIOS", "演示快速预设"),
                            color = SpatialPalette.TextMuted,
                            style = PicoTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            CrystalEyeButton(
                                label = tr(lang, "Healthy", "健康"),
                                contentColor = SpatialPalette.StatusRunning,
                                fontSize = 12.sp,
                                height = 30.dp,
                                horizontalPadding = 10.dp,
                                onClick = onApplyHealthy,
                                hoverKey = "quota_demo_healthy",
                            )
                            CrystalBarDivider()
                            CrystalEyeButton(
                                label = tr(lang, "Claude Low 10%", "Claude 低 10%"),
                                contentColor = SpatialPalette.StatusApproval,
                                fontSize = 12.sp,
                                height = 30.dp,
                                horizontalPadding = 10.dp,
                                onClick = onApplyClaudeLow,
                                hoverKey = "quota_demo_claude_low",
                            )
                            CrystalBarDivider()
                            CrystalEyeButton(
                                label = "Claude 0%",
                                contentColor = SpatialPalette.StatusError,
                                fontSize = 12.sp,
                                height = 30.dp,
                                horizontalPadding = 10.dp,
                                onClick = onApplyClaudeExhausted,
                                hoverKey = "quota_demo_claude_zero",
                            )
                        }
                    }
                }
    }
}

@Composable
private fun ProviderQuotaCard(
    quota: ProviderAccountQuota,
    health: QuotaHealth,
    showAdjustControls: Boolean,
    onAdjust: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lang = currentAppLanguage()
    val healthColor = quotaHealthColor(health)
    val clampedFraction = (quota.remainingPercent.coerceIn(0, 100)) / 100f
    val healthTag = when (health) {
        QuotaHealth.HEALTHY -> null
        QuotaHealth.WARNING -> tr(lang, "Low", "偏低")
        QuotaHealth.CRITICAL -> tr(lang, "Critical", "紧缺")
        QuotaHealth.EXHAUSTED -> tr(lang, "Exhausted", "已耗尽")
    }

    Column(
        modifier = modifier
            .crystalSurface(
                cornerRadius = 18.dp,
                fill = SpatialPalette.CardBg,
                borderWidth = 0.75.dp,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        // Provider title + remaining %
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(healthColor)
                )
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = "${quota.providerName} (${quota.runtime.label})",
                        color = SpatialPalette.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = quota.planLabel,
                        color = SpatialPalette.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${quota.remainingPercent}%",
                    color = healthColor,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (healthTag != null) {
                    Text(
                        text = healthTag,
                        color = healthColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // Hairline 4.dp progress bar (Emerald / Amber / Crimson)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x1A1C1E21))
        ) {
            if (clampedFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(clampedFraction)
                        .clip(RoundedCornerShape(999.dp))
                        .background(healthColor)
                )
            }
        }

        // Primary & secondary window timers + optional Demo adjustment triggers
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "${AppStrings.quotaWindowLabel(lang, quota.primaryWindowLabel)} · ${AppStrings.quotaResetLabel(lang, quota.resetLabel)}",
                    color = SpatialPalette.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val secondaryText = buildString {
                    if (quota.secondaryWindowLabel != null && quota.secondaryRemainingPercent != null) {
                        append("${AppStrings.quotaWindowLabel(lang, quota.secondaryWindowLabel)} ${quota.secondaryRemainingPercent}%")
                    }
                    if (!quota.creditSummary.isNullOrBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(quota.creditSummary)
                    }
                }
                if (secondaryText.isNotEmpty()) {
                    Text(
                        text = secondaryText,
                        color = SpatialPalette.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (showAdjustControls) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    CrystalEyeButton(
                        label = "-15%",
                        contentColor = SpatialPalette.TextSecondary,
                        fontSize = 11.sp,
                        height = 26.dp,
                        horizontalPadding = 7.dp,
                        onClick = { onAdjust(-15) },
                        hoverKey = "quota_dec_${quota.runtime.cliName}",
                    )
                    CrystalEyeButton(
                        label = "+15%",
                        contentColor = SpatialPalette.TextSecondary,
                        fontSize = 11.sp,
                        height = 26.dp,
                        horizontalPadding = 7.dp,
                        onClick = { onAdjust(15) },
                        hoverKey = "quota_inc_${quota.runtime.cliName}",
                    )
                }
            }
        }
    }
}
