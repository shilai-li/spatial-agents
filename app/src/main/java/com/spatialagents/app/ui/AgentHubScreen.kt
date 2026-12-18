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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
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
import com.spatialagents.app.backend.AccountQuotaController
import com.spatialagents.app.backend.AgentRolePreset
import com.spatialagents.app.backend.AgentRuntimeOption
import com.spatialagents.app.backend.AgentSession
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.BackendMode
import com.spatialagents.app.backend.DemoTourPhase
import com.spatialagents.app.backend.DemoTourState
import com.spatialagents.app.backend.GuidedDemoScript
import com.spatialagents.app.backend.LowQuotaPolicy
import com.spatialagents.app.backend.ModelProviderCatalog
import com.spatialagents.app.backend.OrbitSlotAssignment
import com.spatialagents.app.backend.ProjectWorkspaceGroup
import com.spatialagents.app.backend.QuotaHealth
import com.spatialagents.app.backend.SwitchableAgentBackend
import com.spatialagents.app.backend.TeamOrbitHelper
import com.spatialagents.app.spatial.AbstractSculptureCatalog
import com.spatialagents.app.spatial.BotStyleCatalog
import com.spatialagents.app.spatial.BotStyleController
import com.spatialagents.app.spatial.CoreSculptureController
import com.spatialagents.app.spatial.CoreSculptureOption
import com.spatialagents.app.spatial.NeuralChoreographyController
import com.spatialagents.app.spatial.OrbitFreeDragMath
import com.spatialagents.app.spatial.OrbitFreePose
import com.spatialagents.app.spatial.RgbColor
import com.spatialagents.app.spatial.SpatialLaunchAnimator
import com.spatialagents.app.spatial.SwarmOrbitStateController
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class RightColumnTab {
    ROLE_ORBIT,
    PROJECT_PANES,
}

private data class ModelPickerTarget(val slotIndex: Int?)

