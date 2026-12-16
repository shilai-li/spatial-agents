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
import com.spatialagents.app.backend.AccountQuotaState
import com.spatialagents.app.backend.AgentRuntimeOption
import com.spatialagents.app.backend.LowQuotaPolicy
import com.spatialagents.app.backend.ProviderAccountQuota
import com.spatialagents.app.backend.QuotaHealth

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
    val providerPairs = AgentRuntimeOption.entries.chunked(2)
    val reserveOptions = listOf(10, 15, 20)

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
                        text = "Account Quota & Guardrails",
                        color = SpatialPalette.TextPrimary,
                        style = PicoTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Track remaining CLI capacity across providers and avoid mid-task stalls.",
                        color = SpatialPalette.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
                CrystalEyeButton(
                    label = "Done",
                    contentColor = SpatialPalette.Accent,
                    fontSize = 13.sp,
                    onClick = onDismiss,
                    hoverKey = "quota_dialog_done",
                )
            }

            HorizontalDivider(color = SpatialPalette.DividerColor)

            // Body
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "PROVIDER ACCOUNTS",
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
                    text = "GUARDRAILS",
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
                            text = "Reserve Floor",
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
                            text = "Policy",
                            color = SpatialPalette.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                        for (policy in LowQuotaPolicy.entries) {
                            CrystalEyeButton(
                                label = policy.label,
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
                        LowQuotaPolicy.PAUSE_AND_ASK ->
                            "Pause & Ask: highlights low-quota slots at or below ${state.reserveFloorPercent}% and offers 1-tap fallback switching."
                        LowQuotaPolicy.WARN_ONLY ->
                            "Warn Only: tints the header & 3D orbit amber/crimson without interrupting active slots."
                        LowQuotaPolicy.AUTO_FALLBACK ->
                            "Auto-Fallback: automatically routes slots at or below ${state.reserveFloorPercent}% to the healthiest available runtime."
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
                            text = "DEMO QUICK-TEST SCENARIOS",
                            color = SpatialPalette.TextMuted,
                            style = PicoTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            CrystalEyeButton(
                                label = "Healthy",
                                contentColor = SpatialPalette.StatusRunning,
                                fontSize = 12.sp,
                                height = 30.dp,
                                horizontalPadding = 10.dp,
                                onClick = onApplyHealthy,
                                hoverKey = "quota_demo_healthy",
                            )
                            CrystalBarDivider()
                            CrystalEyeButton(
                                label = "Claude Low 10%",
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
    val healthColor = quotaHealthColor(health)
    val clampedFraction = (quota.remainingPercent.coerceIn(0, 100)) / 100f
    val healthTag = when (health) {
        QuotaHealth.HEALTHY -> null
        QuotaHealth.WARNING -> "Low"
        QuotaHealth.CRITICAL -> "Critical"
        QuotaHealth.EXHAUSTED -> "Exhausted"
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
                    text = "${quota.primaryWindowLabel} · ${quota.resetLabel}",
                    color = SpatialPalette.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val secondaryText = buildString {
                    if (quota.secondaryWindowLabel != null && quota.secondaryRemainingPercent != null) {
                        append("${quota.secondaryWindowLabel} ${quota.secondaryRemainingPercent}%")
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
