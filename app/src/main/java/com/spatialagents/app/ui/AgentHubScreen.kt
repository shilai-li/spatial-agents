package com.spatialagents.app.ui

import androidx.compose.foundation.background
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
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.spatialagents.app.backend.AgentRolePreset
import com.spatialagents.app.backend.AgentRuntimeOption
import com.spatialagents.app.backend.AgentSession
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.BackendMode
import com.spatialagents.app.backend.OrbitSlotAssignment
import com.spatialagents.app.backend.ProjectWorkspaceGroup
import com.spatialagents.app.backend.SwitchableAgentBackend
import com.spatialagents.app.backend.TeamOrbitHelper
import com.spatialagents.app.spatial.AbstractSculptureCatalog
import com.spatialagents.app.spatial.BotStyleController
import com.spatialagents.app.spatial.CoreSculptureController
import com.spatialagents.app.spatial.CoreSculptureOption
import com.spatialagents.app.spatial.SwarmOrbitStateController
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
    onOpenDeskOrbit: () -> Unit = {},
    onEnterRoomMode: () -> Unit = {},
) {
    val connectionState by backend.connectionState.collectAsState()
    val agents by backend.agents.collectAsState()
    val savedProfiles by backend.savedProfiles.collectAsState()
    val activeProfile by backend.activeProfile.collectAsState()
    val selectedBotStyle by BotStyleController.style.collectAsState()
    val selectedCoreStyle by CoreSculptureController.coreStyle.collectAsState()
    val showThoughtShards by CoreSculptureController.showThoughtShards.collectAsState()
    val showRoleHalos by CoreSculptureController.showRoleHalos.collectAsState()
    val showRippleBase by CoreSculptureController.showRippleBase.collectAsState()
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

    val orbitByWorkspace = remember { mutableStateMapOf<String, List<OrbitSlotAssignment?>>() }

    var orbitStageBounds by remember { mutableStateOf(Rect.Zero) }
    var draggedRole by remember { mutableStateOf<AgentRolePreset?>(null) }
    var dragRootOffset by remember { mutableStateOf(Offset.Zero) }
    val isDragHovering = draggedRole != null && orbitStageBounds.contains(dragRootOffset)

    // Drag-to-Desk state: grabbing and pulling the 3D Orbit stage outward pops it out into a
    // freestanding horizontal Volumetric Desk Sculpture you can rest right on your physical desk!
    var isDraggingOrbitOut by remember { mutableStateOf(false) }
    var orbitDragStartRoot by remember { mutableStateOf(Offset.Zero) }
    var orbitDragCurrentRoot by remember { mutableStateOf(Offset.Zero) }
    val orbitDetachReady = isDraggingOrbitOut && SwarmOrbitStateController.shouldDetachOrbitToDesk(
        dragDeltaX = orbitDragCurrentRoot.x - orbitDragStartRoot.x,
        dragDeltaY = orbitDragCurrentRoot.y - orbitDragStartRoot.y,
        outsideStageBounds = !orbitStageBounds.contains(orbitDragCurrentRoot),
    )

    val isDemoMode = connectionState.mode == BackendMode.DEMO
    val agentsById = remember(agents) { agents.associateBy { it.id } }

    val workspaceGroups = remember(agents, customWorkspacePaths) {
        TeamOrbitHelper.groupByWorkspace(agents, customWorkspacePaths)
    }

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

    // Keep the freestanding Desk Orbit Volumetric sculpture & Room Mode synchronized live
    LaunchedEffect(activeWorkspacePath, activeWorkspace?.name, currentSlots, focusedSlotIndex, isTeamRunning) {
        SwarmOrbitStateController.publish(
            workspacePath = activeWorkspacePath,
            workspaceName = activeWorkspace?.name ?: "spatial-agents",
            slots = currentSlots,
            focusedSlotIndex = focusedSlotIndex,
            isTeamRunning = isTeamRunning,
        )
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

    fun popOutOrbitPods() {
        val boundIds = filledSlots.mapNotNull { it.boundAgentId }
            .ifEmpty { workspaceAgents.take(4).map { it.id } }
        if (boundIds.isEmpty()) {
            statusBanner = "Run the team first to spawn live agents, then pop out their 3D pods."
        } else {
            boundIds.forEach { onOpenPod(it) }
            statusBanner = "Popped out ${boundIds.size} 3D bot pod(s) on the left side!"
        }
    }

    val focusedSlot = focusedSlotIndex?.let { currentSlots.getOrNull(it) }
        ?: currentSlots.firstOrNull { it != null }
    val focusedAgent = focusedSlot?.boundAgentId?.let { agentsById[it] }
        ?: workspaceAgents.firstOrNull()

    val fieldColors = SpatialPalette.textFieldColors()

    Box(modifier = Modifier.fillMaxSize()) {
        // Transparent root over native PICO OS 6.3 `materialbackground=1` Cloud Crystal Day glass
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SpatialPalette.WindowOverlayBg)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ── TOP BAR (Minimal native PICO Settings style: clean ink directly on glass) ──
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (connectionState.connected) SpatialPalette.StatusRunning
                                    else SpatialPalette.StatusApproval
                                )
                        )
                        Text(
                            text = connectionState.statusMessage,
                            color = SpatialPalette.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Right-side quiet status & quick Clear trigger (text-only until eye-focused)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = activeWorkspace?.name ?: "spatial-agents",
                        color = SpatialPalette.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    Text(
                        text = "· ${filledSlots.size}/4 in Orbit",
                        color = SpatialPalette.Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    CrystalBarDivider()
                    CrystalEyeButton(
                        label = "Clear Orbit",
                        contentColor = SpatialPalette.TextSecondary,
                        onClick = {
                            setCurrentSlots(List(TeamOrbitHelper.ORBIT_CAPACITY) { null })
                            focusedSlotIndex = null
                            statusBanner = "Cleared orbital slots for ${activeWorkspace?.name ?: activeWorkspacePath}."
                        },
                        hoverKey = "clear_orbit",
                    )
                }
            }

            // ── MAIN 3-COLUMN CLOUD CRYSTAL LAYOUT (Native PICO Settings Sidebar + Glass Cards) ─
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // LEFT SIDEBAR (228.dp): Bare translucent Cloud Crystal glass (like PICO Settings sidebar!)
                Column(
                    modifier = Modifier
                        .width(228.dp)
                        .fillMaxHeight()
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "WORKSPACES",
                            color = SpatialPalette.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${workspaceGroups.size}",
                            color = SpatialPalette.TextMuted,
                            fontSize = 11.sp,
                        )
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(workspaceGroups, key = { it.path }) { group ->
                            WorkspaceItemRow(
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

                    HorizontalDivider(color = SpatialPalette.DividerColor)

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                        CrystalEyeButton(
                            label = "+ Add Workspace",
                            contentColor = SpatialPalette.Accent,
                            fillWidth = true,
                            modifier = Modifier.fillMaxWidth(),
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
                            hoverKey = "add_workspace",
                        )
                    }
                }

                // CENTER STAGE (weight 1f): Soft Cloud Crystal card holding the live 3D Orbit + Slot Strip
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .onGloballyPositioned { orbitStageBounds = it.boundsInRoot() }
                        .crystalSurface(
                            cornerRadius = 22.dp,
                            fill = SpatialPalette.StageBg,
                            borderColor = when {
                                isDragHovering -> SpatialPalette.Accent
                                else -> SpatialPalette.CardBorder
                            },
                            borderWidth = if (isDragHovering) 1.5.dp else 0.75.dp,
                        )
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Subtle stage caption + live non-occluding Core Sculpture cycle button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = activeWorkspacePath,
                            color = SpatialPalette.TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (isDragHovering && draggedRole != null) {
                            Text(
                                text = "Drop ${draggedRole?.displayName} into 3D Orbit",
                                color = SpatialPalette.Accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        } else {
                            val activeCore = AbstractSculptureCatalog.resolveConcreteSculpture(
                                selected = selectedCoreStyle,
                                workspacePath = activeWorkspacePath,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                CrystalEyeButton(
                                    label = "✦ ${activeCore.shortLabel}",
                                    contentColor = SpatialPalette.Accent,
                                    fontSize = 11.sp,
                                    height = 28.dp,
                                    horizontalPadding = 9.dp,
                                    onClick = {
                                        val concrete = CoreSculptureOption.CONCRETE_SCULPTURES
                                        val nextIdx = (concrete.indexOf(activeCore) + 1) % concrete.size
                                        val nextCore = concrete[nextIdx]
                                        CoreSculptureController.selectCore(nextCore)
                                        statusBanner = "Core sculpture: ${nextCore.displayName}"
                                    },
                                    hoverKey = "cycle_core_sculpture",
                                )
                                CrystalBarDivider()
                                CrystalEyeButton(
                                    label = "✦ Place on Desk",
                                    contentColor = SpatialPalette.TextPrimary,
                                    fontSize = 11.sp,
                                    height = 28.dp,
                                    horizontalPadding = 9.dp,
                                    onClick = {
                                        onOpenDeskOrbit()
                                        statusBanner = "Detached 3D Orbit! Grab its bottom bar to rest it right on your desk surface."
                                    },
                                    hoverKey = "place_orbit_on_desk",
                                )
                            }
                        }
                    }

                    // Live Embedded 3D Bot Orbital Stage (grab & pull outward to detach onto your desk!)
                    var stageBoxOrigin by remember { mutableStateOf(Offset.Zero) }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .onGloballyPositioned { stageBoxOrigin = it.positionInRoot() }
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { local ->
                                        isDraggingOrbitOut = true
                                        orbitDragStartRoot = stageBoxOrigin + local
                                        orbitDragCurrentRoot = stageBoxOrigin + local
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        orbitDragCurrentRoot += dragAmount
                                    },
                                    onDragEnd = {
                                        val shouldDetach = SwarmOrbitStateController.shouldDetachOrbitToDesk(
                                            dragDeltaX = orbitDragCurrentRoot.x - orbitDragStartRoot.x,
                                            dragDeltaY = orbitDragCurrentRoot.y - orbitDragStartRoot.y,
                                            outsideStageBounds = !orbitStageBounds.contains(orbitDragCurrentRoot),
                                        )
                                        isDraggingOrbitOut = false
                                        if (shouldDetach) {
                                            onOpenDeskOrbit()
                                            statusBanner = "Detached 3D Orbit! Grab its bottom bar to set it on your desk surface."
                                        }
                                    },
                                    onDragCancel = { isDraggingOrbitOut = false },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        SwarmOrbit3DView(
                            slots = currentSlots,
                            agentsById = agentsById,
                            focusedSlotIndex = focusedSlotIndex,
                            isTeamRunning = isTeamRunning,
                            isDragHovering = isDragHovering,
                            workspacePath = activeWorkspacePath,
                            isOccluded = showHostDialog || showBotStyleDialog,
                            modifier = Modifier.fillMaxSize(),
                        )

                        if (filledSlots.isEmpty() && !isDragHovering) {
                            Text(
                                text = "Drag roles from the right into this 3D orbit, or click Auto-Fill 4-Bot Team",
                                color = SpatialPalette.TextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 8.dp),
                            )
                        }
                    }

                    // 4 Eye-Focus-Only Orbital Slot Controls (no boxes at rest; frosted capsule on gaze)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (i in 0 until TeamOrbitHelper.ORBIT_CAPACITY) {
                            val slot = currentSlots.getOrNull(i)
                            val bound = slot?.boundAgentId?.let { agentsById[it] }
                            OrbitSlotRow(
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

                    HorizontalDivider(color = SpatialPalette.DividerColor)

                    // Focused Agent Quick Action Strip (clean text on glass; capsules only on eye focus)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                                    CrystalEyeButton(
                                        label = "Approve",
                                        contentColor = SpatialPalette.StatusRunning,
                                        onClick = { coroutineScope.launch { backend.approve(focusedAgent.id) } },
                                        hoverKey = "focus_approve_${focusedAgent.id}",
                                    )
                                    CrystalEyeButton(
                                        label = "Reject",
                                        contentColor = SpatialPalette.StatusError,
                                        onClick = { coroutineScope.launch { backend.reject(focusedAgent.id) } },
                                        hoverKey = "focus_reject_${focusedAgent.id}",
                                    )
                                }
                                AgentStatus.ERROR -> {
                                    CrystalEyeButton(
                                        label = "Retry",
                                        contentColor = SpatialPalette.Accent,
                                        onClick = { coroutineScope.launch { backend.retry(focusedAgent.id) } },
                                        hoverKey = "focus_retry_${focusedAgent.id}",
                                    )
                                }
                                else -> Unit
                            }

                            CrystalEyeButton(
                                label = "3D Pod",
                                onClick = { onOpenPod(focusedAgent.id) },
                                hoverKey = "focus_pod_${focusedAgent.id}",
                            )
                            CrystalEyeButton(
                                label = "Terminal",
                                contentColor = SpatialPalette.Accent,
                                onClick = { onPopOutAgent(focusedAgent.id) },
                                hoverKey = "focus_term_${focusedAgent.id}",
                            )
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

                // RIGHT COLUMN (296.dp): Soft Cloud Crystal card with eye-focus-only tabs, runtimes & roles
                Column(
                    modifier = Modifier
                        .width(296.dp)
                        .fillMaxHeight()
                        .crystalSurface(cornerRadius = 22.dp, fill = SpatialPalette.CardBg)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Eye-focus-only Tab Switcher (PICO blue active text, no heavy track box)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CrystalEyeButton(
                            label = "Role Orbit",
                            active = rightTab == RightColumnTab.ROLE_ORBIT,
                            fillWidth = true,
                            modifier = Modifier.weight(1f),
                            onClick = { rightTab = RightColumnTab.ROLE_ORBIT },
                            hoverKey = "tab_role_orbit",
                        )
                        CrystalBarDivider()
                        CrystalEyeButton(
                            label = "Panes (${workspaceAgents.size})",
                            active = rightTab == RightColumnTab.PROJECT_PANES,
                            fillWidth = true,
                            modifier = Modifier.weight(1f),
                            onClick = { rightTab = RightColumnTab.PROJECT_PANES },
                            hoverKey = "tab_panes",
                        )
                    }

                    HorizontalDivider(color = SpatialPalette.DividerColor)

                    if (rightTab == RightColumnTab.ROLE_ORBIT) {
                        // Eye-focus-only CLI Runtime row (active in PICO blue #2563EB, no permanent pill boxes)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "AGENT CLI RUNTIME",
                                color = SpatialPalette.TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                for (rt in AgentRuntimeOption.entries) {
                                    CrystalEyeButton(
                                        label = rt.label,
                                        active = rt == selectedRuntime,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        height = 30.dp,
                                        horizontalPadding = 8.dp,
                                        fillWidth = true,
                                        modifier = Modifier.weight(1f),
                                        onClick = { selectedRuntime = rt },
                                        hoverKey = "rt_${rt.cliName}",
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = SpatialPalette.DividerColor)

                        // Draggable / Tappable Role Rows (ghost-on-glass; capsule revealed only on eye gaze)
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(AgentRolePreset.entries, key = { it.id }) { role ->
                                val alreadyInOrbit = currentSlots.any { it?.role == role }
                                DraggableRoleRow(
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

                        HorizontalDivider(color = SpatialPalette.DividerColor)

                        CrystalEyeButton(
                            label = "✦ Auto-Fill 4-Bot Team",
                            contentColor = SpatialPalette.Accent,
                            fontSize = 13.sp,
                            height = 38.dp,
                            fillWidth = true,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val filled = TeamOrbitHelper.autoFillFourTeam(currentSlots, selectedRuntime)
                                setCurrentSlots(filled)
                                focusedSlotIndex = 0
                                statusBanner = "Auto-filled 4-bot team (${selectedRuntime.label}) in 3D orbit!"
                            },
                            hoverKey = "auto_fill_team",
                        )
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
                                    fontSize = 12.sp,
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

            // ── BOTTOM SHARED MISSION BAR (Soft Cloud Crystal glass row) ──────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .crystalSurface(cornerRadius = 20.dp, fill = SpatialPalette.CardBg)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Mission",
                    color = SpatialPalette.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )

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

                CrystalBarDivider()

                CrystalEyeButton(
                    label = if (isLaunchingTeam) "Launching…" else "▶ Run Team Together",
                    contentColor = SpatialPalette.StatusRunning,
                    fontSize = 13.sp,
                    height = 36.dp,
                    horizontalPadding = 14.dp,
                    onClick = {
                        if (isLaunchingTeam) return@CrystalEyeButton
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
                    hoverKey = "run_team_together",
                )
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
                        fill = SpatialPalette.HoverCapsuleBg,
                        borderColor = roleColor,
                        borderWidth = 1.2.dp,
                    )
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(roleColor)
                )
                Text(
                    text = "${role.displayName} (${selectedRuntime.label})",
                    color = SpatialPalette.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // Floating Cloud Crystal Drag Ghost Pill (dragging the 3D Orbit outward onto the Desk!)
        if (isDraggingOrbitOut) {
            Row(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (orbitDragCurrentRoot.x - 135f).roundToInt(),
                            y = (orbitDragCurrentRoot.y - 26f).roundToInt(),
                        )
                    }
                    .crystalSurface(
                        cornerRadius = 999.dp,
                        fill = SpatialPalette.HoverCapsuleBg,
                        borderColor = if (orbitDetachReady) SpatialPalette.Accent else SpatialPalette.CardBorder,
                        borderWidth = if (orbitDetachReady) 1.5.dp else 1.dp,
                    )
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(if (orbitDetachReady) SpatialPalette.Accent else SpatialPalette.TextMuted)
                )
                Text(
                    text = if (orbitDetachReady) {
                        "✦ Release to place 3D Orbit on Desk"
                    } else {
                        "Pull outward to detach 3D Orbit…"
                    },
                    color = if (orbitDetachReady) SpatialPalette.Accent else SpatialPalette.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // Floating Cloud Crystal Bottom Control Bar anchored strictly BELOW the window edge
        HubControlAugment(
            isDemoMode = isDemoMode,
            connected = connectionState.connected,
            hostLabel = activeProfile?.displayLabel(),
            botStyleLabel = selectedBotStyle.shortLabel,
            orbitCount = filledSlots.size,
            onSelectDemo = { if (!isDemoMode) backend.switchToDemo() },
            onSelectLiveSsh = {
                val profile = activeProfile
                if (profile != null && profile.isValid()) {
                    if (isDemoMode) backend.connectLive(profile)
                } else {
                    showHostDialog = true
                }
            },
            onHostClick = { showHostDialog = true },
            onBotStyleClick = { showBotStyleDialog = true },
            onPopOutPodsClick = { popOutOrbitPods() },
            onRoomModeClick = onEnterRoomMode,
        )

        if (showBotStyleDialog) {
            BotStylePickerDialog(
                selectedStyle = selectedBotStyle,
                selectedCoreSculpture = selectedCoreStyle,
                showThoughtShards = showThoughtShards,
                showRoleHalos = showRoleHalos,
                showRippleBase = showRippleBase,
                onSelect = { style ->
                    BotStyleController.select(style)
                    statusBanner = "Switched 3D bot style to ${style.displayName}."
                },
                onSelectCoreSculpture = { core ->
                    CoreSculptureController.selectCore(core)
                    statusBanner = "Workspace core sculpture: ${core.displayName}."
                },
                onToggleThoughtShards = { CoreSculptureController.toggleThoughtShards() },
                onToggleRoleHalos = { CoreSculptureController.toggleRoleHalos() },
                onToggleRippleBase = { CoreSculptureController.toggleRippleBase() },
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
private fun WorkspaceItemRow(
    group: ProjectWorkspaceGroup,
    selected: Boolean,
    orbitCount: Int,
    onClick: () -> Unit,
) {
    // Matches PICO Settings sidebar rows: bare ink on glass at rest, crisp frosted-white capsule when
    // selected or eye-focused!
    CrystalEyeItemContainer(
        selected = selected,
        showSelectedCapsule = true,
        cornerRadius = 18.dp,
        hoverKey = "ws_${group.path}",
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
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
                            .background(
                                when {
                                    group.needsApprovalCount > 0 -> SpatialPalette.StatusApproval
                                    selected -> SpatialPalette.Accent
                                    else -> SpatialPalette.StatusRunning
                                }
                            )
                    )
                    Text(
                        text = group.name,
                        color = if (selected) SpatialPalette.Accent else SpatialPalette.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = if (group.needsApprovalCount > 0) {
                        "${group.needsApprovalCount} gate"
                    } else {
                        "${group.agents.size}"
                    },
                    color = if (group.needsApprovalCount > 0) {
                        SpatialPalette.StatusApproval
                    } else SpatialPalette.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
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
                    text = "$orbitCount/4 in orbit",
                    color = SpatialPalette.Accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun OrbitSlotRow(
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
        else -> SpatialPalette.TextMuted
    }

    CrystalEyeItemContainer(
        selected = isFocused && slot != null,
        showSelectedCapsule = false,
        enabled = slot != null,
        cornerRadius = 16.dp,
        hoverKey = "slot_${slotIndex}_${slot?.role?.id}",
        modifier = modifier,
        onClick = onSelect,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 7.dp),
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
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = slot.role.displayName,
                        color = if (isFocused) SpatialPalette.Accent else SpatialPalette.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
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
                CrystalEyeCloseButton(
                    onClick = onRemove,
                    hoverKey = "slot_close_$slotIndex",
                )
            }
        }
    }
}

@Composable
private fun DraggableRoleRow(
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

    CrystalEyeItemContainer(
        selected = inOrbit,
        showSelectedCapsule = false,
        enabled = !inOrbit,
        cornerRadius = 16.dp,
        hoverKey = "role_${role.id}_$inOrbit",
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { cardRootOrigin = it.positionInRoot() }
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
            },
        onClick = onQuickAdd,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(roleColor)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = role.displayName,
                    color = if (inOrbit) SpatialPalette.Accent else SpatialPalette.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = if (inOrbit) FontWeight.SemiBold else FontWeight.Medium,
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
            Text(
                text = if (inOrbit) "In Orbit" else "+ Add",
                color = if (inOrbit) SpatialPalette.StatusRunning else SpatialPalette.Accent,
                fontSize = 11.sp,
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .crystalSurface(cornerRadius = 16.dp, fill = SpatialPalette.SubCardBg)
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
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (agent.status) {
                AgentStatus.NEEDS_APPROVAL -> {
                    CrystalEyeButton(
                        label = "Approve",
                        contentColor = SpatialPalette.StatusRunning,
                        fontSize = 11.sp,
                        height = 28.dp,
                        horizontalPadding = 8.dp,
                        onClick = onApprove,
                        hoverKey = "pane_app_${agent.id}",
                    )
                    CrystalEyeButton(
                        label = "Reject",
                        contentColor = SpatialPalette.StatusError,
                        fontSize = 11.sp,
                        height = 28.dp,
                        horizontalPadding = 8.dp,
                        onClick = onReject,
                        hoverKey = "pane_rej_${agent.id}",
                    )
                }
                AgentStatus.ERROR -> {
                    CrystalEyeButton(
                        label = "Retry",
                        contentColor = SpatialPalette.Accent,
                        fontSize = 11.sp,
                        height = 28.dp,
                        horizontalPadding = 8.dp,
                        onClick = onRetry,
                        hoverKey = "pane_ret_${agent.id}",
                    )
                }
                AgentStatus.RUNNING -> {
                    CrystalEyeButton(
                        label = "Pause",
                        contentColor = SpatialPalette.TextSecondary,
                        fontSize = 11.sp,
                        height = 28.dp,
                        horizontalPadding = 8.dp,
                        onClick = onStop,
                        hoverKey = "pane_stop_${agent.id}",
                    )
                }
                AgentStatus.IDLE -> {
                    CrystalEyeButton(
                        label = "Resume",
                        contentColor = SpatialPalette.Accent,
                        fontSize = 11.sp,
                        height = 28.dp,
                        horizontalPadding = 8.dp,
                        onClick = onStart,
                        hoverKey = "pane_start_${agent.id}",
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            CrystalEyeButton(
                label = "3D Pod",
                fontSize = 11.sp,
                height = 28.dp,
                horizontalPadding = 8.dp,
                onClick = onOpenPod,
                hoverKey = "pane_pod_${agent.id}",
            )
            CrystalEyeButton(
                label = "Term",
                contentColor = SpatialPalette.Accent,
                fontSize = 11.sp,
                height = 28.dp,
                horizontalPadding = 8.dp,
                onClick = onPopOut,
                hoverKey = "pane_term_${agent.id}",
            )
        }
    }
}

private fun inferRolePreset(
    agent: AgentSession,
    used: Set<AgentRolePreset>,
): AgentRolePreset {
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
