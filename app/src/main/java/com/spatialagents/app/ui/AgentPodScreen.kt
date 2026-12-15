package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.spatialagents.app.backend.AgentBackend
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.spatial.AgentPod3D
import com.spatialagents.app.spatial.AgentPod3DHandle
import com.spatialagents.app.spatial.SpatialAlertTracker
import com.spatialagents.app.spatial.SpatialAudioAlerts

private const val POD_NAMEPLATE_ATTACHMENT_ID = "agent_pod_nameplate"

/**
 * Shared Space 3D Volumetric WindowContainer (`agent_pod`) showing the Blender `.glb` 3D
 * [AgentPod3D] with live status-colored glow, directional 3D Spatial Audio alerts, and a
 * compact floating nameplate.
 */
@Composable
fun AgentPodScreen(
    backend: AgentBackend,
    agentId: String,
    onOpenDetail: (String) -> Unit,
    onClosePod: () -> Unit,
) {
    val context = LocalContext.current
    val agents by backend.agents.collectAsState()
    val agent = remember(agents, agentId) {
        agents.firstOrNull { it.id == agentId } ?: agents.firstOrNull()
    }
    val resolvedId = agent?.id ?: agentId
    val status = agent?.status ?: AgentStatus.IDLE

    var podHandle by remember { mutableStateOf<AgentPod3DHandle?>(null) }
    var audioMuted by remember { mutableStateOf(false) }
    val alertTracker = remember(resolvedId) {
        SpatialAlertTracker(alertOnInitialState = true)
    }

    LaunchedEffect(audioMuted) {
        alertTracker.muted = audioMuted
    }

    // Play a directional 3D spatial alert from the pod when it enters NEEDS_APPROVAL or ERROR.
    LaunchedEffect(podHandle, resolvedId, status) {
        val handle = podHandle ?: return@LaunchedEffect
        val cue = alertTracker.onAgentStatus(resolvedId, status)
        if (cue != null) {
            SpatialAudioAlerts.playAlertOnEntity(handle.root, cue)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SpatialView(
            modifier = Modifier.fillMaxSize(),
            update = { _, _ ->
                podHandle?.updateStatus(status)
            },
            attachments = {
                AttachmentPanel(
                    id = POD_NAMEPLATE_ATTACHMENT_ID,
                    size = IntSize(760, 240),
                    alignment = AttachmentPanelComponent.Alignment.CENTER,
                ) {
                    val accent = SpatialPalette.colorFor(status)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(20.dp))
                            .background(SpatialPalette.PanelBg)
                            .border(1.5.dp, accent.copy(alpha = 0.75f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = agent?.name ?: agentId.ifBlank { "Agent Pod" },
                                color = SpatialPalette.TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            StatusBadge(status = status)
                        }

                        Text(
                            text = agent?.currentTask ?: "Waiting for status…",
                            color = SpatialPalette.TextSecondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = { agent?.let { onOpenDetail(it.id) } },
                                size = ButtonDefaults.Small,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SpatialPalette.PrimaryButtonBg,
                                    contentColor = Color.White,
                                ),
                            ) {
                                Text("Inspect", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = { audioMuted = !audioMuted },
                                size = ButtonDefaults.Small,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SpatialPalette.SecondaryButtonBg,
                                    contentColor = if (audioMuted) SpatialPalette.TextMuted else SpatialPalette.Accent,
                                ),
                            ) {
                                Text(if (audioMuted) "Muted" else "Audio On", fontSize = 12.sp)
                            }
                            Button(
                                onClick = onClosePod,
                                size = ButtonDefaults.Small,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SpatialPalette.SecondaryButtonBg,
                                    contentColor = SpatialPalette.TextSecondary,
                                ),
                            ) {
                                Text("Close", fontSize = 12.sp)
                            }
                        }
                    }
                }
            },
        ) { content, attachments ->
            val handle = AgentPod3D.createPod(
                context = context,
                initialStatus = status,
                scale = 1.0f,
            )
            SpatialAudioAlerts.attachSpatialAudio(handle.root)
            content.addEntity(handle.root)
            podHandle = handle

            attachments.entity(POD_NAMEPLATE_ATTACHMENT_ID)?.let { panelEntity ->
                panelEntity.components.set(
                    TransformComponent(
                        Vector3(0f, 0.172f, 0f),
                        EulerAngles(0f, 0f, 0f),
                        Vector3(0.85f, 0.85f, 0.85f),
                    )
                )
                handle.root.addChild(panelEntity)
            }
        }
    }
}