@Composable
fun AgentHubScreen(
    backend: SwitchableAgentBackend,
    onPopOutAgent: (String) -> Unit,
    onOpenDeskOrbit: () -> Unit = {},
    onOpenAccountQuota: () -> Unit = {},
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
    val liveWireMessage by NeuralChoreographyController.liveMessage.collectAsState()
    val quotaState by AccountQuotaController.state.collectAsState()
    val deskSwitchRequest by SwarmOrbitStateController.runtimeSwitchRequest.collectAsState()
    val coroutineScope = rememberCoroutineScope()
    var isRunningStoryDemo by remember { mutableStateOf(false) }
    var storyDemoJob by remember { mutableStateOf<Job?>(null) }
    var demoTourJob by remember { mutableStateOf<Job?>(null) }
    var demoTourState by remember { mutableStateOf(DemoTourState()) }

    // ~1.20s non-blank Spatial Launch Choreography (vsync-locked, replayable via ↺ Launch or ▶ Demo)
    var sceneReady by remember { mutableStateOf(false) }
    var launchReplaySeq by remember { mutableIntStateOf(0) }
    var launchElapsedSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        delay(400L)
        if (!sceneReady) sceneReady = true
    }
    LaunchedEffect(sceneReady, launchReplaySeq) {
        if (!sceneReady) return@LaunchedEffect
        launchElapsedSec = 0f
        var startNs = 0L
        while (launchElapsedSec < SpatialLaunchAnimator.LAUNCH_DURATION_SEC) {
            withFrameNanos { frameNs ->
                if (startNs == 0L) startNs = frameNs
                val elapsed = (frameNs - startNs) / 1_000_000_000f
                launchElapsedSec = elapsed.coerceIn(0f, SpatialLaunchAnimator.LAUNCH_DURATION_SEC)
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            demoTourJob?.cancel()
            storyDemoJob?.cancel()
        }
    }
    val launchFrame = SpatialLaunchAnimator.evaluate(launchElapsedSec)
    val density = LocalDensity.current

    var showHostDialog by remember { mutableStateOf(false) }
    var showBotStyleDialog by remember { mutableStateOf(false) }
    var showWorkspaceDialog by remember { mutableStateOf(false) }
    var modelPickerTarget by remember { mutableStateOf<ModelPickerTarget?>(null) }
    var pausedLowQuotaSlots by remember { mutableStateOf(setOf<String>()) }
    var customWorkspacePaths by remember { mutableStateOf(listOf<String>()) }
    var selectedWorkspacePath by remember { mutableStateOf("") }
    var selectedRuntime by remember { mutableStateOf(AgentRuntimeOption.AGY) }
    var selectedProviderByRuntime by remember { mutableStateOf<Map<AgentRuntimeOption, String?>>(emptyMap()) }
    var selectedModelByRuntime by remember { mutableStateOf<Map<AgentRuntimeOption, String?>>(emptyMap()) }
    val selectedProvider = selectedProviderByRuntime[selectedRuntime]
    val selectedModel = selectedModelByRuntime[selectedRuntime]
    var rightTab by remember { mutableStateOf(RightColumnTab.ROLE_ORBIT) }
    var missionGoal by remember { mutableStateOf("Build & verify feature end-to-end with tests and spatial UX review") }
    var isLaunchingTeam by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf("Drag roles into the 3D orbit (or tap +) to assemble a 4-bot team.") }
    var focusedSlotIndex by remember { mutableStateOf<Int?>(null) }

    val orbitByWorkspace = remember { mutableStateMapOf<String, List<OrbitSlotAssignment?>>() }
    val orbitClearEpochByWorkspace = remember { mutableStateMapOf<String, Int>() }

    var orbitStageBounds by remember { mutableStateOf(Rect.Zero) }
    var draggedRole by remember { mutableStateOf<AgentRolePreset?>(null) }
    var dragRootOffset by remember { mutableStateOf(Offset.Zero) }
    val isDragHovering = draggedRole != null && orbitStageBounds.contains(dragRootOffset)

    // Direct 3D free-placement pose: grab & move the live 3D Orbit anywhere in X/Y/Z without spawning another window!
    var orbitFreePose by remember { mutableStateOf(OrbitFreePose()) }
    var isReturningOrbit by remember { mutableStateOf(false) }
    LaunchedEffect(isReturningOrbit) {
        if (!isReturningOrbit) return@LaunchedEffect
        while (orbitFreePose.isDisplaced) {
            withFrameNanos {
                orbitFreePose = OrbitFreeDragMath.stepTowardHome(orbitFreePose, factor = 0.18f)
            }
        }
        orbitFreePose = OrbitFreePose()
        isReturningOrbit = false
    }

    val isDemoMode = connectionState.mode == BackendMode.DEMO
    val agentsById = remember(agents) { agents.associateBy { it.id } }

    // Reset stale orbit assignments whenever switching between Demo Mode and Live SSH
    LaunchedEffect(connectionState.mode) {
        orbitByWorkspace.clear()
        orbitClearEpochByWorkspace.clear()
        focusedSlotIndex = null
        selectedWorkspacePath = ""
    }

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
    val activeWorkspacePath = activeWorkspace?.path ?: if (isDemoMode) "~/Projects/spatial-agents" else "~"
    val workspaceAgents = activeWorkspace?.agents ?: emptyList()

    LaunchedEffect(activeWorkspacePath, workspaceAgents, isDemoMode) {
        if (activeWorkspacePath.isNotBlank() && !orbitByWorkspace.containsKey(activeWorkspacePath)) {
            if (isDemoMode) {
                val seeded = MutableList<OrbitSlotAssignment?>(TeamOrbitHelper.ORBIT_CAPACITY) { null }
                val usedRoles = mutableSetOf<AgentRolePreset>()
                val usedAssets = mutableSetOf(BotStyleCatalog.resolveOrchestratorAssetPath(selectedBotStyle))
                for ((idx, agent) in workspaceAgents.take(TeamOrbitHelper.ORBIT_CAPACITY).withIndex()) {
                    val role = inferRolePreset(agent, usedRoles)
                    usedRoles.add(role)
                    val botAsset = BotStyleCatalog.resolveUniqueSubagentAssetPath(
                        selectedStyle = selectedBotStyle,
                        role = role,
                        usedAssets = usedAssets,
                        agentId = agent.id,
                        agentName = agent.name,
                        agentRole = agent.role,
                    )
                    val botDisplay = BotStyleCatalog.optionForAssetPath(botAsset)
                        ?.let { BotStyleCatalog.cleanBotDisplayName(it) }
                        ?: role.displayName
                    seeded[idx] = OrbitSlotAssignment(
                        slotIndex = idx,
                        role = role,
                        runtime = inferRuntimeOption(agent),
                        boundAgentId = agent.id,
                        botName = botDisplay,
                        botAssetPath = botAsset,
                    )
                }
                orbitByWorkspace[activeWorkspacePath] = seeded
                if (focusedSlotIndex == null && seeded.any { it != null }) {
                    focusedSlotIndex = seeded.indexOfFirst { it != null }
                }
            } else {
                // Default Live SSH = ONLY the 1 Center Orchestrator (0 outer subagents).
                // Existing unrelated SSH terminals remain accessible in Panes (N).
                orbitByWorkspace[activeWorkspacePath] = List(TeamOrbitHelper.ORBIT_CAPACITY) { null }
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

    val activeRuntimes = remember(filledSlots) {
        filledSlots.map { it.runtime }.ifEmpty { AgentRuntimeOption.entries }
    }
    val worstQuotaHealth = remember(quotaState, activeRuntimes) {
        quotaState.worstHealth(activeRuntimes)
    }
    val rawLowQuotaSlotIndex = remember(currentSlots, quotaState) {
        currentSlots.indexOfFirst { slot ->
            if (slot == null) false
            else {
                val h = quotaState.healthFor(slot.runtime)
                h == QuotaHealth.CRITICAL || h == QuotaHealth.EXHAUSTED
            }
        }.takeIf { it >= 0 } ?: -2
    }
    val activeLowQuotaSlotIndex = remember(rawLowQuotaSlotIndex, currentSlots, pausedLowQuotaSlots, activeWorkspacePath) {
        if (rawLowQuotaSlotIndex < 0) {
            -2
        } else {
            val slot = currentSlots.getOrNull(rawLowQuotaSlotIndex)
            val key = "$activeWorkspacePath:$rawLowQuotaSlotIndex:${slot?.runtime?.cliName}"
            if (key in pausedLowQuotaSlots) -2 else rawLowQuotaSlotIndex
        }
    }

    // Clear manually paused low-quota suppressions whenever quota presets/levels change
    LaunchedEffect(quotaState.providers) {
        pausedLowQuotaSlots = emptySet()
    }

    // Sync runtime switches initiated from the freestanding Desk Orbit lip bar or Account Quota recovery strip
    LaunchedEffect(deskSwitchRequest?.seq) {
        val req = deskSwitchRequest ?: return@LaunchedEffect
        val existing = orbitByWorkspace[req.workspacePath] ?: return@LaunchedEffect
        val updated = existing.mapIndexed { idx, slot ->
            when {
                slot == null -> null
                req.fromRuntime != null && slot.runtime == req.fromRuntime ->
                    slot.copy(runtime = req.newRuntime, provider = null, model = null)
                idx == req.slotIndex ->
                    slot.copy(runtime = req.newRuntime, provider = null, model = null)
                else -> slot
            }
        }
        orbitByWorkspace[req.workspacePath] = updated
    }

    // Auto-Fallback guardrail: automatically migrate critical/exhausted slots to the healthiest provider
    LaunchedEffect(rawLowQuotaSlotIndex, quotaState.policy, quotaState.providers, activeWorkspacePath) {
        if (rawLowQuotaSlotIndex >= 0 && quotaState.policy == LowQuotaPolicy.AUTO_FALLBACK) {
            val slot = currentSlots.getOrNull(rawLowQuotaSlotIndex) ?: return@LaunchedEffect
            val currentQuota = quotaState.quotaFor(slot.runtime)
            val best = quotaState.bestFallback(slot.runtime) ?: return@LaunchedEffect
            if (best.remainingPercent > currentQuota.remainingPercent) {
                val updated = currentSlots.mapIndexed { idx, s ->
                    if (idx == rawLowQuotaSlotIndex && s != null) {
                        s.copy(runtime = best.runtime, provider = null, model = null)
                    } else {
                        s
                    }
                }
                orbitByWorkspace[activeWorkspacePath] = updated
                statusBanner = "Auto-switched ${slot.role.displayName} from ${slot.runtime.label} → ${best.runtime.label} (${best.remainingPercent}% left)."
                NeuralChoreographyController.firePulse(
                    fromSlot = -1,
                    toSlot = rawLowQuotaSlotIndex,
                    routeLabel = "Orchestrator ──⚡──▶ ${slot.role.displayName}",
                    message = "auto-fallback → ${best.runtime.label} (${best.remainingPercent}%)",
                    accentRgb = RgbColor(0.10f, 0.94f, 0.52f),
                    accentHex = 0xFF16A34AL,
                )
            }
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

    fun assignUniqueRoleSlot(
        current: List<OrbitSlotAssignment?>,
        role: AgentRolePreset,
    ): Pair<List<OrbitSlotAssignment?>, Int> {
        val usedAssets = mutableSetOf(BotStyleCatalog.resolveOrchestratorAssetPath(selectedBotStyle))
        for (existing in current) {
            if (existing != null) {
                val existingAsset = existing.botAssetPath ?: BotStyleCatalog.resolveUniqueSubagentAssetPath(
                    selectedStyle = selectedBotStyle,
                    role = existing.role,
                    usedAssets = usedAssets,
                )
                usedAssets.add(existingAsset)
            }
        }
        val botAsset = BotStyleCatalog.resolveUniqueSubagentAssetPath(
            selectedStyle = selectedBotStyle,
            role = role,
            usedAssets = usedAssets,
        )
        val botDisplay = BotStyleCatalog.optionForAssetPath(botAsset)
            ?.let { BotStyleCatalog.cleanBotDisplayName(it) }
            ?: role.displayName
        return TeamOrbitHelper.assignRoleToOrbit(
            current = current,
            role = role,
            runtime = selectedRuntime,
            provider = selectedProvider,
            model = selectedModel,
            botName = botDisplay,
            botAssetPath = botAsset,
        )
    }

    fun addRoleToOrbit(role: AgentRolePreset) {
        val wasAlreadyPresent = currentSlots.any { it?.role == role }
        val (updated, assignedIdx) = assignUniqueRoleSlot(currentSlots, role)
        if (assignedIdx >= 0) {
            setCurrentSlots(updated)
            focusedSlotIndex = assignedIdx
            val targetSlot = updated[assignedIdx]!!
            val botDisplay = targetSlot.botName ?: role.displayName
            val assignedSummary = TeamOrbitHelper.formatSlotRuntimeSummary(targetSlot)
            NeuralChoreographyController.firePulse(
                fromSlot = -1,
                toSlot = assignedIdx,
                routeLabel = "Orchestrator ──⚡──▶ $botDisplay",
                message = "spawn & wire ${role.displayName.lowercase()} ($assignedSummary)",
                accentRgb = RgbColor(0.10f, 0.94f, 0.52f),
                accentHex = 0xFF16A34AL,
            )
            if (!wasAlreadyPresent && !isDemoMode && connectionState.connected) {
                val targetWorkspace = activeWorkspacePath
                val spawnEpoch = orbitClearEpochByWorkspace[targetWorkspace] ?: 0
                val paneSlug = TeamOrbitHelper.sanitizeBotPaneName(botDisplay)
                statusBanner = "Opening pane '$paneSlug' for $botDisplay (${role.displayName})…"
                coroutineScope.launch {
                    backend.ensureAgentPane(
                        workspacePath = targetWorkspace,
                        slot = targetSlot,
                        paneName = paneSlug,
                        botDisplayName = botDisplay,
                    ).onSuccess { session ->
                        val currentEpoch = orbitClearEpochByWorkspace[targetWorkspace] ?: 0
                        if (currentEpoch != spawnEpoch) {
                            // Clear Orbit was clicked while this spawn was in flight — close stale pane immediately
                            backend.closeOrbitSubagentPanes(targetWorkspace, listOf(session.id))
                            return@onSuccess
                        }
                        val latest = orbitByWorkspace[targetWorkspace]
                        if (latest != null && latest.getOrNull(assignedIdx)?.role == role) {
                            val updatedWithBound = latest.mapIndexed { idx, s ->
                                if (idx == assignedIdx && s != null) {
                                    s.copy(boundAgentId = session.id)
                                } else {
                                    s
                                }
                            }
                            orbitByWorkspace[targetWorkspace] = updatedWithBound
                            val resolvedWs = TeamOrbitHelper.normalizePath(session.workspace)
                            if (targetWorkspace == "~" && resolvedWs.isNotEmpty() && resolvedWs != "~") {
                                if (orbitByWorkspace[resolvedWs]?.none { it != null } != false) {
                                    orbitByWorkspace[resolvedWs] = updatedWithBound
                                }
                                selectedWorkspacePath = resolvedWs
                            }
                        }
                        statusBanner = "Opened pane '${session.name}' for $botDisplay (${role.displayName})."
                    }.onFailure { err ->
                        val currentEpoch = orbitClearEpochByWorkspace[targetWorkspace] ?: 0
                        if (currentEpoch == spawnEpoch) {
                            statusBanner = "Added $botDisplay (pane not opened: ${err.message ?: "SSH error"})."
                        }
                    }
                }
            } else {
                statusBanner = "Orchestrator grew neural wire to $botDisplay · ${role.displayName} ($assignedSummary) in Slot ${assignedIdx + 1}."
            }
        } else {
            statusBanner = "All 4 specialist slots are wired. Remove a bot or click Clear to solo."
        }
    }

    fun replaySpatialLaunch() {
        launchElapsedSec = 0f
        launchReplaySeq++
        statusBanner = "Replaying 1.20 s Spatial Launch choreography."
    }

    fun stopGuidedDemo(restoreBanner: Boolean = false) {
        demoTourJob?.cancel()
        demoTourJob = null
        demoTourState = DemoTourState()
        if (restoreBanner) {
            statusBanner = "Guided tour stopped — you have full control."
        }
    }

    fun startGuidedDemo() {
        if (!isDemoMode) return
        storyDemoJob?.cancel()
        storyDemoJob = null
        isRunningStoryDemo = false
        demoTourJob?.cancel()

        demoTourJob = coroutineScope.launch {
            try {
                var builderAgentId: String? = null
                for (step in GuidedDemoScript.steps) {
                    demoTourState = DemoTourState(isRunning = true, activeStep = step)
                    statusBanner = step.caption

                    when (step.phase) {
                        DemoTourPhase.LAUNCH_AND_DELEGATE -> {
                            launchElapsedSec = 0f
                            launchReplaySeq++
                            var next = List<OrbitSlotAssignment?>(TeamOrbitHelper.ORBIT_CAPACITY) { null }
                            val existingBuilder = workspaceAgents.firstOrNull {
                                it.role.contains("builder", ignoreCase = true) ||
                                    it.name.contains("builder", ignoreCase = true) ||
                                    it.name.contains("architect", ignoreCase = true)
                            }
                            val existingQa = workspaceAgents.firstOrNull {
                                it.id != existingBuilder?.id && (
                                    it.role.contains("qa", ignoreCase = true) ||
                                        it.name.contains("qa", ignoreCase = true)
                                    )
                            }
                            next = TeamOrbitHelper.assignRoleToOrbit(
                                next,
                                AgentRolePreset.ARCHITECT,
                                AgentRuntimeOption.CODEX,
                            ).first
                            next = TeamOrbitHelper.assignRoleToOrbit(
                                next,
                                AgentRolePreset.BUILDER,
                                AgentRuntimeOption.CLAUDE,
                            ).first
                            next = TeamOrbitHelper.assignRoleToOrbit(
                                next,
                                AgentRolePreset.QA,
                                AgentRuntimeOption.AGY,
                            ).first
                            next = next.map { slot ->
                                when (slot?.role) {
                                    AgentRolePreset.BUILDER -> slot.copy(boundAgentId = existingBuilder?.id)
                                    AgentRolePreset.QA -> slot.copy(boundAgentId = existingQa?.id)
                                    else -> slot
                                }
                            }
                            setCurrentSlots(next)
                            focusedSlotIndex = 1
                            listOf(0 to "Architect", 1 to "Builder", 2 to "QA Tester").forEachIndexed { idx, (slotIdx, roleName) ->
                                if (idx > 0) delay(280L)
                                NeuralChoreographyController.firePulse(
                                    fromSlot = -1,
                                    toSlot = slotIdx,
                                    routeLabel = "Orchestrator ──⚡──▶ $roleName",
                                    message = "delegating spatial demo task",
                                    accentRgb = RgbColor(0.10f, 0.94f, 0.52f),
                                    accentHex = 0xFF16A34AL,
                                )
                            }
                        }

                        DemoTourPhase.TRIGGER_APPROVAL -> {
                            val slotsNow = orbitByWorkspace[activeWorkspacePath] ?: currentSlots
                            val builderSlotIdx = slotsNow.indexOfFirst { it?.role == AgentRolePreset.BUILDER }
                            var targetId = slotsNow.getOrNull(builderSlotIdx)?.boundAgentId
                            if (targetId == null) {
                                val activeSlots = slotsNow.filterNotNull()
                                val launched = backend.launchTeam(
                                    workspacePath = activeWorkspacePath,
                                    slots = activeSlots,
                                    sharedGoal = missionGoal,
                                ).getOrNull().orEmpty()
                                val rebound = slotsNow.map { slot ->
                                    val match = launched.firstOrNull { it.role.equals(slot?.role?.displayName, ignoreCase = true) }
                                    if (slot != null && match != null) slot.copy(boundAgentId = match.id) else slot
                                }
                                setCurrentSlots(rebound)
                                targetId = rebound.getOrNull(builderSlotIdx)?.boundAgentId ?: launched.firstOrNull()?.id
                            }
                            builderAgentId = backend.triggerDemoApproval(targetId) ?: targetId
                            if (builderSlotIdx >= 0) focusedSlotIndex = builderSlotIdx
                        }

                        DemoTourPhase.OPEN_QUOTA_LOW -> {
                            onOpenAccountQuota()
                            AccountQuotaController.setPolicy(LowQuotaPolicy.PAUSE_AND_ASK)
                            AccountQuotaController.applyClaudeExhaustedPreset()
                        }

                        DemoTourPhase.OPEN_TERMINAL -> {
                            AccountQuotaController.applyHealthyPreset()
                            val id = builderAgentId
                                ?: backend.agents.value.firstOrNull { it.status == AgentStatus.NEEDS_APPROVAL }?.id
                                ?: workspaceAgents.firstOrNull()?.id
                            if (id != null) {
                                onPopOutAgent(id)
                            }
                        }

                        DemoTourPhase.APPROVE_CELEBRATE -> {
                            val id = builderAgentId
                                ?: backend.agents.value.firstOrNull { it.status == AgentStatus.NEEDS_APPROVAL }?.id
                                ?: workspaceAgents.firstOrNull()?.id
                            if (id != null) {
                                backend.approve(id)
                            }
                            NeuralChoreographyController.triggerCelebration("Approved Builder!")
                        }

                        DemoTourPhase.OPEN_DESK_ORBIT -> {
                            onOpenDeskOrbit()
                        }

                        DemoTourPhase.COMPLETE -> Unit
                    }

                    delay(step.holdMs)
                }
            } finally {
                demoTourState = DemoTourState()
                demoTourJob = null
            }
        }
    }

    fun runNeuralStoryDemo() {
        if (isRunningStoryDemo) return
        stopGuidedDemo()
        storyDemoJob = coroutineScope.launch {
            isRunningStoryDemo = true
            // 1. Minimal 1-bot Solo Orchestrator
            setCurrentSlots(List(TeamOrbitHelper.ORBIT_CAPACITY) { null })
            focusedSlotIndex = null
            statusBanner = "Story 1/4: Minimal 1-bot config — Solo Orchestrator awake at center."
            NeuralChoreographyController.publishMessage(
                routeLabel = "★ Center Orchestrator",
                body = "analyzing workspace — spawning 2 specialists…",
                accentHex = 0xFF2563EBL,
            )
            delay(1800L)

            // 2. Dynamically grow 2 neural wires (Builder + QA Tester)
            var next = List<OrbitSlotAssignment?>(TeamOrbitHelper.ORBIT_CAPACITY) { null }
            next = TeamOrbitHelper.assignRoleToOrbit(next, AgentRolePreset.BUILDER, selectedRuntime).first
            next = TeamOrbitHelper.assignRoleToOrbit(next, AgentRolePreset.QA, selectedRuntime).first
            setCurrentSlots(next)
            focusedSlotIndex = 0
            statusBanner = "Story 2/4: Orchestrator grew neural wires to Builder & QA Tester!"
            NeuralChoreographyController.firePulse(
                fromSlot = -1,
                toSlot = 0,
                routeLabel = "Orchestrator ──⚡──▶ Builder",
                message = "implement spatial feature & prepare PR",
                accentRgb = RgbColor(0.10f, 0.94f, 0.52f),
                accentHex = 0xFF16A34AL,
            )
            delay(1100L)
            NeuralChoreographyController.firePulse(
                fromSlot = -1,
                toSlot = 1,
                routeLabel = "Orchestrator ──⚡──▶ QA Tester",
                message = "prepare headset & gradle verification suite",
                accentRgb = RgbColor(0.10f, 0.94f, 0.52f),
                accentHex = 0xFF16A34AL,
            )
            delay(1500L)

            // 3. Peer-to-peer synapse wire between Builder and QA
            statusBanner = "Story 3/4: Builder opened peer synapse wire directly to QA Tester!"
            NeuralChoreographyController.firePulse(
                fromSlot = 0,
                toSlot = 1,
                routeLabel = "Builder ──⚡──▶ QA Tester",
                message = "code compiled — run integration checks",
                accentRgb = RgbColor(0.10f, 0.94f, 0.52f),
                accentHex = 0xFF16A34AL,
            )
            delay(1800L)

            // 4. Launch team -> Builder hits live NEEDS_APPROVAL gate & steps forward!
            val launchSlots = next.filterNotNull()
            val result = backend.launchTeam(
                workspacePath = activeWorkspacePath,
                slots = launchSlots,
                sharedGoal = missionGoal,
            )
            result.onSuccess { spawned ->
                val rebound = next.mapIndexed { idx, slot ->
                    val spawnedIdx = launchSlots.indexOfFirst { it.slotIndex == idx }
                    val session = spawned.getOrNull(spawnedIdx)
                    if (slot != null && session != null) slot.copy(boundAgentId = session.id) else slot
                }
                setCurrentSlots(rebound)
                focusedSlotIndex = 0
                statusBanner = "Story 4/4: Builder stepped forward with amber wire — tap Approve to celebrate!"
                NeuralChoreographyController.publishMessage(
                    routeLabel = "⚠ Builder ──⚡──▶ You",
                    body = "decision required — tap Approve below!",
                    accentHex = 0xFFB45309L,
                )
            }
            isRunningStoryDemo = false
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
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = launchFrame.headerAlpha
                        translationY = with(density) { (8f * (1f - launchFrame.headerAlpha)).dp.toPx() }
                    },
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
                        text = if (filledSlots.isEmpty()) "· 1 Solo Orchestrator" else "· 1+${filledSlots.size} Neural Swarm",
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
                            val targetWorkspace = activeWorkspacePath
                            val workspaceLabel = activeWorkspace?.name ?: activeWorkspacePath
                            val boundIds = currentSlots.mapNotNull { it?.boundAgentId }.distinct()
                            orbitClearEpochByWorkspace[targetWorkspace] =
                                (orbitClearEpochByWorkspace[targetWorkspace] ?: 0) + 1
                            setCurrentSlots(List(TeamOrbitHelper.ORBIT_CAPACITY) { null })
                            focusedSlotIndex = null
                            if (!isDemoMode && connectionState.connected) {
                                statusBanner = "Clearing orbit subagent panes for $workspaceLabel — keeping orchestrator…"
                                coroutineScope.launch {
                                    backend.closeOrbitSubagentPanes(targetWorkspace, boundIds)
                                        .onSuccess { closed ->
                                            statusBanner = if (closed > 0) {
                                                "Cleared orbit — closed $closed subagent pane(s), orchestrator kept."
                                            } else {
                                                "Cleared orbit — only orchestrator pane remains."
                                            }
                                        }
                                        .onFailure { err ->
                                            statusBanner = "Cleared orbit slots (could not close pane: ${err.message ?: "SSH error"})."
                                        }
                                }
                            } else {
                                if (isDemoMode && boundIds.isNotEmpty()) {
                                    coroutineScope.launch {
                                        backend.closeOrbitSubagentPanes(targetWorkspace, boundIds)
                                    }
                                }
                                statusBanner = "Cleared orbit for $workspaceLabel — only orchestrator remains."
                            }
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
                        .graphicsLayer {
                            alpha = launchFrame.sidebarAlpha
                            translationY = with(density) { launchFrame.sidebarOffsetDp.dp.toPx() }
                        }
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

                    CrystalEyeButton(
                        label = "+ Add Workspace",
                        contentColor = SpatialPalette.Accent,
                        fillWidth = true,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { showWorkspaceDialog = true },
                        hoverKey = "add_workspace",
                    )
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = launchFrame.headerAlpha },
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
                                if (isDemoMode) {
                                    CrystalEyeButton(
                                        label = if (demoTourState.isRunning) "■ Stop" else "▶ Demo",
                                        active = demoTourState.isRunning,
                                        contentColor = if (demoTourState.isRunning) SpatialPalette.StatusError else SpatialPalette.Accent,
                                        fontSize = 11.sp,
                                        height = 28.dp,
                                        horizontalPadding = 7.dp,
                                        onClick = {
                                            if (demoTourState.isRunning) {
                                                stopGuidedDemo(restoreBanner = true)
                                            } else {
                                                startGuidedDemo()
                                            }
                                        },
                                        hoverKey = "run_guided_demo_tour",
                                    )
                                    CrystalBarDivider()
                                    CrystalEyeButton(
                                        label = if (isRunningStoryDemo) "Running…" else "▶ Story",
                                        active = isRunningStoryDemo,
                                        contentColor = SpatialPalette.StatusRunning,
                                        fontSize = 11.sp,
                                        height = 28.dp,
                                        horizontalPadding = 7.dp,
                                        onClick = { runNeuralStoryDemo() },
                                        hoverKey = "run_neural_story",
                                    )
                                    CrystalBarDivider()
                                }
                                CrystalEyeButton(
                                    label = "↺ Launch",
                                    contentColor = SpatialPalette.TextSecondary,
                                    fontSize = 11.sp,
                                    height = 28.dp,
                                    horizontalPadding = 7.dp,
                                    onClick = { replaySpatialLaunch() },
                                    hoverKey = "replay_spatial_launch",
                                )
                                CrystalBarDivider()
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
                                        statusBanner = "Conductor aura: ${nextCore.displayName}"
                                    },
                                    hoverKey = "cycle_core_sculpture",
                                )
                                if (orbitFreePose.isDisplaced) {
                                    CrystalBarDivider()
                                    CrystalEyeButton(
                                        label = "↺ Dock Orbit",
                                        contentColor = SpatialPalette.Accent,
                                        fontSize = 11.sp,
                                        height = 28.dp,
                                        horizontalPadding = 9.dp,
                                        onClick = {
                                            isReturningOrbit = true
                                            statusBanner = "Gliding 3D Orbit smoothly back to center hub."
                                        },
                                        hoverKey = "dock_orbit_home",
                                    )
                                }
                                CrystalBarDivider()
                                CrystalEyeButton(
                                    label = "✦ Desk Window",
                                    contentColor = SpatialPalette.TextPrimary,
                                    fontSize = 11.sp,
                                    height = 28.dp,
                                    horizontalPadding = 9.dp,
                                    onClick = {
                                        onOpenDeskOrbit()
                                        statusBanner = "Opened separate 3D Desk Window! Grab its bottom bar to rest it on your desk."
                                    },
                                    hoverKey = "place_orbit_on_desk",
                                )
                            }
                        }
                    }

                    // Live Embedded 3D Bot Orbital Stage (pinch & drag the 3D Orbit itself anywhere in 3D space!)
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
                            workspacePath = activeWorkspacePath,
                            isOccluded = showHostDialog || showBotStyleDialog || showWorkspaceDialog || modelPickerTarget != null,
                            lowQuotaSlotIndex = if (quotaState.policy == LowQuotaPolicy.PAUSE_AND_ASK) {
                                activeLowQuotaSlotIndex
                            } else {
                                -2
                            },
                            quotaHealth = worstQuotaHealth,
                            launchElapsedSec = launchElapsedSec,
                            freePose = orbitFreePose,
                            onFreePoseChange = { next ->
                                isReturningOrbit = false
                                orbitFreePose = next
                            },
                            onDetachToDeskWindow = {
                                onOpenDeskOrbit()
                                statusBanner = "Detached 3D Orbit into room! Grab its bottom bar to place it anywhere."
                            },
                            onSceneReady = { sceneReady = true },
                            modifier = Modifier.fillMaxSize(),
                        )

                        // Top-center floating overlay priority: 1. Pull-past-edge detach pill, 2. Guided Demo caption, 3. Live neural wire whisper
                        val activeTourStep = demoTourState.activeStep
                        if (orbitFreePose.wantsDetach) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 4.dp)
                                    .crystalSurface(
                                        cornerRadius = 999.dp,
                                        fill = SpatialPalette.HoverCapsuleBg,
                                        borderColor = SpatialPalette.Accent.copy(alpha = 0.65f),
                                        borderWidth = 1.dp,
                                    )
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "✦ Release to detach 3D Orbit into room",
                                    color = SpatialPalette.Accent,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        } else if (activeTourStep != null) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 4.dp)
                                    .crystalSurface(
                                        cornerRadius = 999.dp,
                                        fill = SpatialPalette.HoverCapsuleBg,
                                        borderColor = SpatialPalette.Accent.copy(alpha = 0.55f),
                                        borderWidth = 1.dp,
                                    )
                                    .padding(start = 12.dp, end = 6.dp, top = 3.dp, bottom = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "✦ ${activeTourStep.caption}",
                                    color = SpatialPalette.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                CrystalEyeButton(
                                    label = "Stop",
                                    contentColor = SpatialPalette.StatusError,
                                    fontSize = 10.5.sp,
                                    height = 24.dp,
                                    horizontalPadding = 7.dp,
                                    onClick = { stopGuidedDemo(restoreBanner = true) },
                                    hoverKey = "tour_caption_stop",
                                )
                            }
                        } else {
                            liveWireMessage?.let { wireMsg ->
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 4.dp)
                                        .crystalSurface(
                                            cornerRadius = 999.dp,
                                            fill = SpatialPalette.HoverCapsuleBg,
                                            borderColor = Color(wireMsg.accentHex).copy(alpha = 0.45f),
                                            borderWidth = 0.9.dp,
                                        )
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(Color(wireMsg.accentHex))
                                    )
                                    Text(
                                        text = wireMsg.routeLabel,
                                        color = Color(wireMsg.accentHex),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = "· ${wireMsg.body}",
                                        color = SpatialPalette.TextPrimary,
                                        fontSize = 10.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        // Minimal bare-glass wake-up whisper during the ~1.05s Spatial Launch intro
                        if (launchFrame.brandCurtainAlpha > 0.01f) {
                            Text(
                                text = "✦ Waking Neural Constellation…",
                                color = SpatialPalette.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 10.dp)
                                    .graphicsLayer { alpha = launchFrame.brandCurtainAlpha },
                            )
                        }

                        // Cloud Crystal Low-Quota Decision Callout (Pause & Ask guardrail)
                        if (launchFrame.bottomAlpha > 0.01f && quotaState.policy == LowQuotaPolicy.PAUSE_AND_ASK && activeLowQuotaSlotIndex >= 0) {
                            val lowSlot = currentSlots.getOrNull(activeLowQuotaSlotIndex)
                            if (lowSlot != null) {
                                val rt = lowSlot.runtime
                                val q = quotaState.quotaFor(rt)
                                val lowHealth = quotaState.healthFor(rt)
                                val lowColor = quotaHealthColor(lowHealth)
                                val best = quotaState.bestFallback(rt)
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 6.dp)
                                        .graphicsLayer { alpha = launchFrame.bottomAlpha }
                                        .crystalSurface(
                                            cornerRadius = 22.dp,
                                            fill = SpatialPalette.HoverCapsuleBg,
                                            borderColor = lowColor.copy(alpha = 0.50f),
                                            borderWidth = 1.dp,
                                        )
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "⚠ ${rt.label} quota low (${q.remainingPercent}% · ${q.resetLabel})",
                                        color = lowColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (best != null) {
                                        CrystalBarDivider()
                                        CrystalEyeButton(
                                            label = "Switch → ${best.runtime.label} (${best.remainingPercent}%)",
                                            contentColor = SpatialPalette.StatusRunning,
                                            fontSize = 11.sp,
                                            height = 28.dp,
                                            horizontalPadding = 8.dp,
                                            onClick = {
                                                val updated = currentSlots.mapIndexed { idx, s ->
                                                    if (idx == activeLowQuotaSlotIndex && s != null) {
                                                        s.copy(runtime = best.runtime, provider = null, model = null)
                                                    } else {
                                                        s
                                                    }
                                                }
                                                setCurrentSlots(updated)
                                                statusBanner = "Switched ${lowSlot.role.displayName} → ${best.runtime.label} (${best.remainingPercent}% left)!"
                                                NeuralChoreographyController.triggerCelebration(
                                                    "Switched ${lowSlot.role.displayName} → ${best.runtime.label} (${best.remainingPercent}%)!"
                                                )
                                            },
                                            hoverKey = "low_quota_switch_${activeLowQuotaSlotIndex}_${best.runtime.cliName}",
                                        )
                                    }
                                    CrystalBarDivider()
                                    CrystalEyeButton(
                                        label = "Quota",
                                        contentColor = SpatialPalette.Accent,
                                        fontSize = 11.sp,
                                        height = 28.dp,
                                        horizontalPadding = 8.dp,
                                        onClick = onOpenAccountQuota,
                                        hoverKey = "low_quota_open_dialog",
                                    )
                                    CrystalEyeButton(
                                        label = "Pause",
                                        contentColor = SpatialPalette.TextSecondary,
                                        fontSize = 11.sp,
                                        height = 28.dp,
                                        horizontalPadding = 8.dp,
                                        onClick = {
                                            val slotKey = "$activeWorkspacePath:$activeLowQuotaSlotIndex:${rt.cliName}"
                                            pausedLowQuotaSlots = pausedLowQuotaSlots + slotKey
                                            lowSlot.boundAgentId?.let { boundId ->
                                                coroutineScope.launch { backend.stop(boundId) }
                                            }
                                            statusBanner = "Paused ${lowSlot.role.displayName} (${rt.label} at ${q.remainingPercent}%)."
                                        },
                                        hoverKey = "low_quota_pause_$activeLowQuotaSlotIndex",
                                    )
                                }
                            }
                        } else if (launchFrame.bottomAlpha > 0.01f && filledSlots.isEmpty() && !isDragHovering && launchFrame.brandCurtainAlpha <= 0.01f) {
                            Text(
                                text = "1-Bot Solo Orchestrator active · Pinch & drag the 3D orbit anywhere in space, or drag roles from right",
                                color = SpatialPalette.TextSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 6.dp)
                                    .graphicsLayer { alpha = launchFrame.bottomAlpha },
                            )
                        }
                    }

                    // 4 Eye-Focus-Only Orbital Slot Controls + Focused Agent Action Strip
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = launchFrame.bottomAlpha
                                translationY = with(density) { launchFrame.bottomOffsetDp.dp.toPx() }
                            },
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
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
                                        onClick = {
                                            coroutineScope.launch {
                                                backend.approve(focusedAgent.id)
                                                NeuralChoreographyController.triggerCelebration(
                                                    "Approved ${focusedAgent.name} — emerald neural surge!"
                                                )
                                            }
                                        },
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
                }

                // RIGHT COLUMN (296.dp): Soft Cloud Crystal card with eye-focus-only tabs, runtimes & roles
                Column(
                    modifier = Modifier
                        .width(296.dp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            alpha = launchFrame.rightColAlpha
                            translationY = with(density) { launchFrame.rightColOffsetDp.dp.toPx() }
                        }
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
                        // Eye-focus-only Orchestrator area: single clean Model choose button (runtime + provider + model inside dialog)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "ORCHESTRATOR",
                                    color = SpatialPalette.TextMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Center",
                                    color = SpatialPalette.TextMuted,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }

                            val cleanOrchProvider = selectedProvider?.trim()
                                ?.takeIf { it.isNotEmpty() && !it.equals("auto", ignoreCase = true) }
                            val cleanOrchModel = selectedModel?.trim()?.takeIf { it.isNotEmpty() }
                            val orchSummary = buildList {
                                add(selectedRuntime.label)
                                if (cleanOrchProvider != null) add(cleanOrchProvider)
                                if (cleanOrchModel != null) {
                                    add(ModelProviderCatalog.shortModelLabel(cleanOrchModel))
                                } else if (cleanOrchProvider == null) {
                                    add("Default")
                                }
                            }.joinToString(" · ")

                            CrystalEyeItemContainer(
                                selected = false,
                                cornerRadius = 14.dp,
                                hoverKey = "orchestrator_model_${selectedRuntime.cliName}",
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { modelPickerTarget = ModelPickerTarget(slotIndex = null) },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = orchSummary,
                                        color = SpatialPalette.TextPrimary,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "Model ▾",
                                        color = SpatialPalette.Accent,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = SpatialPalette.DividerColor)

                        Text(
                            text = "SUBAGENTS",
                            color = SpatialPalette.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )

                        // Draggable / Tappable Role Rows (ghost-on-glass; capsule revealed only on eye gaze)
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(AgentRolePreset.entries, key = { it.id }) { role ->
                                val assignedSlot = currentSlots.firstOrNull { it?.role == role }
                                val boundAgent = assignedSlot?.boundAgentId?.let { agentsById[it] }
                                DraggableRoleRow(
                                    role = role,
                                    runtime = selectedRuntime,
                                    assignedSlot = assignedSlot,
                                    boundAgent = boundAgent,
                                    onQuickAdd = { addRoleToOrbit(role) },
                                    onConfigureModel = { slotIdx ->
                                        modelPickerTarget = ModelPickerTarget(slotIndex = slotIdx)
                                    },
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
                                var filled = currentSlots
                                val newlyAdded = mutableListOf<Pair<Int, OrbitSlotAssignment>>()
                                for (role in AgentRolePreset.DEFAULT_FOUR) {
                                    if (filled.none { it?.role == role }) {
                                        val (next, idx) = assignUniqueRoleSlot(filled, role)
                                        filled = next
                                        if (idx >= 0) {
                                            next[idx]?.let { newlyAdded.add(idx to it) }
                                        }
                                    }
                                }
                                setCurrentSlots(filled)
                                focusedSlotIndex = 0
                                val summary = filled.firstOrNull()?.let { TeamOrbitHelper.formatSlotRuntimeSummary(it) }
                                    ?: selectedRuntime.label
                                if (!isDemoMode && connectionState.connected && newlyAdded.isNotEmpty()) {
                                    val targetWorkspace = activeWorkspacePath
                                    val spawnEpoch = orbitClearEpochByWorkspace[targetWorkspace] ?: 0
                                    statusBanner = "Opening ${newlyAdded.size} bot-named pane(s) in $targetWorkspace…"
                                    coroutineScope.launch {
                                        var openedCount = 0
                                        var lastError: String? = null
                                        for ((slotIdx, slot) in newlyAdded) {
                                            if ((orbitClearEpochByWorkspace[targetWorkspace] ?: 0) != spawnEpoch) {
                                                break
                                            }
                                            val botDisplay = slot.botName ?: slot.role.displayName
                                            val paneSlug = TeamOrbitHelper.sanitizeBotPaneName(botDisplay)
                                            backend.ensureAgentPane(
                                                workspacePath = targetWorkspace,
                                                slot = slot,
                                                paneName = paneSlug,
                                                botDisplayName = botDisplay,
                                            ).onSuccess { session ->
                                                if ((orbitClearEpochByWorkspace[targetWorkspace] ?: 0) != spawnEpoch) {
                                                    backend.closeOrbitSubagentPanes(targetWorkspace, listOf(session.id))
                                                    return@onSuccess
                                                }
                                                openedCount++
                                                val latest = orbitByWorkspace[targetWorkspace]
                                                if (latest != null && latest.getOrNull(slotIdx)?.role == slot.role) {
                                                    orbitByWorkspace[targetWorkspace] = latest.mapIndexed { idx, s ->
                                                        if (idx == slotIdx && s != null) {
                                                            s.copy(boundAgentId = session.id)
                                                        } else {
                                                            s
                                                        }
                                                    }
                                                }
                                            }.onFailure { err ->
                                                lastError = err.message ?: "SSH error"
                                            }
                                        }
                                        if ((orbitClearEpochByWorkspace[targetWorkspace] ?: 0) == spawnEpoch) {
                                            statusBanner = if (lastError == null) {
                                                "Opened $openedCount bot-named pane(s) for 4-bot team ($summary)."
                                            } else {
                                                "Opened $openedCount/${newlyAdded.size} pane(s) ($lastError)."
                                            }
                                        }
                                    }
                                } else {
                                    statusBanner = "Auto-filled 4-bot team ($summary) in 3D orbit!"
                                }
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
                    .graphicsLayer {
                        alpha = launchFrame.bottomAlpha
                        translationY = with(density) { launchFrame.bottomOffsetDp.dp.toPx() }
                    }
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
                            var auto = currentSlots
                            for (role in AgentRolePreset.DEFAULT_FOUR) {
                                auto = assignUniqueRoleSlot(auto, role).first
                            }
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

        // Floating Cloud Crystal Bottom Control Bar anchored strictly BELOW the window edge
        HubControlAugment(
            isDemoMode = isDemoMode,
            connected = connectionState.connected,
            hostLabel = activeProfile?.displayLabel(),
            botStyleLabel = selectedBotStyle.shortLabel,
            onSelectDemo = { if (!isDemoMode) backend.switchToDemo() },
            onSelectLiveSsh = {
                val profile = activeProfile
                if (profile != null && profile.isValid()) {
                    if (isDemoMode || !connectionState.connected) backend.connectLive(profile)
                } else {
                    showHostDialog = true
                }
            },
            onHostClick = { showHostDialog = true },
            onBotStyleClick = { showBotStyleDialog = true },
            onRoomModeClick = onEnterRoomMode,
            contentAlpha = launchFrame.augmentAlpha,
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

        if (showWorkspaceDialog) {
            WorkspacePickerDialog(
                backend = backend,
                isDemoMode = isDemoMode,
                onSelectWorkspace = { pickedPath, homePath ->
                    val existingPaths = workspaceGroups.map { it.path } + customWorkspacePaths
                    val resolved = TeamOrbitHelper.resolveEquivalentWorkspacePath(
                        selectedPath = pickedPath,
                        existingPaths = existingPaths,
                        homePath = homePath,
                    )
                    if (resolved.isNotEmpty()) {
                        if (workspaceGroups.none { it.path == resolved } && resolved !in customWorkspacePaths) {
                            customWorkspacePaths = customWorkspacePaths + resolved
                        }
                        selectedWorkspacePath = resolved
                        focusedSlotIndex = null
                        statusBanner = "Switched to workspace $resolved — drag roles into orbit!"
                    }
                    showWorkspaceDialog = false
                },
                onDismiss = { showWorkspaceDialog = false },
            )
        }

        val activePicker = modelPickerTarget
        if (activePicker != null) {
            val editingSlot = activePicker.slotIndex?.let { currentSlots.getOrNull(it) }
            val pickerRuntime = editingSlot?.runtime ?: selectedRuntime
            val pickerProvider = if (editingSlot != null) editingSlot.provider else selectedProvider
            val pickerModel = if (editingSlot != null) editingSlot.model else selectedModel
            val pickerTitle = if (editingSlot != null) {
                "${editingSlot.role.displayName} · Runtime & Model"
            } else {
                "Orchestrator · Model"
            }
            ModelProviderPickerDialog(
                title = pickerTitle,
                initialRuntime = pickerRuntime,
                initialProvider = pickerProvider,
                initialModel = pickerModel,
                allowRuntimeSwitch = true,
                backend = backend,
                onDismiss = { modelPickerTarget = null },
                onApply = { chosenRuntime, chosenProvider, chosenModel ->
                    val slotIdx = activePicker.slotIndex
                    if (editingSlot != null && slotIdx != null) {
                        val updated = currentSlots.mapIndexed { idx, s ->
                            if (idx == slotIdx && s != null) {
                                s.copy(
                                    runtime = chosenRuntime,
                                    provider = chosenProvider,
                                    model = chosenModel,
                                )
                            } else {
                                s
                            }
                        }
                        setCurrentSlots(updated)
                        val summary = updated[slotIdx]?.let { TeamOrbitHelper.formatSlotRuntimeSummary(it) }
                            ?: chosenRuntime.label
                        statusBanner = "Updated ${editingSlot.role.displayName} → $summary."
                    } else {
                        selectedRuntime = chosenRuntime
                        selectedProviderByRuntime = selectedProviderByRuntime + (chosenRuntime to chosenProvider)
                        selectedModelByRuntime = selectedModelByRuntime + (chosenRuntime to chosenModel)
                        val provTxt = chosenProvider ?: "Auto"
                        val modelTxt = chosenModel?.let { ModelProviderCatalog.shortModelLabel(it) } ?: "Default"
                        statusBanner = "Orchestrator (${chosenRuntime.label}): $provTxt · $modelTxt."
                    }
                    modelPickerTarget = null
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
                    val paneOrBotLabel = boundAgent?.name ?: slot.botName
                    Text(
                        text = if (paneOrBotLabel != null) {
                            "$paneOrBotLabel · ${slot.role.displayName}"
                        } else {
                            slot.role.displayName
                        },
                        color = if (isFocused) SpatialPalette.Accent else SpatialPalette.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = boundAgent?.status?.label ?: TeamOrbitHelper.formatSlotRuntimeSummary(slot),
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
    assignedSlot: OrbitSlotAssignment?,
    boundAgent: AgentSession? = null,
    onQuickAdd: () -> Unit,
    onConfigureModel: (slotIndex: Int) -> Unit,
    onDragStart: (Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val inOrbit = assignedSlot != null
    val roleColor = Color(role.accentHex)
    var cardRootOrigin by remember { mutableStateOf(Offset.Zero) }

    CrystalEyeItemContainer(
        selected = inOrbit,
        showSelectedCapsule = false,
        enabled = true,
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
        onClick = {
            if (assignedSlot != null) {
                onConfigureModel(assignedSlot.slotIndex)
            } else {
                onQuickAdd()
            }
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(roleColor)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                val paneOrBotLabel = boundAgent?.name ?: assignedSlot?.botName
                Text(
                    text = if (assignedSlot != null && paneOrBotLabel != null) {
                        "$paneOrBotLabel · ${role.displayName}"
                    } else {
                        role.displayName
                    },
                    color = if (inOrbit) SpatialPalette.Accent else SpatialPalette.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = if (inOrbit) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (assignedSlot != null) {
                        TeamOrbitHelper.formatSlotRuntimeSummary(assignedSlot)
                    } else {
                        role.shortDesc
                    },
                    color = SpatialPalette.TextSecondary,
                    fontSize = 10.5.sp,
                    fontFamily = if (assignedSlot != null) FontFamily.Monospace else FontFamily.Default,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (assignedSlot != null) {
                CrystalEyeButton(
                    label = "Model",
                    contentColor = SpatialPalette.Accent,
                    fontSize = 11.sp,
                    height = 26.dp,
                    horizontalPadding = 8.dp,
                    onClick = { onConfigureModel(assignedSlot.slotIndex) },
                    hoverKey = "role_model_${role.id}_${assignedSlot.slotIndex}",
                )
            } else {
                Text(
                    text = "+ Add",
                    color = SpatialPalette.Accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun CompactPaneCard(
    agent: AgentSession,
    onPopOut: () -> Unit,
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
