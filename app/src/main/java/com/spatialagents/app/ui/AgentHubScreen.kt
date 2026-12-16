package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.ChipsDefaults
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.SegmentControl
import com.pico.spatial.ui.design.SegmentControlDefaults
import com.pico.spatial.ui.design.SegmentItem
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.design.ToggleableChip
import com.spatialagents.app.backend.AgentRolePreset
import com.spatialagents.app.backend.AgentRuntimeOption
import com.spatialagents.app.backend.AgentSession
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.BackendMode
import com.spatialagents.app.backend.OrbitSlotAssignment
import com.spatialagents.app.backend.ProjectWorkspaceGroup
import com.spatialagents.app.backend.SwitchableAgentBackend
import com.spatialagents.app.backend.TeamOrbitHelper
import com.spatialagents.app.spatial.BotStyleController
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class RightColumnTab {
    ROLE_ORBIT,
    PROJECT_PANES,
}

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
    val selectedBotStyle by BotStyleController.style.collectAsState()
    val coroutineScope = rememberCoroutineScope()

    var showHostDialog by remember { mutableStateOf(false) }
    var showBotStyleDialog by remember { mutableStateOf(false) }
    var customWorkspacePaths by remember { mutableStateOf(listOf<String>()) }
    var newWorkspaceInput by remember { mutableStateOf("") }
    var selectedWorkspacePath by remember { mutableStateOf("") }
    var selectedRuntime by remember { mutableStateOf(AgentRuntimeOption.AGY) }
    var rightTab by remember { mutableStateOf(RightColumnTab.ROLE_ORBIT) }
    var missionGoal by remember { mutableStateOf("Build & verify feature end-to-end with tests and spatial UX review") }
    var isLaunchingTeam by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf("Drag roles into the 3D orbit (or tap +) to assemble a 4-bot team.") }
    var focusedSlotIndex by remember { mutableStateOf<Int?>(null) }

    // Per-workspace 4-slot orbital team state
    val orbitByWorkspace = remember { mutableStateMapOf<String, List<OrbitSlotAssignment?>>() }

    // Drag-and-drop state (root-window coordinates)
    var orbitStageBounds by remember { mutableStateOf(Rect.Zero) }
    var draggedRole by remember { mutableStateOf<AgentRolePreset?>(null) }
    var dragRootOffset by remember { mutableStateOf(Offset.Zero) }
    val isDragHovering = draggedRole != null && orbitStageBounds.contains(dragRootOffset)

    val isDemoMode = connectionState.mode == BackendMode.DEMO
    val isDark = SpatialPalette.current.isDark
    val agentsById = remember(agents) { agents.associateBy { it.id } }

    val workspaceGroups = remember(agents, customWorkspacePaths) {
        TeamOrbitHelper.groupByWorkspace(agents, customWorkspacePaths)
    }

    // Ensure a valid selected workspace at all times
    LaunchedEffect(workspaceGroups) {
        if (workspaceGroups.isNotEmpty() && workspaceGroups.none { it.path == selectedWorkspacePath }) {
            selectedWorkspacePath = workspaceGroups.first().path
        }
    }

    val activeWorkspace = remember(workspaceGroups, selectedWorkspacePath) {
        workspaceGroups.firstOrNull { it.path == selectedWorkspacePath }
            ?: workspaceGroups.firstOrNull()
    }
    val activeWorkspacePath = activeWorkspace?.path ?: "~/Projects/spatial-agents"
    val workspaceAgents = activeWorkspace?.agents ?: emptyList()

    // Lazily seed a workspace's 3D orbital slots from its existing live panes on first visit
    LaunchedEffect(activeWorkspacePath, workspaceAgents) {
        if (activeWorkspacePath.isNotBlank() && !orbitByWorkspace.containsKey(activeWorkspacePath)) {
            val seeded = MutableList<OrbitSlotAssignment?>(TeamOrbitHelper.ORBIT_CAPACITY) { null }
            val usedRoles = mutableSetOf<AgentRolePreset>()
            for ((idx, agent) in workspaceAgents.take(TeamOrbitHelper.ORBIT_CAPACITY).withIndex()) {
                val role = inferRolePreset(agent, usedRoles)
                usedRoles.add(role)
                seeded[idx] = OrbitSlotAssignment(
                    slotIndex = idx,
                    role = role,
                    runtime = inferRuntimeOption(agent),
                    boundAgentId = agent.id,
                )
            }
            orbitByWorkspace[activeWorkspacePath] = seeded
            if (focusedSlotIndex == null && seeded.any { it != null }) {
                focusedSlotIndex = seeded.indexOfFirst { it != null }
            }
        }
    }

    val currentSlots: List<OrbitSlotAssignment?> = orbitByWorkspace[activeWorkspacePath]
        ?: List(TeamOrbitHelper.ORBIT_CAPACITY) { null }
    val filledSlots = remember(currentSlots) { currentSlots.filterNotNull() }

    val isTeamRunning = remember(currentSlots, agentsById, isLaunchingTeam) {
        isLaunchingTeam || currentSlots.any { slot ->
            val bound = slot?.boundAgentId?.let { agentsById[it] }
            bound?.status == AgentStatus.RUNNING
        }
    }

    fun setCurrentSlots(next: List<OrbitSlotAssignment?>) {
        orbitByWorkspace[activeWorkspacePath] = next
    }

    fun addRoleToOrbit(role: AgentRolePreset) {
        val (updated, assignedIdx) = TeamOrbitHelper.assignRoleToOrbit(
            current = currentSlots,
            role = role,
            runtime = selectedRuntime,
        )
        if (assignedIdx >= 0) {
            setCurrentSlots(updated)
            focusedSlotIndex = assignedIdx
            statusBanner = "Placed ${role.displayName} (${selectedRuntime.label}) into Orbit Slot ${assignedIdx + 1}."
        } else {
            statusBanner = "All 4 orbital slots are occupied. Remove a bot or click Clear to swap roles."
        }
    }

    val focusedSlot = focusedSlotIndex?.let { currentSlots.getOrNull(it) }
        ?: currentSlots.firstOrNull { it != null }
    val focusedAgent = focusedSlot?.boundAgentId?.let { agentsById[it] }
        ?: workspaceAgents.firstOrNull()

    val fieldColors = SpatialPalette.textFieldColors()

    // Official PICO Cloud Crystal SegmentControl colors (adapts smoothly to Light & Dark glass)
    val segmentBg = if (isDark) Color(0x2EFFFFFF) else Color(0x260F172A)
    val segmentColors = if (isDark) {
        SegmentControlDefaults.colors(
            itemBackgroundColor = Color.Transparent,
            itemContentColor = SpatialPalette.TextSecondary,
            selectedItemBackgroundColor = Color(0xD9FFFFFF),
            selectedItemContentColor = Color(0xFF0F172A),
        )
    } else {
        SegmentControlDefaults.colors()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Transparent root in Day Mode so PICO OS 6.3's native `materialbackground=1` Cloud Crystal
        // optical frosted glass shines directly behind all cards and the 3D orbit stage.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SpatialPalette.WindowOverlayBg)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ── TOP BAR: Cloud Crystal Title, Live Status Pill, SegmentControl & Glass Controls ─
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Spatial Agents",
                        color = SpatialPalette.TextPrimary,
                        style = PicoTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Row(
                        modifier = Modifier
                            .crystalSurface(cornerRadius = 999.dp, fill = SpatialPalette.SubCardBg)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (connectionState.connected) SpatialPalette.StatusRunning
                                    else SpatialPalette.StatusApproval
                                )
                        )
                        Text(
                            text = connectionState.statusMessage,
                            color = SpatialPalette.TextSecondary,
                            style = PicoTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Official PICO Cloud Crystal Controls Cluster
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SegmentControl(
                        modifier = Modifier.width(196.dp),
                        backgroundColor = segmentBg,
                        cornerRadius = 999.dp,
                    ) {
                        SegmentItem(
                            selected = isDemoMode,
                            onClick = { if (!isDemoMode) backend.switchToDemo() },
                            colors = segmentColors,
                            modifier = Modifier.weight(1f),
                            title = { Text("Demo", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) },
                        )
                        SegmentItem(
                            selected = !isDemoMode,
                            onClick = {
                                val profile = activeProfile
                                if (profile != null && profile.isValid()) {
                                    if (isDemoMode) backend.connectLive(profile)
                                } else {
                                    showHostDialog = true
                                }
                            },
                            colors = segmentColors,
                            modifier = Modifier.weight(1f),
                            title = { Text("Live SSH", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) },
                        )
                    }

                    Button(
                        onClick = { showHostDialog = true },
                        size = ButtonDefaults.Small,
                        colors = CrystalButtons.auxiliary(),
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
                        colors = CrystalButtons.auxiliary(),
                    ) {
                        Text(
                            text = if (themeMode == UiThemeMode.DAY) "☀ Crystal" else "☾ Dark",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    Button(
                        onClick = onEnterRoomMode,
                        size = ButtonDefaults.Small,
                        colors = CrystalButtons.auxiliary(),
                    ) {
                        Text("✦ Room Mode", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // ── MAIN 3-COLUMN CLOUD CRYSTAL DECK ──────────────────────────────────────
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // LEFT COLUMN (232.dp): Herdr Project Workspaces
                Column(
                    modifier = Modifier
                        .width(232.dp)
                        .fillMaxHeight()
                        .crystalSurface(cornerRadius = 22.dp)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "WORKSPACES",
                            color = SpatialPalette.TextMuted,
                            style = PicoTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${workspaceGroups.size} projects",
                            color = SpatialPalette.TextSecondary,
                            style = PicoTheme.typography.labelSmall,
                        )
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(workspaceGroups, key = { it.path }) { group ->
                            WorkspaceItemCard(
                                group = group,
                                selected = group.path == activeWorkspacePath,
                                orbitCount = orbitByWorkspace[group.path]?.count { it != null } ?: 0,
                                onClick = {
                                    selectedWorkspacePath = group.path
                                    focusedSlotIndex = null
                                },
                            )
                        }
                    }

                    HorizontalDivider(color = SpatialPalette.CardBorder)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(
                            value = newWorkspaceInput,
                            onValueChange = { newWorkspaceInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = {
                                Text("~/Projects/my-app", color = SpatialPalette.TextMuted, fontSize = 11.sp)
                            },
                            singleLine = true,
                            colors = fieldColors,
                        )
                        Button(
                            onClick = {
                                val norm = TeamOrbitHelper.normalizePath(newWorkspaceInput)
                                if (norm.isNotEmpty()) {
                                    if (norm !in customWorkspacePaths) {
                                        customWorkspacePaths = customWorkspacePaths + norm
                                    }
                                    selectedWorkspacePath = norm
                                    newWorkspaceInput = ""
                                    statusBanner = "Switched to workspace $norm — drag roles into orbit!"
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            size = ButtonDefaults.Small,
                            colors = CrystalButtons.auxiliary(),
                        ) {
                            Text("+ Add Workspace", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // CENTER COLUMN (weight 1f): Embedded 3D Orbit Stage + Drop Zone + Slot Pills
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .onGloballyPositioned { orbitStageBounds = it.boundsInRoot() }
                        .crystalSurface(
                            cornerRadius = 24.dp,
                            fill = SpatialPalette.StageBg,
                            borderColor = when {
                                isDragHovering -> SpatialPalette.Accent
                                isTeamRunning -> SpatialPalette.StatusRunning.copy(alpha = 0.55f)
                                else -> SpatialPalette.CardBorder
                            },
                            borderWidth = if (isDragHovering) 2.dp else 1.dp,
                        )
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Stage Header Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = activeWorkspace?.name ?: "spatial-agents",
                                    color = SpatialPalette.TextPrimary,
                                    style = PicoTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Box(
                                    modifier = Modifier
                                        .crystalSurface(
                                            cornerRadius = 999.dp,
                                            fill = if (isDragHovering) {
                                                SpatialPalette.Accent.copy(alpha = 0.22f)
                                            } else {
                                                SpatialPalette.SubCardBg
                                            },
                                        )
                                        .padding(horizontal = 9.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = if (isDragHovering) {
                                            "Drop ${draggedRole?.displayName} into 3D Orbit"
                                        } else {
                                            "${filledSlots.size}/4 in 3D Orbit"
                                        },
                                        color = if (isDragHovering) SpatialPalette.Accent else SpatialPalette.TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            Text(
                                text = activeWorkspacePath,
                                color = SpatialPalette.TextMuted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(
                                onClick = { showBotStyleDialog = true },
                                size = ButtonDefaults.Small,
                                colors = CrystalButtons.auxiliary(),
                            ) {
                                Text(
                                    "Bot: ${selectedBotStyle.shortLabel}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Button(
                                onClick = {
                                    val boundIds = filledSlots.mapNotNull { it.boundAgentId }
                                        .ifEmpty { workspaceAgents.take(4).map { it.id } }
                                    if (boundIds.isEmpty()) {
                                        statusBanner = "Run the team first to spawn live agents, then pop out their 3D pods."
                                    } else {
                                        boundIds.forEach { onOpenPod(it) }
                                        statusBanner = "Popped out ${boundIds.size} 3D bot pod(s) into Shared Space!"
                                    }
                                },
                                size = ButtonDefaults.Small,
                                colors = CrystalButtons.auxiliary(),
                            ) {
                                Text("✦ Pop Out Pods", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = {
                                    setCurrentSlots(List(TeamOrbitHelper.ORBIT_CAPACITY) { null })
                                    focusedSlotIndex = null
                                    statusBanner = "Cleared orbital slots for ${activeWorkspace?.name ?: activeWorkspacePath}."
                                },
                                size = ButtonDefaults.Small,
                                colors = CrystalButtons.borderless(),
                            ) {
                                Text("Clear", fontSize = 12.sp)
                            }
                        }
                    }

                    // Live Embedded 3D Cute Dot Orbital Stage
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        SwarmOrbit3DView(
                            slots = currentSlots,
                            agentsById = agentsById,
                            focusedSlotIndex = focusedSlotIndex,
                            isTeamRunning = isTeamRunning,
                            isDragHovering = isDragHovering,
                            isOccluded = showHostDialog || showBotStyleDialog,
                            modifier = Modifier.fillMaxSize(),
                        )

                        if (filledSlots.isEmpty() && !isDragHovering) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 8.dp)
                                    .crystalSurface(cornerRadius = 999.dp, fill = SpatialPalette.CardBg)
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = "Drag roles from the right into this 3D orbit, or click Auto-Fill 4-Bot Team",
                                    color = SpatialPalette.TextSecondary,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }

                    // 4 Orbital Slot Pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (i in 0 until TeamOrbitHelper.ORBIT_CAPACITY) {
                            val slot = currentSlots.getOrNull(i)
                            val bound = slot?.boundAgentId?.let { agentsById[it] }
                            OrbitSlotPill(
                                slotIndex = i,
                                slot = slot,
                                boundAgent = bound,
                                isFocused = focusedSlotIndex == i,
                                modifier = Modifier.weight(1f),
                                onSelect = {
                                    focusedSlotIndex = i
                                    if (bound != null) {
                                        statusBanner = "${bound.name}: ${bound.currentTask}"
                                    }
                                },
                                onRemove = {
                                    setCurrentSlots(TeamOrbitHelper.removeSlot(currentSlots, i))
                                    if (focusedSlotIndex == i) focusedSlotIndex = null
                                },
                            )
                        }
                    }

                    // Focused Agent Quick Action Strip (Cloud Crystal Glass)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .crystalSurface(cornerRadius = 16.dp, fill = SpatialPalette.CardBg)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (focusedAgent != null) {
                            StatusBadge(status = focusedAgent.status)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = focusedAgent.name,
                                    color = SpatialPalette.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = focusedAgent.pendingApproval?.command
                                        ?: focusedAgent.lastError
                                        ?: focusedAgent.currentTask,
                                    color = when (focusedAgent.status) {
                                        AgentStatus.NEEDS_APPROVAL -> SpatialPalette.StatusApproval
                                        AgentStatus.ERROR -> SpatialPalette.StatusError
                                        else -> SpatialPalette.TextSecondary
                                    },
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            when (focusedAgent.status) {
                                AgentStatus.NEEDS_APPROVAL -> {
                                    Button(
                                        onClick = { coroutineScope.launch { backend.approve(focusedAgent.id) } },
                                        size = ButtonDefaults.Min,
                                        colors = CrystalButtons.positive(),
                                    ) { Text("Approve", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                                    Button(
                                        onClick = { coroutineScope.launch { backend.reject(focusedAgent.id) } },
                                        size = ButtonDefaults.Min,
                                        colors = CrystalButtons.danger(),
                                    ) { Text("Reject", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                                }
                                AgentStatus.ERROR -> {
                                    Button(
                                        onClick = { coroutineScope.launch { backend.retry(focusedAgent.id) } },
                                        size = ButtonDefaults.Min,
                                        colors = CrystalButtons.primary(),
                                    ) { Text("Retry", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                                }
                                else -> Unit
                            }

                            Button(
                                onClick = { onOpenPod(focusedAgent.id) },
                                size = ButtonDefaults.Min,
                                colors = CrystalButtons.auxiliary(),
                            ) { Text("3D Pod", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }

                            Button(
                                onClick = { onPopOutAgent(focusedAgent.id) },
                                size = ButtonDefaults.Min,
                                colors = CrystalButtons.auxiliary(),
                            ) { Text("Terminal", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                        } else {
                            Text(
                                text = statusBanner,
                                color = SpatialPalette.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                // RIGHT COLUMN (310.dp): Official SegmentControl (Role Orbit <-> Panes) + ToggleableChips
                Column(
                    modifier = Modifier
                        .width(310.dp)
                        .fillMaxHeight()
                        .crystalSurface(cornerRadius = 22.dp)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SegmentControl(
                        modifier = Modifier.fillMaxWidth(),
                        backgroundColor = segmentBg,
                        cornerRadius = 999.dp,
                    ) {
                        SegmentItem(
                            selected = rightTab == RightColumnTab.ROLE_ORBIT,
                            onClick = { rightTab = RightColumnTab.ROLE_ORBIT },
                            colors = segmentColors,
                            modifier = Modifier.weight(1f),
                            title = { Text("Role Orbit", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                        )
                        SegmentItem(
                            selected = rightTab == RightColumnTab.PROJECT_PANES,
                            onClick = { rightTab = RightColumnTab.PROJECT_PANES },
                            colors = segmentColors,
                            modifier = Modifier.weight(1f),
                            title = {
                                Text(
                                    "Panes (${workspaceAgents.size})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            },
                        )
                    }

                    if (rightTab == RightColumnTab.ROLE_ORBIT) {
                        // Official PICO Cloud Crystal SegmentControl for Agent CLI Runtime
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "AGENT CLI RUNTIME",
                                color = SpatialPalette.TextMuted,
                                style = PicoTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            SegmentControl(
                                modifier = Modifier.fillMaxWidth(),
                                backgroundColor = segmentBg,
                                cornerRadius = 999.dp,
                            ) {
                                for (rt in AgentRuntimeOption.entries) {
                                    SegmentItem(
                                        selected = rt == selectedRuntime,
                                        onClick = { selectedRuntime = rt },
                                        colors = segmentColors,
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                        modifier = Modifier.weight(1f),
                                        title = {
                                            Text(
                                                text = rt.label,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        },
                                    )
                                }
                            }
                        }

                        // Draggable / Tappable Role Cards with spatialHoverEffect
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(AgentRolePreset.entries, key = { it.id }) { role ->
                                val alreadyInOrbit = currentSlots.any { it?.role == role }
                                DraggableRoleCard(
                                    role = role,
                                    runtime = selectedRuntime,
                                    inOrbit = alreadyInOrbit,
                                    onQuickAdd = { addRoleToOrbit(role) },
                                    onDragStart = { startRootOffset ->
                                        draggedRole = role
                                        dragRootOffset = startRootOffset
                                    },
                                    onDragMove = { delta ->
                                        dragRootOffset += delta
                                    },
                                    onDragEnd = {
                                        val dropped = draggedRole
                                        val droppedInOrbit = dropped != null &&
                                            orbitStageBounds.contains(dragRootOffset)
                                        draggedRole = null
                                        if (dropped != null && droppedInOrbit) {
                                            addRoleToOrbit(dropped)
                                        }
                                    },
                                    onDragCancel = {
                                        draggedRole = null
                                    },
                                )
                            }
                        }

                        // Primary Button (single primary CTA in right panel)
                        Button(
                            onClick = {
                                val filled = TeamOrbitHelper.autoFillFourTeam(currentSlots, selectedRuntime)
                                setCurrentSlots(filled)
                                focusedSlotIndex = 0
                                statusBanner = "Auto-filled 4-bot team (${selectedRuntime.label}) in 3D orbit!"
                            },
                            modifier = Modifier.fillMaxWidth(),
                            size = ButtonDefaults.Small,
                            colors = CrystalButtons.primary(),
                        ) {
                            Text("✦ Auto-Fill 4-Bot Team", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        if (workspaceAgents.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "No live panes in this workspace yet.\nDrag roles into orbit & click Run Team Together.",
                                    color = SpatialPalette.TextSecondary,
                                    style = PicoTheme.typography.bodySmall,
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(bottom = 4.dp),
                            ) {
                                items(workspaceAgents, key = { it.id }) { agent ->
                                    CompactPaneCard(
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
                }
            }

            // ── BOTTOM SHARED MISSION BAR (Cloud Crystal Capsule Bar) ─────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .crystalSurface(cornerRadius = 999.dp)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(SpatialPalette.Accent.copy(alpha = 0.16f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "${filledSlots.size}/4 in Orbit",
                        color = SpatialPalette.Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                TextField(
                    value = missionGoal,
                    onValueChange = { missionGoal = it },
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            "Shared mission for orbiting team…",
                            color = SpatialPalette.TextMuted,
                            fontSize = 12.sp,
                        )
                    },
                    singleLine = true,
                    colors = fieldColors,
                )

                // Accessible Positive CTA (PICO design guideline: green start action button)
                Button(
                    onClick = {
                        if (isLaunchingTeam) return@Button
                        val launchSlots = if (filledSlots.isEmpty()) {
                            val auto = TeamOrbitHelper.autoFillFourTeam(currentSlots, selectedRuntime)
                            setCurrentSlots(auto)
                            auto.filterNotNull()
                        } else {
                            filledSlots
                        }
                        isLaunchingTeam = true
                        statusBanner = "Launching ${launchSlots.size}-bot team in $activeWorkspacePath…"
                        coroutineScope.launch {
                            val result = backend.launchTeam(
                                workspacePath = activeWorkspacePath,
                                slots = launchSlots,
                                sharedGoal = missionGoal,
                            )
                            isLaunchingTeam = false
                            result.onSuccess { spawned ->
                                val rebound = currentSlots.mapIndexed { idx, slot ->
                                    val matchingSlot = launchSlots.firstOrNull { it.slotIndex == idx }
                                        ?: slot
                                    val spawnedIdx = launchSlots.indexOfFirst { it.slotIndex == idx }
                                    val session = spawned.getOrNull(spawnedIdx)
                                    if (matchingSlot != null && session != null) {
                                        matchingSlot.copy(boundAgentId = session.id)
                                    } else {
                                        matchingSlot
                                    }
                                }
                                setCurrentSlots(rebound)
                                focusedSlotIndex = rebound.indexOfFirst { it != null }.takeIf { it >= 0 }
                                statusBanner = "Running ${spawned.size}-bot swarm together in ${activeWorkspace?.name ?: activeWorkspacePath}!"
                            }.onFailure { err ->
                                statusBanner = "Team launch error: ${err.message}"
                            }
                        }
                    },
                    size = ButtonDefaults.Small,
                    colors = CrystalButtons.positive(),
                ) {
                    Text(
                        text = if (isLaunchingTeam) "Launching…" else "▶ Run Team Together",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // Floating Cloud Crystal Drag Ghost Pill
        draggedRole?.let { role ->
            val roleColor = Color(role.accentHex)
            Row(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (dragRootOffset.x - 90f).roundToInt(),
                            y = (dragRootOffset.y - 26f).roundToInt(),
                        )
                    }
                    .crystalSurface(
                        cornerRadius = 999.dp,
                        fill = SpatialPalette.PanelBg,
                        borderColor = roleColor,
                        borderWidth = 1.5.dp,
                    )
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(roleColor)
                )
                Text(
                    text = "${role.displayName} (${selectedRuntime.label})",
                    color = SpatialPalette.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        if (showBotStyleDialog) {
            BotStylePickerDialog(
                selectedStyle = selectedBotStyle,
                onSelect = { style ->
                    BotStyleController.select(style)
                    statusBanner = "Switched 3D bot style to ${style.displayName}."
                },
                onDismiss = { showBotStyleDialog = false },
            )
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
private fun WorkspaceItemCard(
    group: ProjectWorkspaceGroup,
    selected: Boolean,
    orbitCount: Int,
    onClick: () -> Unit,
) {
    val borderColor = when {
        selected -> SpatialPalette.Accent.copy(alpha = 0.85f)
        group.needsApprovalCount > 0 -> SpatialPalette.StatusApproval.copy(alpha = 0.65f)
        else -> SpatialPalette.CardBorder
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .crystalSurface(
                cornerRadius = 14.dp,
                fill = if (selected) SpatialPalette.Accent.copy(alpha = 0.14f) else SpatialPalette.SubCardBg,
                borderColor = borderColor,
                borderWidth = if (selected) 1.5.dp else 1.dp,
                hoverable = true,
            )
            .clickable(onClick = onClick)
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = group.name,
                color = SpatialPalette.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (group.needsApprovalCount > 0) SpatialPalette.StatusApproval.copy(alpha = 0.20f)
                        else SpatialPalette.CardBg
                    )
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (group.needsApprovalCount > 0) {
                        "${group.needsApprovalCount} gate"
                    } else {
                        "${group.agents.size} bot${if (group.agents.size == 1) "" else "s"}"
                    },
                    color = if (group.needsApprovalCount > 0) {
                        SpatialPalette.StatusApproval
                    } else SpatialPalette.TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Text(
            text = group.path,
            color = SpatialPalette.TextMuted,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (orbitCount > 0) {
            Text(
                text = "● $orbitCount/4 in orbit",
                color = SpatialPalette.Accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun OrbitSlotPill(
    slotIndex: Int,
    slot: OrbitSlotAssignment?,
    boundAgent: AgentSession?,
    isFocused: Boolean,
    modifier: Modifier = Modifier,
    onSelect: () -> Unit,
    onRemove: () -> Unit,
) {
    val accent = when {
        boundAgent != null -> SpatialPalette.colorFor(boundAgent.status)
        slot != null -> Color(slot.role.accentHex)
        else -> SpatialPalette.CardBorder
    }

    Row(
        modifier = modifier
            .crystalSurface(
                cornerRadius = 14.dp,
                fill = if (isFocused && slot != null) accent.copy(alpha = 0.16f) else SpatialPalette.SubCardBg,
                borderColor = if (slot != null) accent.copy(alpha = 0.65f) else SpatialPalette.CardBorder,
                borderWidth = if (isFocused && slot != null) 1.5.dp else 1.dp,
                hoverable = slot != null,
            )
            .clickable(enabled = slot != null, onClick = onSelect)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (slot == null) {
            Text(
                text = "Slot ${slotIndex + 1} · Open",
                color = SpatialPalette.TextMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = slot.role.displayName,
                    color = SpatialPalette.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = boundAgent?.status?.label ?: slot.runtime.label,
                    color = SpatialPalette.TextMuted,
                    fontSize = 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "×",
                color = SpatialPalette.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onRemove)
                    .padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun DraggableRoleCard(
    role: AgentRolePreset,
    runtime: AgentRuntimeOption,
    inOrbit: Boolean,
    onQuickAdd: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val roleColor = Color(role.accentHex)
    var cardRootOrigin by remember { mutableStateOf(Offset.Zero) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { cardRootOrigin = it.positionInRoot() }
            .crystalSurface(
                cornerRadius = 14.dp,
                fill = if (inOrbit) roleColor.copy(alpha = 0.14f) else SpatialPalette.SubCardBg,
                borderColor = if (inOrbit) roleColor.copy(alpha = 0.60f) else SpatialPalette.CardBorder,
                hoverable = !inOrbit,
            )
            .pointerInput(role, runtime, inOrbit) {
                if (!inOrbit) {
                    detectDragGestures(
                        onDragStart = { localOffset ->
                            onDragStart(cardRootOrigin + localOffset)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            onDragMove(dragAmount)
                        },
                        onDragEnd = onDragEnd,
                        onDragCancel = onDragCancel,
                    )
                }
            }
            .clickable(enabled = !inOrbit, onClick = onQuickAdd)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            modifier = Modifier
                .size(11.dp)
                .clip(CircleShape)
                .background(roleColor)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = role.displayName,
                color = SpatialPalette.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = role.shortDesc,
                color = SpatialPalette.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(
                    if (inOrbit) SpatialPalette.StatusRunning.copy(alpha = 0.16f)
                    else roleColor.copy(alpha = 0.16f)
                )
                .padding(horizontal = 9.dp, vertical = 4.dp),
        ) {
            Text(
                text = if (inOrbit) "In Orbit" else "Drag / +",
                color = if (inOrbit) SpatialPalette.StatusRunning else roleColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun CompactPaneCard(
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
            .crystalSurface(
                cornerRadius = 14.dp,
                fill = SpatialPalette.SubCardBg,
                borderColor = borderColor,
                hoverable = true,
            )
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = agent.name,
                color = SpatialPalette.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(6.dp))
            StatusBadge(status = agent.status)
        }

        Text(
            text = "${agent.role} • ${agent.model}",
            color = SpatialPalette.TextMuted,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Text(
            text = agent.pendingApproval?.command ?: agent.lastError ?: agent.currentTask,
            color = when (agent.status) {
                AgentStatus.NEEDS_APPROVAL -> SpatialPalette.StatusApproval
                AgentStatus.ERROR -> SpatialPalette.StatusError
                else -> SpatialPalette.TextSecondary
            },
            fontSize = 11.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (agent.status) {
                AgentStatus.NEEDS_APPROVAL -> {
                    Button(
                        onClick = onApprove,
                        size = ButtonDefaults.Min,
                        colors = CrystalButtons.positive(),
                    ) { Text("Approve", fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
                    Button(
                        onClick = onReject,
                        size = ButtonDefaults.Min,
                        colors = CrystalButtons.danger(),
                    ) { Text("Reject", fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
                }
                AgentStatus.ERROR -> {
                    Button(
                        onClick = onRetry,
                        size = ButtonDefaults.Min,
                        colors = CrystalButtons.primary(),
                    ) { Text("Retry", fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
                }
                AgentStatus.RUNNING -> {
                    Button(
                        onClick = onStop,
                        size = ButtonDefaults.Min,
                        colors = CrystalButtons.auxiliary(),
                    ) { Text("Pause", fontSize = 10.sp) }
                }
                AgentStatus.IDLE -> {
                    Button(
                        onClick = onStart,
                        size = ButtonDefaults.Min,
                        colors = CrystalButtons.auxiliary(),
                    ) { Text("Resume", fontSize = 10.sp) }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = onOpenPod,
                size = ButtonDefaults.Min,
                colors = CrystalButtons.auxiliary(),
            ) { Text("3D Pod", fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }

            Button(
                onClick = onPopOut,
                size = ButtonDefaults.Min,
                colors = CrystalButtons.auxiliary(),
            ) { Text("Term", fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

private fun inferRolePreset(
    agent: AgentSession,
    used: Set<AgentRolePreset>,
): AgentRolePreset {
    // Check agent name first so "Docs & Reviewer" (role "Architecture & PR Check") maps cleanly to Reviewer
    val nameLower = agent.name.lowercase()
    val roleLower = agent.role.lowercase()
    fun matchText(t: String): AgentRolePreset? = when {
        t.contains("review") || t.contains("doc") || t.contains("audit") -> AgentRolePreset.REVIEWER
        t.contains("qa") || t.contains("test") || t.contains("verify") -> AgentRolePreset.QA
        t.contains("architect") || t.contains("refactor") || t.contains("plan") -> AgentRolePreset.ARCHITECT
        t.contains("research") || t.contains("explore") -> AgentRolePreset.RESEARCHER
        t.contains("build") || t.contains("impl") || t.contains("dev") -> AgentRolePreset.BUILDER
        else -> null
    }
    val preferred = matchText(nameLower) ?: matchText(roleLower) ?: AgentRolePreset.BUILDER
    return if (preferred !in used) preferred
    else AgentRolePreset.entries.firstOrNull { it !in used } ?: preferred
}

private fun inferRuntimeOption(agent: AgentSession): AgentRuntimeOption {
    val hay = "${agent.model} ${agent.name}".lowercase()
    return when {
        hay.contains("claude") -> AgentRuntimeOption.CLAUDE
        hay.contains("codex") -> AgentRuntimeOption.CODEX
        hay.contains("hermes") -> AgentRuntimeOption.HERMES
        else -> AgentRuntimeOption.AGY
    }
}
