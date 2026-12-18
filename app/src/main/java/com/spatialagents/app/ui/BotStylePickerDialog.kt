package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import com.pico.spatial.ui.foundation.layout.offset
import com.spatialagents.app.spatial.BotStyleOption
import com.spatialagents.app.spatial.CoreSculptureOption
import com.spatialagents.app.spatial.SpatialWindowSpacing

/**
 * Cloud Crystal Day modal studio with eye-focus-only capsule rows letting users switch live
 * between Swarm Blobs (Mix), Cute Dot, all 25 individual squishy 3D bot models,
 * the abstract Workspace Core sculpture, and ambient abstract 3D layers.
 */
@Composable
fun BotStylePickerDialog(
    selectedStyle: BotStyleOption,
    selectedCoreSculpture: CoreSculptureOption = CoreSculptureOption.AUTO_WORKSPACE,
    showThoughtShards: Boolean = true,
    showRoleHalos: Boolean = true,
    showRippleBase: Boolean = true,
    onSelect: (BotStyleOption) -> Unit,
    onSelectCoreSculpture: (CoreSculptureOption) -> Unit = {},
    onToggleThoughtShards: () -> Unit = {},
    onToggleRoleHalos: () -> Unit = {},
    onToggleRippleBase: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val lang = currentAppLanguage()
    val featured = listOf(BotStyleOption.SWARM_BLOBS, BotStyleOption.CUTE_DOT)
    val blobPairs = BotStyleOption.ALL_BLOB_STYLES.chunked(2)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SpatialPalette.ScrimBg)
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .offset(z = SpatialWindowSpacing.MODAL_LIFT_Z_DP.dp)
                .widthIn(min = 580.dp, max = 720.dp)
                .heightIn(max = 620.dp)
                .crystalSurface(
                    cornerRadius = 26.dp,
                    fill = SpatialPalette.PanelBg,
                    borderWidth = 1.dp,
                )
                .clickable(enabled = false, onClick = {})
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = tr(lang, "3D Bot & Sculpture Studio", "3D 机器人外观工坊"),
                        color = SpatialPalette.TextPrimary,
                        style = PicoTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = tr(
                            lang,
                            "Applies live to the 3D Hub Orbit, Desk Orbit, and MR Room Mode.",
                            "实时应用于主窗口 3D 轨道、桌面轨道与 MR 房间模式。",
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
                    hoverKey = "bot_picker_done",
                )
            }

            HorizontalDivider(color = SpatialPalette.DividerColor)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (opt in featured) {
                    BotStyleOptionRow(
                        option = opt,
                        selected = opt == selectedStyle,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelect(opt) },
                    )
                }
            }

            // Abstract Workspace Core Sculpture & Ambient Layers (eye-focus-only capsules)
            Text(
                text = tr(lang, "ABSTRACT WORKSPACE CORE & LAYERS", "抽象工作空间核心与特效层"),
                color = SpatialPalette.TextMuted,
                style = PicoTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (coreOpt in CoreSculptureOption.entries) {
                    CrystalEyeButton(
                        label = coreOpt.shortLabel,
                        active = coreOpt == selectedCoreSculpture,
                        fontSize = 11.sp,
                        height = 30.dp,
                        horizontalPadding = 10.dp,
                        onClick = { onSelectCoreSculpture(coreOpt) },
                        hoverKey = "core_opt_${coreOpt.id}",
                    )
                }
                CrystalBarDivider()
                CrystalEyeButton(
                    label = tr(lang, "✦ Shards", "✦ 思维碎片"),
                    active = showThoughtShards,
                    contentColor = if (showThoughtShards) SpatialPalette.Accent else SpatialPalette.TextMuted,
                    fontSize = 11.sp,
                    height = 30.dp,
                    horizontalPadding = 9.dp,
                    onClick = onToggleThoughtShards,
                    hoverKey = "layer_shards",
                )
                CrystalEyeButton(
                    label = tr(lang, "✦ Halos", "✦ 角色光环"),
                    active = showRoleHalos,
                    contentColor = if (showRoleHalos) SpatialPalette.Accent else SpatialPalette.TextMuted,
                    fontSize = 11.sp,
                    height = 30.dp,
                    horizontalPadding = 9.dp,
                    onClick = onToggleRoleHalos,
                    hoverKey = "layer_halos",
                )
                CrystalEyeButton(
                    label = tr(lang, "✦ Base", "✦ 涟漪底座"),
                    active = showRippleBase,
                    contentColor = if (showRippleBase) SpatialPalette.Accent else SpatialPalette.TextMuted,
                    fontSize = 11.sp,
                    height = 30.dp,
                    horizontalPadding = 9.dp,
                    onClick = onToggleRippleBase,
                    hoverKey = "layer_base",
                )
            }

            HorizontalDivider(color = SpatialPalette.DividerColor)

            Text(
                text = tr(lang, "25 SQUISHY 3D BOT STYLES", "25 款 Q 弹 3D 机器人造型"),
                color = SpatialPalette.TextMuted,
                style = PicoTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )

            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(blobPairs) { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (opt in pair) {
                            BotStyleOptionRow(
                                option = opt,
                                selected = opt == selectedStyle,
                                modifier = Modifier.weight(1f),
                                onClick = { onSelect(opt) },
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BotStyleOptionRow(
    option: BotStyleOption,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val lang = currentAppLanguage()
    val swatch = Color(option.accentHex)
    CrystalEyeItemContainer(
        selected = selected,
        showSelectedCapsule = true,
        cornerRadius = 18.dp,
        hoverKey = "bot_opt_${option.id}",
        modifier = modifier,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(swatch)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = AppStrings.botLabel(lang, option),
                    color = if (selected) SpatialPalette.Accent else SpatialPalette.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = AppStrings.botSubtitle(lang, option),
                    color = SpatialPalette.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Text(
                    text = tr(lang, "Active", "已选"),
                    color = SpatialPalette.Accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
