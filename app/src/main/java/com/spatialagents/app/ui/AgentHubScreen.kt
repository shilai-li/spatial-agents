package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.Text
import com.spatialagents.app.backend.AgentSession
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.BackendMode
import com.spatialagents.app.backend.SwitchableAgentBackend
import kotlinx.coroutines.launch

@Composable
fun AgentHubScreen(
    backend: SwitchableAgentBackend,
    onPopOutAgent: (String) -> Unit,
    onOpenPod: (String) -> Unit = {},
    onEnterRoomMode: () -> Unit = {},
) {
    val connectionState by backend.connectionState.collectAsState()
    val agents by backend.agents.collectAsState()
    val savedProfiles by backend.savedProfiles.collectAsState()
    val activeProfile by backend.activeProfile.collectAsState()
    val themeMode by UiThemeController.mode.collectAsState()
    val coroutineScope = rememberCoroutineScope()

    var selectedFilter by remember { mutableStateOf<AgentStatus?>(null) }
    var showHostDialog by remember { mutableStateOf(false) }

    val filteredAgents = remember(agents, selectedFilter) {
        if (selectedFilter == null) agents else agents.filter { it.status == selectedFilter }
    }

    val counts = remember(agents) {
        AgentStatus.entries.associateWith { status -> agents.count { it.status == status } }
    }

    val isDemoMode = connectionState.mode == BackendMode.DEMO

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SpatialPalette.PanelBg)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header Row with Mode Switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Spatial Agents",
                        color = SpatialPalette.TextPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    if (connectionState.connected) SpatialPalette.StatusRunning
                                    else SpatialPalette.StatusApproval
                                )
                        )
                        Text(
                            text = connectionState.statusMessage,
                            color = SpatialPalette.TextSecondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Mode Switcher: Demo Mode vs Live SSH (herdr-core)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(SpatialPalette.CardBg)
                        .border(1.dp, SpatialPalette.CardBorder, RoundedCornerShape(14.dp))
                        .padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Button(
                        onClick = {
                            if (!isDemoMode) {
                                backend.switchToDemo()
                            }
                        },
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isDemoMode) {
                                SpatialPalette.PrimaryButtonBg
                            } else {
                                Color.Transparent
                            },
                            contentColor = if (isDemoMode) Color.White else SpatialPalette.TextSecondary,
                        ),
                    ) {
                        Text("Demo Mode", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            val profile = activeProfile
                            if (profile != null && profile.isValid()) {
                                if (isDemoMode) {
                                    backend.connectLive(profile)
                                }
                            } else {
                                showHostDialog = true
                            }
                        },
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (!isDemoMode) {
                                SpatialPalette.ApproveButtonBg
                            } else {
                                Color.Transparent
                            },
                            contentColor = if (!isDemoMode) Color.White else SpatialPalette.TextSecondary,
                        ),
                    ) {
                        Text("Live SSH", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = { showHostDialog = true },
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.SecondaryButtonBg,
                            contentColor = SpatialPalette.TextPrimary,
                        ),
                    ) {
                        Text(
                            text = activeProfile?.displayLabel()?.let { "Host: $it" } ?: "SSH Host…",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    Button(
                        onClick = { UiThemeController.toggle() },
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.SecondaryButtonBg,
                            contentColor = SpatialPalette.TextPrimary,
                        ),
                    ) {
                        Text(
                            text = if (themeMode == UiThemeMode.DAY) "☀ Day" else "☾ Night",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    Button(
                        onClick = onEnterRoomMode,
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.RoomModeButtonBg,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text("Room Mode", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Filter Chips Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterPill(
                    label = "All (${agents.size})",
                    selected = selectedFilter == null,
                    accent = SpatialPalette.Accent,
                    onClick = { selectedFilter = null },
                )
                for (status in AgentStatus.entries) {
                    FilterPill(
                        label = "${status.label} (${counts[status] ?: 0})",
                        selected = selectedFilter == status,
                        accent = SpatialPalette.colorFor(status),
                        onClick = {
                            selectedFilter = if (selectedFilter == status) null else status
                        },
                    )
                }
            }

            HorizontalDivider(color = SpatialPalette.CardBorder)

            // Agent List or Empty State
            if (filteredAgents.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = if (agents.isEmpty()) {
                                connectionState.statusMessage
                            } else {
                                "No agents match filter: ${selectedFilter?.label}"
                            },
                            color = SpatialPalette.TextSecondary,
                            fontSize = 15.sp,
                        )
                        if (!isDemoMode && agents.isEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { showHostDialog = true },
                                    size = ButtonDefaults.Small,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SpatialPalette.PrimaryButtonBg,
                                        contentColor = Color.White,
                                    ),
                                ) {
                                    Text("Configure SSH Host", fontSize = 13.sp)
                                }
                                Button(
                                    onClick = { backend.switchToDemo() },
                                    size = ButtonDefaults.Small,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SpatialPalette.SecondaryButtonBg,
                                        contentColor = SpatialPalette.TextPrimary,
                                    ),
                                ) {
                                    Text("Back to Demo Mode", fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                ) {
                    items(filteredAgents, key = { it.id }) { agent ->
                        AgentHubCard(
                            agent = agent,
                            onPopOut = { onPopOutAgent(agent.id) },
                            onOpenPod = { onOpenPod(agent.id) },
                            onApprove = { coroutineScope.launch { backend.approve(agent.id) } },
                            onReject = { coroutineScope.launch { backend.reject(agent.id) } },
                            onRetry = { coroutineScope.launch { backend.retry(agent.id) } },
                            onStart = { coroutineScope.launch { backend.start(agent.id) } },
                            onStop = { coroutineScope.launch { backend.stop(agent.id) } },
                        )
                    }
                }
            }
        }

        if (showHostDialog) {
            HostProfileDialog(
                initialProfile = activeProfile,
                savedProfiles = savedProfiles,
                onDismiss = { showHostDialog = false },
                onDelete = { backend.deleteProfile(it) },
                onSaveAndConnect = { profile ->
                    showHostDialog = false
                    backend.saveAndConnectLive(profile)
                },
            )
        }
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        size = ButtonDefaults.Small,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) accent.copy(alpha = 0.25f) else SpatialPalette.CardBg,
            contentColor = if (selected) accent else SpatialPalette.TextSecondary,
        ),
    ) {
        Text(text = label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AgentHubCard(
    agent: AgentSession,
    onPopOut: () -> Unit,
    onOpenPod: () -> Unit,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onRetry: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val borderColor = when (agent.status) {
        AgentStatus.NEEDS_APPROVAL -> SpatialPalette.StatusApproval.copy(alpha = 0.65f)
        AgentStatus.ERROR -> SpatialPalette.StatusError.copy(alpha = 0.65f)
        else -> SpatialPalette.CardBorder
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SpatialPalette.CardBg)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Top row: Name + Role + Status Badge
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
                    text = agent.name,
                    color = SpatialPalette.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${agent.role}  •  ${agent.workspace} (${agent.branch})  •  ${agent.model}",
                    color = SpatialPalette.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.size(12.dp))
            StatusBadge(status = agent.status)
        }

        // Current Task
        Text(
            text = agent.currentTask,
            color = SpatialPalette.TextPrimary,
            fontSize = 14.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        // Inline Approval Callout
        agent.pendingApproval?.let { approval ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SpatialPalette.StatusApproval.copy(alpha = 0.12f))
                    .border(
                        1.dp,
                        SpatialPalette.StatusApproval.copy(alpha = 0.4f),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "APPROVAL REQUIRED (${approval.riskLevel}): ${approval.summary}",
                    color = SpatialPalette.StatusApproval,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = approval.command,
                    color = SpatialPalette.TextPrimary,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Inline Error Callout
        agent.lastError?.let { errorMsg ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SpatialPalette.StatusError.copy(alpha = 0.12f))
                    .border(
                        1.dp,
                        SpatialPalette.StatusError.copy(alpha = 0.4f),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(12.dp),
            ) {
                Text(
                    text = errorMsg,
                    color = SpatialPalette.StatusError,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        // Quick Actions Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (agent.status) {
                AgentStatus.NEEDS_APPROVAL -> {
                    Button(
                        onClick = onApprove,
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.ApproveButtonBg,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text("Approve", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = onReject,
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.RejectButtonBg,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text("Reject", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                AgentStatus.ERROR -> {
                    Button(
                        onClick = onRetry,
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.PrimaryButtonBg,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text("Retry", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                AgentStatus.RUNNING -> {
                    Button(
                        onClick = onStop,
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.SecondaryButtonBg,
                            contentColor = SpatialPalette.TextPrimary,
                        ),
                    ) {
                        Text("Pause", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
                AgentStatus.IDLE -> {
                    Button(
                        onClick = onStart,
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.SecondaryButtonBg,
                            contentColor = SpatialPalette.TextPrimary,
                        ),
                    ) {
                        Text("Resume", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = onOpenPod,
                size = ButtonDefaults.Small,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SpatialPalette.PodButtonBg,
                    contentColor = Color.White,
                ),
            ) {
                Text("3D Pod", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }

            Button(
                onClick = onPopOut,
                size = ButtonDefaults.Small,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SpatialPalette.PrimaryButtonBg,
                    contentColor = Color.White,
                ),
            ) {
                Text("Pop Out Window", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
