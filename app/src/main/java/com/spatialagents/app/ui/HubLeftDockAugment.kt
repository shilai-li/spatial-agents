package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import com.spatialagents.app.backend.ProjectWorkspaceGroup

data class LeftDockPlacement(
    val offsetXDp: Int = LEFT_DOCK_GAP_DP,
    val offsetZDp: Int = LEFT_DOCK_BASE_Z_DP,
    /** Positive Y-axis yaw (degrees) angling the left panel inward toward the user. */
    val yawDegrees: Float = LEFT_INNER_YAW_DEG,
) {
    companion object {
        const val LEFT_DOCK_GAP_DP = -22
        const val LEFT_DOCK_BASE_Z_DP = 8
        const val LEFT_INNER_YAW_DEG = 14f
        const val LEFT_RAIL_WIDTH_DP = 176
        const val LEFT_RAIL_HEIGHT_DP = 684
    }
}

/**
 * Curved `+14°` left peripheral Cloud Crystal `Augment` attached rigidly to the main Agent Graph
 * window (`NormalizedPoint3D.LeftFront` + `AugmentContentAlignment.CenterRight`).
 *
 * Strictly focused on **Workspaces only** — calm, uncluttered PICO OS 6.3 Settings-style sidebar.
 */
@Composable
fun HubLeftDockAugment(
    workspaceGroups: List<ProjectWorkspaceGroup>,
    activeWorkspacePath: String,
    contentAlpha: Float = 1f,
    onSelectWorkspace: (String) -> Unit,
    onLongPressWorkspace: (ProjectWorkspaceGroup) -> Unit,
    onAddWorkspace: () -> Unit,
) {
    val lang = currentAppLanguage()
    val placement = LeftDockPlacement()

    Augment(
        anchor = NormalizedPoint3D.LeftFront,
        alignment = AugmentContentAlignment.CenterRight,
        offset = DpOffset3D(placement.offsetXDp.dp, 0.dp, placement.offsetZDp.dp),
        rotation3D = Rotation3D(
            degree = placement.yawDegrees,
            axis = RotationAxis3D.Y,
            pivot = NormalizedPoint3D.Right,
        ),
        cornerRadius = 32.dp,
        enableMaterialBackground = true,
        focusable = true,
        windowSizeBehaviors = WindowSizeBehaviors.Adaptive,
    ) {
        PicoTheme {
            Column(
                modifier = Modifier
                    .width(LeftDockPlacement.LEFT_RAIL_WIDTH_DP.dp)
                    .height(LeftDockPlacement.LEFT_RAIL_HEIGHT_DP.dp)
                    .background(Color.Transparent)
                    .graphicsLayer { alpha = contentAlpha }
                    .padding(horizontal = 12.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = tr(lang, "WORKSPACES", "工作空间"),
                        color = SpatialPalette.TextMuted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${workspaceGroups.size}",
                        color = SpatialPalette.TextMuted,
                        fontSize = 11.5.sp,
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(workspaceGroups, key = { it.path }) { group ->
                        val selected = group.path == activeWorkspacePath
                        val monogram = workspaceMonogram(group.name)
                        CrystalEyeItemContainer(
                            selected = selected,
                            showSelectedCapsule = true,
                            cornerRadius = 18.dp,
                            hoverKey = "left_ws_${group.path}",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onSelectWorkspace(group.path) },
                            onLongClick = { onLongPressWorkspace(group) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 9.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(
                                            when {
                                                group.needsApprovalCount > 0 -> SpatialPalette.StatusApproval.copy(alpha = 0.16f)
                                                selected -> SpatialPalette.Accent.copy(alpha = 0.15f)
                                                else -> SpatialPalette.SubCardBg
                                            }
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = monogram,
                                        color = when {
                                            group.needsApprovalCount > 0 -> SpatialPalette.StatusApproval
                                            selected -> SpatialPalette.Accent
                                            else -> SpatialPalette.TextPrimary
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = group.name,
                                        color = if (selected) SpatialPalette.Accent else SpatialPalette.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (group.needsApprovalCount > 0) {
                                            tr(lang, "${group.needsApprovalCount} gate", "${group.needsApprovalCount} 待审批")
                                        } else {
                                            tr(lang, "${group.agents.size} live", "${group.agents.size} 在线")
                                        },
                                        color = if (group.needsApprovalCount > 0) {
                                            SpatialPalette.StatusApproval
                                        } else {
                                            SpatialPalette.TextMuted
                                        },
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = SpatialPalette.DividerColor)

                CrystalEyeButton(
                    label = tr(lang, "+ Workspace", "+ 添加空间"),
                    contentColor = SpatialPalette.Accent,
                    fontSize = 12.5.sp,
                    height = 38.dp,
                    fillWidth = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onAddWorkspace,
                    hoverKey = "left_aug_add_ws",
                )
            }
        }
    }
}

private fun workspaceMonogram(name: String): String {
    val parts = name.split('-', '_', '/', ' ').filter { it.isNotBlank() }
    return when {
        parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase()
        name.length >= 2 -> name.take(2).uppercase()
        name.isNotBlank() -> name.uppercase()
        else -> "WS"
    }
}
