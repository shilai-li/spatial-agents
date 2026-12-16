package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material
import com.spatialagents.app.backend.AgentBackend
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.spatial.AbstractSculptureCatalog
import com.spatialagents.app.spatial.BotStyleController
import com.spatialagents.app.spatial.CoreSculptureController
import com.spatialagents.app.spatial.CoreSculptureOption
import com.spatialagents.app.spatial.SwarmOrbit3DScene
import com.spatialagents.app.spatial.SwarmOrbitStateController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI

private const val DESK_ORBIT_HUD_ID = "swarm_orbit_desk_hud"

/**
 * Freestanding Shared Space 3D Volumetric Tabletop Sculpture (`swarm_orbit_desk`).
 *
 * Users can drag the 3D Orbit right out of the 2D Hub (or tap **Desk Orbit**) to detach this
 * horizontal circular sculpture into Shared Space, then grab PICO OS 6.3's native bottom bar
 * to rest the entire living 4-bot sculpture directly on their physical desk surface!
 */
@Composable
fun SwarmOrbitDeskScreen(
    backend: AgentBackend,
    onOpenAgentDetail: (String) -> Unit,
    onDockBack: () -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val agents by backend.agents.collectAsState()
    val snapshot by SwarmOrbitStateController.snapshot.collectAsState()
    val selectedBotStyle by BotStyleController.style.collectAsState()
    val selectedCoreStyle by CoreSculptureController.coreStyle.collectAsState()
    val showThoughtShards by CoreSculptureController.showThoughtShards.collectAsState()
    val showRoleHalos by CoreSculptureController.showRoleHalos.collectAsState()
    val showRippleBase by CoreSculptureController.showRippleBase.collectAsState()

    val agentsById = remember(agents) { agents.associateBy { it.id } }
    val activeCore = remember(selectedCoreStyle, snapshot.workspacePath) {
        AbstractSculptureCatalog.resolveConcreteSculpture(selectedCoreStyle, snapshot.workspacePath)
    }

    val pendingApprovalAgent = remember(snapshot.slots, agentsById) {
        snapshot.slots.firstNotNullOfOrNull { slot ->
            slot?.boundAgentId?.let { agentsById[it] }?.takeIf { it.status == AgentStatus.NEEDS_APPROVAL }
        }
    }
    val focusedAgent = remember(snapshot.slots, snapshot.focusedSlotIndex, agentsById, agents) {
        val focusedId = snapshot.focusedSlotIndex?.let { snapshot.slots.getOrNull(it)?.boundAgentId }
            ?: snapshot.slots.firstNotNullOfOrNull { it?.boundAgentId }
        focusedId?.let { agentsById[it] } ?: agents.firstOrNull()
    }

    var orbitScene by remember { mutableStateOf<SwarmOrbit3DScene?>(null) }
    var orbitAngle by remember { mutableFloatStateOf(0.45f) }
    var clockSec by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(snapshot.isTeamRunning) {
        while (true) {
            delay(33L)
            val step = if (snapshot.isTeamRunning) 0.017f else 0.008f
            orbitAngle = (orbitAngle + step) % (PI.toFloat() * 2f)
            clockSec += 0.033f
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val currentAngle = orbitAngle
        val currentClock = clockSec

        SpatialView(
            modifier = Modifier.fillMaxSize(),
            update = { _, _ ->
                orbitScene?.update(
                    context = context,
                    orbitAngleRad = currentAngle,
                    clockSec = currentClock,
                    slots = snapshot.slots,
                    agentsById = agentsById,
                    focusedSlotIndex = snapshot.focusedSlotIndex,
                    selectedBotStyle = selectedBotStyle,
                    activeCore = activeCore,
                    isTeamRunning = snapshot.isTeamRunning,
                    isDragHovering = false,
                    showThoughtShards = showThoughtShards,
                    showRoleHalos = showRoleHalos,
                    showRippleBase = showRippleBase,
                )
            },
            attachments = {
                // Minimal translucent Cloud Crystal tabletop control bar resting cleanly at the front edge
                AttachmentPanel(
                    id = DESK_ORBIT_HUD_ID,
                    size = IntSize(960, 128),
                    alignment = AttachmentPanelComponent.Alignment.CENTER,
                ) {
                    val activeCount = snapshot.slots.count { it != null }
                    val dotColor = when {
                        pendingApprovalAgent != null -> SpatialPalette.StatusApproval
                        snapshot.isTeamRunning -> SpatialPalette.StatusRunning
                        else -> SpatialPalette.Accent
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(32.dp))
                            .backgroundMaterial(enable = true, style = Material.Regular)
                            .background(SpatialPalette.WindowOverlayBg)
                            .border(1.dp, SpatialPalette.CardBorder, RoundedCornerShape(32.dp))
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = "${snapshot.workspaceName} · $activeCount/4",
                            color = SpatialPalette.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        CrystalEyeButton(
                            label = "✦ ${activeCore.shortLabel}",
                            contentColor = SpatialPalette.Accent,
                            fontSize = 14.sp,
                            height = 42.dp,
                            horizontalPadding = 12.dp,
                            onClick = {
                                val list = CoreSculptureOption.CONCRETE_SCULPTURES
                                val next = list[(list.indexOf(activeCore) + 1) % list.size]
                                CoreSculptureController.selectCore(next)
                            },
                            hoverKey = "desk_cycle_core",
                        )
                        if (pendingApprovalAgent != null) {
                            CrystalBarDivider()
                            CrystalEyeButton(
                                label = "Approve",
                                contentColor = SpatialPalette.StatusRunning,
                                fontSize = 14.sp,
                                height = 42.dp,
                                horizontalPadding = 12.dp,
                                onClick = {
                                    coroutineScope.launch {
                                        backend.approve(pendingApprovalAgent.id)
                                    }
                                },
                                hoverKey = "desk_approve",
                            )
                        }
                        if (focusedAgent != null) {
                            CrystalBarDivider()
                            CrystalEyeButton(
                                label = "Terminal",
                                contentColor = SpatialPalette.Accent,
                                fontSize = 14.sp,
                                height = 42.dp,
                                horizontalPadding = 12.dp,
                                onClick = { onOpenAgentDetail(focusedAgent.id) },
                                hoverKey = "desk_terminal",
                            )
                        }
                        CrystalBarDivider()
                        CrystalEyeButton(
                            label = "Dock Back",
                            contentColor = SpatialPalette.TextSecondary,
                            fontSize = 14.sp,
                            height = 42.dp,
                            horizontalPadding = 12.dp,
                            onClick = onDockBack,
                            hoverKey = "desk_dock_back",
                        )
                    }
                }
            },
        ) { content, attachments ->
            // Position the circular Cloud Crystal tabletop sculpture resting cleanly at the bottom
            // plane of the Volumetric container (y = -0.145m in a 0.44m tall volume) so placing
            // the Volumetric container onto a physical desk rests the ripple base flush on the desk!
            val scene = SwarmOrbit3DScene.create(
                context = context,
                tabletopMode = true,
                scale = 1.52f,
                attachLights = true,
            )
            scene.root.components.set(
                TransformComponent(
                    Vector3(0f, -0.145f, 0f),
                    EulerAngles(0f, 0f, 0f),
                    Vector3(1.52f, 1.52f, 1.52f),
                )
            )
            content.addEntity(scene.root)
            orbitScene = scene

            // Front-tilted compact Cloud Crystal desk nameplate resting at the front rim
            attachments.entity(DESK_ORBIT_HUD_ID)?.let { panel ->
                panel.components.set(
                    TransformComponent(
                        Vector3(0f, -0.120f, 0.255f),
                        EulerAngles(-28f, 0f, 0f),
                        Vector3(0.55f, 0.55f, 0.55f),
                    )
                )
                content.addEntity(panel)
            }
        }
    }
}
