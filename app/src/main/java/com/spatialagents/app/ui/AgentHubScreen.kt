package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
    val lang = currentAppLanguage()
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
    var workspaceToClose by remember { mutableStateOf<ProjectWorkspaceGroup?>(null) }
    var paneToClose by remember { mutableStateOf<AgentSession?>(null) }
    var selectedPaneId by remember { mutableStateOf<String?>(null) }
    var suppressedAutoOrchestratorWorkspaces by remember { mutableStateOf(setOf<String>()) }
    var modelPickerTarget by remember { mutableStateOf<ModelPickerTarget?>(null) }
    var tutorialStepIndex by remember { mutableStateOf<Int?>(null) }
    var showDemoShowcasePanel by remember { mutableStateOf(true) }
    val tutorialTargetBounds = remember { mutableStateMapOf<TutorialTargetId, Rect>() }
    var pausedLowQuotaSlots by remember { mutableStateOf(setOf<String>()) }
    var customWorkspacePaths by remember { mutableStateOf(listOf<String>()) }
    var selectedWorkspacePath by remember { mutableStateOf("") }
    var selectedRuntime by remember { mutableStateOf(AgentRuntimeOption.AGY) }
    var selectedProviderByRuntime by remember { mutableStateOf<Map<AgentRuntimeOption, String?>>(emptyMap()) }
    var selectedModelByRuntime by remember { mutableStateOf<Map<AgentRuntimeOption, String?>>(emptyMap()) }
    val selectedProvider = selectedProviderByRuntime[selectedRuntime]
    val selectedModel = selectedModelByRuntime[selectedRuntime]
    var rightTab by remember { mutableStateOf(RightColumnTab.ROLE_ORBIT) }
    val defaultMissionEn = "Verify multi-window layout & build APK"
    val defaultMissionZh = "验证多窗口布局并构建 APK"
    val demoMissionPresets = remember {
        listOf(
            "Verify multi-window layout & build APK" to "验证多窗口布局并构建 APK",
            "Deploy staging migration & verify backup" to "部署预发迁移并触发审批门控",
            "Audit PICO 6.3 Cloud Crystal hover capsules" to "审查 PICO 6.3 云晶白注视高亮交互",
            "Benchmark russh JNI latency & run error checks" to "压测 russh JNI 延迟与故障自愈检查",
        )
    }
    var demoMissionPresetIdx by remember { mutableStateOf(0) }
    val defaultBannerEn = "Drag roles into the 3D orbit (or tap +) to assemble a 4-bot team."
    val defaultBannerZh = "拖动角色到 3D 轨道（或点击 + 添加）以组建 4 机器人团队。"
    var missionGoal by remember {
        mutableStateOf(tr(AppLanguageController.language.value, defaultMissionEn, defaultMissionZh))
    }
    var isLaunchingTeam by remember { mutableStateOf(false) }
    var statusBanner by remember {
        mutableStateOf(tr(AppLanguageController.language.value, defaultBannerEn, defaultBannerZh))
    }
    LaunchedEffect(lang) {
        if (missionGoal == defaultMissionEn || missionGoal == defaultMissionZh) {
            missionGoal = tr(lang, defaultMissionEn, defaultMissionZh)
        }
        if (statusBanner == defaultBannerEn || statusBanner == defaultBannerZh) {
            statusBanner = tr(lang, defaultBannerEn, defaultBannerZh)
        }
    }
    var focusedSlotIndex by remember { mutableStateOf<Int?>(null) }

    val orbitByWorkspace = remember { mutableStateMapOf<String, List<OrbitSlotAssignment?>>() }
    val orbitClearEpochByWorkspace = remember { mutableStateMapOf<String, Int>() }
    val pendingSpawnSlotsByWorkspace = remember { mutableStateMapOf<String, Set<Int>>() }
    val clearingWorkspaces = remember { mutableStateMapOf<String, Int>() }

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
        pendingSpawnSlotsByWorkspace.clear()
        clearingWorkspaces.clear()
        suppressedAutoOrchestratorWorkspaces = emptySet()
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

    LaunchedEffect(activeWorkspacePath, workspaceAgents, isDemoMode, connectionState.connected, selectedBotStyle) {
        if (activeWorkspacePath.isBlank()) return@LaunchedEffect
        if (isDemoMode) {
            if (!orbitByWorkspace.containsKey(activeWorkspacePath)) {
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
            }
        } else {
            // Live SSH: keep 3D Orbit strictly synced 1:1 with live Spatial Agents bot panes
            // in `herdr-core` (hydrating existing bot panes on launch/refresh and pruning
            // externally closed panes, while ignoring plain user shells & orchestrator).
            if ((clearingWorkspaces[activeWorkspacePath] ?: 0) > 0) return@LaunchedEffect
            val existing = orbitByWorkspace[activeWorkspacePath]
                ?: List(TeamOrbitHelper.ORBIT_CAPACITY) { null }
            val pending = pendingSpawnSlotsByWorkspace[activeWorkspacePath] ?: emptySet()
            val synced = TeamOrbitHelper.syncOrbitWithLivePanes(
                currentSlots = existing,
                workspaceAgents = workspaceAgents,
                selectedBotStyle = selectedBotStyle,
                pendingSpawnSlots = pending,
            )
            if (synced != existing || !orbitByWorkspace.containsKey(activeWorkspacePath)) {
                orbitByWorkspace[activeWorkspacePath] = synced
                if (focusedSlotIndex != null && synced.getOrNull(focusedSlotIndex!!) == null) {
                    focusedSlotIndex = synced.indexOfFirst { it != null }.takeIf { it >= 0 }
                }
            }
        }
    }

    // Live SSH: ensure the active workspace always has a live `orchestrator` pane running the
    // configured Orchestrator CLI (e.g. `agy`) instead of a bare `>_ bash` shell.
    LaunchedEffect(
        isDemoMode,
        connectionState.connected,
        activeWorkspacePath,
        suppressedAutoOrchestratorWorkspaces,
    ) {
        if (isDemoMode || !connectionState.connected) return@LaunchedEffect
        val targetWorkspace = activeWorkspacePath.trim()
        if (targetWorkspace.isEmpty()) return@LaunchedEffect
        if (targetWorkspace in suppressedAutoOrchestratorWorkspaces) return@LaunchedEffect
        if (targetWorkspace == "~" && (workspaceGroups.isNotEmpty() || suppressedAutoOrchestratorWorkspaces.isNotEmpty())) {
            return@LaunchedEffect
        }
        val orchBotDisplay = BotStyleCatalog.optionForAssetPath(
            BotStyleCatalog.resolveOrchestratorAssetPath(selectedBotStyle)
        )?.let { BotStyleCatalog.cleanBotDisplayName(it) } ?: "Pink Orb"
        backend.ensureOrchestratorPane(
            workspacePath = targetWorkspace,
            runtime = selectedRuntime,
            provider = selectedProvider,
            model = selectedModel,
            botDisplayName = orchBotDisplay,
        )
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
                val curLang = AppLanguageController.language.value
                val roleLbl = AppStrings.roleName(curLang, slot.role)
                statusBanner = tr(
                    curLang,
                    "Auto-switched $roleLbl from ${slot.runtime.label} → ${best.runtime.label} (${best.remainingPercent}% left).",
                    "已将 $roleLbl 从 ${slot.runtime.label} 自动切换至 ${best.runtime.label}（剩余 ${best.remainingPercent}%）。",
                )
                NeuralChoreographyController.firePulse(
                    fromSlot = -1,
                    toSlot = rawLowQuotaSlotIndex,
                    routeLabel = tr(curLang, "Orchestrator ──⚡──▶ $roleLbl", "调度核心 ──⚡──▶ $roleLbl"),
                    message = tr(
                        curLang,
                        "auto-fallback → ${best.runtime.label} (${best.remainingPercent}%)",
                        "自动切换 → ${best.runtime.label}（${best.remainingPercent}%）",
                    ),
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
            val curLang = AppLanguageController.language.value
            val roleLbl = AppStrings.roleName(curLang, role)
            val botDisplay = targetSlot.botName ?: roleLbl
            val assignedSummary = TeamOrbitHelper.formatSlotRuntimeSummary(targetSlot)
            if (!wasAlreadyPresent && !isDemoMode && connectionState.connected) {
                val targetWorkspace = activeWorkspacePath
                val spawnEpoch = orbitClearEpochByWorkspace[targetWorkspace] ?: 0
                val paneSlug = TeamOrbitHelper.sanitizeBotPaneName(botDisplay)
                pendingSpawnSlotsByWorkspace[targetWorkspace] =
                    (pendingSpawnSlotsByWorkspace[targetWorkspace] ?: emptySet()) + assignedIdx
                statusBanner = tr(
                    curLang,
                    "Opening pane '$paneSlug' for $botDisplay ($roleLbl)…",
                    "正在为 $botDisplay（$roleLbl）打开终端面板 '$paneSlug'…",
                )
                coroutineScope.launch {
                    try {
                        val orchBotDisplay = BotStyleCatalog.optionForAssetPath(
                            BotStyleCatalog.resolveOrchestratorAssetPath(selectedBotStyle)
                        )?.let { BotStyleCatalog.cleanBotDisplayName(it) } ?: "Pink Orb"
                        backend.ensureOrchestratorPane(
                            workspacePath = targetWorkspace,
                            runtime = selectedRuntime,
                            provider = selectedProvider,
                            model = selectedModel,
                            botDisplayName = orchBotDisplay,
                        )
                        backend.ensureAgentPane(
                            workspacePath = targetWorkspace,
                            slot = targetSlot,
                            paneName = paneSlug,
                            botDisplayName = botDisplay,
                        ).onSuccess { session ->
                            val currentEpoch = orbitClearEpochByWorkspace[targetWorkspace] ?: 0
                            if (currentEpoch != spawnEpoch) {
                                // Clear Orbit was clicked while this spawn was in flight — close stale pane immediately
                                backend.closeAgentPane(session.id)
                                return@onSuccess
                            }
                            val resolvedWs = TeamOrbitHelper.normalizePath(session.workspace)
                            fun bindIntoWorkspace(wsKey: String) {
                                val cur = orbitByWorkspace[wsKey] ?: return
                                if (cur.getOrNull(assignedIdx)?.role == role) {
                                    orbitByWorkspace[wsKey] = cur.mapIndexed { idx, s ->
                                        if (idx == assignedIdx && s != null) s.copy(boundAgentId = session.id) else s
                                    }
                                }
                            }
                            bindIntoWorkspace(targetWorkspace)
                            if (resolvedWs.isNotEmpty() && resolvedWs != targetWorkspace) {
                                if (targetWorkspace == "~" && orbitByWorkspace[resolvedWs]?.none { it != null } != false) {
                                    orbitByWorkspace[resolvedWs] = orbitByWorkspace[targetWorkspace]
                                        ?: List(TeamOrbitHelper.ORBIT_CAPACITY) { null }
                                } else {
                                    bindIntoWorkspace(resolvedWs)
                                }
                                if (targetWorkspace == "~") {
                                    selectedWorkspacePath = resolvedWs
                                }
                            }
                            val nowLang = AppLanguageController.language.value
                            val nowRoleLbl = AppStrings.roleName(nowLang, role)
                            statusBanner = tr(
                                nowLang,
                                "Opened pane '${session.name}' for $botDisplay ($nowRoleLbl).",
                                "已为 $botDisplay（$nowRoleLbl）打开终端面板 '${session.name}'。",
                            )
                        }.onFailure { err ->
                            val currentEpoch = orbitClearEpochByWorkspace[targetWorkspace] ?: 0
                            if (currentEpoch == spawnEpoch) {
                                val nowLang = AppLanguageController.language.value
                                statusBanner = tr(
                                    nowLang,
                                    "Added $botDisplay (pane not opened: ${err.message ?: "SSH error"}).",
                                    "已添加 $botDisplay（未打开面板：${err.message ?: "SSH 错误"}）。",
                                )
                            }
                        }
                    } finally {
                        val rem = (pendingSpawnSlotsByWorkspace[targetWorkspace] ?: emptySet()) - assignedIdx
                        if (rem.isEmpty()) pendingSpawnSlotsByWorkspace.remove(targetWorkspace)
                        else pendingSpawnSlotsByWorkspace[targetWorkspace] = rem
                    }
                }
            } else {
                statusBanner = tr(
                    curLang,
                    "Orchestrator grew neural wire to $botDisplay · $roleLbl ($assignedSummary) in Slot ${assignedIdx + 1}.",
                    "调度核心已连接 $botDisplay · $roleLbl（$assignedSummary）至槽位 ${assignedIdx + 1}。",
                )
            }
        } else {
            statusBanner = tr(
                AppLanguageController.language.value,
                "All 4 specialist slots are wired. Remove a bot or click Clear to solo.",
                "4 个子代理槽位已满 — 请先移除机器人或点击清空轨道。",
            )
        }
    }

    fun replaySpatialLaunch() {
        launchElapsedSec = 0f
        launchReplaySeq++
        statusBanner = tr(
            AppLanguageController.language.value,
            "Replaying 1.20 s Spatial Launch choreography.",
            "正在重播 1.20 秒空间启动编排动画。",
        )
    }

    fun stopGuidedDemo(restoreBanner: Boolean = false) {
        demoTourJob?.cancel()
        demoTourJob = null
        demoTourState = DemoTourState()
        if (restoreBanner) {
            statusBanner = tr(
                AppLanguageController.language.value,
                "Guided tour stopped — you have full control.",
                "引导演示已停止 — 现在可自由操作。",
            )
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
                    statusBanner = AppStrings.guidedDemoCaption(AppLanguageController.language.value, step.phase)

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
                            listOf(
                                0 to AgentRolePreset.ARCHITECT,
                                1 to AgentRolePreset.BUILDER,
                                2 to AgentRolePreset.QA,
                            ).forEachIndexed { idx, (slotIdx, rolePreset) ->
                                if (idx > 0) delay(280L)
                                val curLang = AppLanguageController.language.value
                                val roleLbl = AppStrings.roleName(curLang, rolePreset)
                                NeuralChoreographyController.firePulse(
                                    fromSlot = -1,
                                    toSlot = slotIdx,
                                    routeLabel = tr(curLang, "Orchestrator ──⚡──▶ $roleLbl", "调度核心 ──⚡──▶ $roleLbl"),
                                    message = tr(curLang, "delegating spatial demo task", "正在分配空间协同演示任务"),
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
                            NeuralChoreographyController.triggerCelebration(
                                tr(AppLanguageController.language.value, "Approved Builder!", "已批准开发者！")
                            )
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
            val curLang1 = AppLanguageController.language.value
            statusBanner = tr(
                curLang1,
                "Story 1/4: Minimal 1-bot config — Solo Orchestrator awake at center.",
                "协作 1/4：极简单机器人形态 — 独立调度核心在中心唤醒。",
            )
            NeuralChoreographyController.publishMessage(
                routeLabel = tr(curLang1, "★ Center Orchestrator", "★ 中心调度核心"),
                body = tr(curLang1, "analyzing workspace — spawning 2 specialists…", "正在分析工作空间 — 准备唤醒 2 个专职代理…"),
                accentHex = 0xFF2563EBL,
            )
            delay(1800L)

            // 2. Dynamically grow 2 neural wires (Builder + QA Tester)
            var next = List<OrbitSlotAssignment?>(TeamOrbitHelper.ORBIT_CAPACITY) { null }
            next = TeamOrbitHelper.assignRoleToOrbit(next, AgentRolePreset.BUILDER, selectedRuntime).first
            next = TeamOrbitHelper.assignRoleToOrbit(next, AgentRolePreset.QA, selectedRuntime).first
            setCurrentSlots(next)
            focusedSlotIndex = 0
            val curLang2 = AppLanguageController.language.value
            val builderLbl = AppStrings.roleName(curLang2, AgentRolePreset.BUILDER)
            val qaLbl = AppStrings.roleName(curLang2, AgentRolePreset.QA)
            statusBanner = tr(
                curLang2,
                "Story 2/4: Orchestrator grew neural wires to Builder & QA Tester!",
                "协作 2/4：调度核心已连线${builderLbl}与${qaLbl}！",
            )
            NeuralChoreographyController.firePulse(
                fromSlot = -1,
                toSlot = 0,
                routeLabel = tr(curLang2, "Orchestrator ──⚡──▶ $builderLbl", "调度核心 ──⚡──▶ $builderLbl"),
                message = tr(curLang2, "implement spatial feature & prepare PR", "实现空间功能并准备 PR"),
                accentRgb = RgbColor(0.10f, 0.94f, 0.52f),
                accentHex = 0xFF16A34AL,
            )
            delay(1100L)
            NeuralChoreographyController.firePulse(
                fromSlot = -1,
                toSlot = 1,
                routeLabel = tr(curLang2, "Orchestrator ──⚡──▶ $qaLbl", "调度核心 ──⚡──▶ $qaLbl"),
                message = tr(curLang2, "prepare headset & gradle verification suite", "准备头显与 Gradle 验证测试集"),
                accentRgb = RgbColor(0.10f, 0.94f, 0.52f),
                accentHex = 0xFF16A34AL,
            )
            delay(1500L)

            // 3. Peer-to-peer synapse wire between Builder and QA
            val curLang3 = AppLanguageController.language.value
            val bLbl3 = AppStrings.roleName(curLang3, AgentRolePreset.BUILDER)
            val qLbl3 = AppStrings.roleName(curLang3, AgentRolePreset.QA)
            statusBanner = tr(
                curLang3,
                "Story 3/4: Builder opened peer synapse wire directly to QA Tester!",
                "协作 3/4：${bLbl3}与${qLbl3}建立点对点神经协同连线！",
            )
            NeuralChoreographyController.firePulse(
                fromSlot = 0,
                toSlot = 1,
                routeLabel = "$bLbl3 ──⚡──▶ $qLbl3",
                message = tr(curLang3, "code compiled — run integration checks", "编译通过 — 开始执行集成校验"),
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
                val curLang4 = AppLanguageController.language.value
                val bLbl4 = AppStrings.roleName(curLang4, AgentRolePreset.BUILDER)
                statusBanner = tr(
                    curLang4,
                    "Story 4/4: Builder stepped forward with amber wire — tap Approve to celebrate!",
                    "协作 4/4：${bLbl4}亮起琥珀光环并游近 — 点击下方批准体验庆祝动效！",
                )
                NeuralChoreographyController.publishMessage(
                    routeLabel = tr(curLang4, "⚠ $bLbl4 ──⚡──▶ You", "⚠ $bLbl4 ──⚡──▶ 你"),
                    body = tr(curLang4, "decision required — tap Approve below!", "需要审批 — 点击下方“批准”按钮！"),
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

    // Sync Tour & Story live status back to the Left-Side Demo Showcase window
    LaunchedEffect(demoTourState.isRunning, isRunningStoryDemo) {
        DemoShowcaseController.updateStatus(
            isTourRunning = demoTourState.isRunning,
            isStoryRunning = isRunningStoryDemo,
        )
    }

    // Auto-show the left-attached Demo Showcase Augment whenever entering Demo Mode
    LaunchedEffect(isDemoMode) {
        if (isDemoMode) {
            showDemoShowcasePanel = true
        }
    }

    // Handle Demo Scenario actions triggered from the Left-Attached Demo Showcase Augment
    fun handleDemoShowcaseAction(action: DemoShowcaseAction) {
        if (!isDemoMode) return
        val curLang = AppLanguageController.language.value
        when (action) {
            DemoShowcaseAction.TOGGLE_GUIDED_TOUR -> {
                if (demoTourState.isRunning) {
                    stopGuidedDemo(restoreBanner = true)
                } else {
                    startGuidedDemo()
                }
            }
            DemoShowcaseAction.RUN_STORY -> runNeuralStoryDemo()
            DemoShowcaseAction.LIVE_COLLAB -> {
                var next = currentSlots
                if (filledSlots.size < 3) {
                    for (role in AgentRolePreset.DEFAULT_FOUR) {
                        next = assignUniqueRoleSlot(next, role).first
                    }
                    setCurrentSlots(next)
                }
                val activeSlots = next.filterNotNull()
                val goal = tr(
                    curLang,
                    "Build PICO 6.3 spatial layout & verify 117 tests",
                    "构建 PICO 6.3 空间布局并验证 117 项测试",
                )
                missionGoal = goal
                AccountQuotaController.applyHealthyPreset()
                statusBanner = tr(
                    curLang,
                    "Live Collaboration: Orchestrator dispatching to ${activeSlots.size} specialists…",
                    "实时协同：调度核心正向 ${activeSlots.size} 个专职代理分发任务…",
                )
                coroutineScope.launch {
                    backend.launchTeam(activeWorkspacePath, activeSlots, goal)
                        .onSuccess { spawned ->
                            val rebound = next.mapIndexed { idx, slot ->
                                val sIdx = activeSlots.indexOfFirst { it.slotIndex == idx }
                                val sess = spawned.getOrNull(sIdx)
                                if (slot != null && sess != null) slot.copy(boundAgentId = sess.id) else slot
                            }
                            setCurrentSlots(rebound)
                            focusedSlotIndex = rebound.indexOfFirst { it != null }.takeIf { it >= 0 }
                        }
                    for (slot in activeSlots) {
                        val botLbl = slot.botName ?: AppStrings.roleName(curLang, slot.role)
                        NeuralChoreographyController.firePulse(
                            fromSlot = -1,
                            toSlot = slot.slotIndex,
                            routeLabel = tr(curLang, "Orchestrator ──⚡──▶ $botLbl", "调度核心 ──⚡──▶ $botLbl"),
                            message = goal.take(44),
                            accentRgb = RgbColor(0.10f, 0.94f, 0.52f),
                            accentHex = 0xFF16A34AL,
                        )
                        delay(180L)
                    }
                    if (activeSlots.size >= 2) {
                        delay(420L)
                        val bLbl = activeSlots[0].botName ?: AppStrings.roleName(curLang, activeSlots[0].role)
                        val qLbl = activeSlots[1].botName ?: AppStrings.roleName(curLang, activeSlots[1].role)
                        NeuralChoreographyController.firePulse(
                            fromSlot = activeSlots[0].slotIndex,
                            toSlot = activeSlots[1].slotIndex,
                            routeLabel = "$bLbl ──⚡──▶ $qLbl",
                            message = tr(curLang, "patch ready — verify build & hover tests ✓", "补丁就绪 — 开始验证构建与注视测试 ✓"),
                            accentRgb = RgbColor(0.10f, 0.94f, 0.52f),
                            accentHex = 0xFF16A34AL,
                        )
                    }
                }
            }
            DemoShowcaseAction.TRIGGER_APPROVAL -> {
                val targetSlot = currentSlots.firstOrNull { it?.boundAgentId != null }
                val triggeredId = backend.triggerDemoApproval(targetSlot?.boundAgentId)
                val idx = currentSlots.indexOfFirst { it?.boundAgentId == triggeredId }
                if (idx >= 0) focusedSlotIndex = idx
                statusBanner = tr(
                    curLang,
                    "Approval Gate active — specialist stepped forward in +Z! Tap Approve to celebrate.",
                    "审批门控已触发 — 机器人已向前突出！点击“批准”体验通过动效。",
                )
            }
            DemoShowcaseAction.TRIGGER_ERROR -> {
                val qaSlot = currentSlots.firstOrNull { it?.role == AgentRolePreset.QA && it.boundAgentId != null }
                    ?: currentSlots.firstOrNull { it?.boundAgentId != null }
                val triggeredId = backend.triggerDemoError(qaSlot?.boundAgentId)
                val idx = currentSlots.indexOfFirst { it?.boundAgentId == triggeredId }
                if (idx >= 0) focusedSlotIndex = idx
                statusBanner = tr(
                    curLang,
                    "Simulated timeout error — coral wire active! Tap Retry or open Terminal to inspect trace.",
                    "已模拟连接超时故障 — 点击“重试”恢复或打开“终端”查看错误堆栈。",
                )
            }
            DemoShowcaseAction.LOW_QUOTA -> {
                onOpenAccountQuota()
                AccountQuotaController.setPolicy(LowQuotaPolicy.PAUSE_AND_ASK)
                AccountQuotaController.applyClaudeExhaustedPreset()
                statusBanner = tr(
                    curLang,
                    "Opened 3D Account Quota window (Claude 0%) — test one-tap fallback to Codex!",
                    "已打开 3D 账户额度窗口（Claude 0%）— 可一键切换至 Codex 备用模型！",
                )
            }
            DemoShowcaseAction.CYCLE_MISSION_IDEA -> {
                demoMissionPresetIdx = (demoMissionPresetIdx + 1) % demoMissionPresets.size
                val (enGoal, zhGoal) = demoMissionPresets[demoMissionPresetIdx]
                missionGoal = tr(curLang, enGoal, zhGoal)
                statusBanner = tr(curLang, "Loaded demo mission: $enGoal", "已载入演示任务：$zhGoal")
            }
            DemoShowcaseAction.RESET_DEMO -> {
                stopGuidedDemo(restoreBanner = false)
                AccountQuotaController.applyHealthyPreset()
                orbitByWorkspace.clear()
                selectedPaneId = null
                focusedSlotIndex = null
                backend.resetDemoSwarm()
                statusBanner = tr(
                    curLang,
                    "Demo swarm reset — healthy quotas & 4 initial agents restored.",
                    "已重置演示蜂群 — 已恢复健康额度与 4 个初始代理。",
                )
            }
        }
    }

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
                        val localizedConnStatus = if (isDemoMode) {
                            tr(
                                lang,
                                "Demo Mode · ${agents.size} live agents",
                                "演示模式 · ${agents.size} 个在线代理",
                            )
                        } else {
                            connectionState.statusMessage
                        }
                        Text(
                            text = localizedConnStatus,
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
                        text = if (filledSlots.isEmpty()) {
                            tr(lang, "· 1 Solo Orchestrator", "· 1 独立调度核心")
                        } else {
                            tr(lang, "· 1+${filledSlots.size} Neural Swarm", "· 1+${filledSlots.size} 神经蜂群")
                        },
                        color = SpatialPalette.Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    if (isDemoMode) {
                        CrystalBarDivider()
                        CrystalEyeButton(
                            label = tr(lang, "✦ Demo", "✦ 演示"),
                            active = showDemoShowcasePanel,
                            contentColor = if (showDemoShowcasePanel) SpatialPalette.Accent else SpatialPalette.TextSecondary,
                            onClick = { showDemoShowcasePanel = !showDemoShowcasePanel },
                            hoverKey = "hub_open_demo_window",
                        )
                    }
                    CrystalBarDivider()
                    CrystalEyeButton(
                        label = tr(lang, "? Tutorial", "? 引导"),
                        active = tutorialStepIndex != null,
                        contentColor = if (tutorialStepIndex != null) SpatialPalette.Accent else SpatialPalette.TextSecondary,
                        onClick = {
                            tutorialStepIndex = if (tutorialStepIndex == null) 0 else null
                        },
                        hoverKey = "hub_tutorial_btn",
                    )
                    CrystalBarDivider()
                    CrystalEyeButton(
                        label = tr(lang, "Clear Orbit", "清空轨道"),
                        contentColor = SpatialPalette.StatusError,
                        onClick = {
                            val targetWorkspace = activeWorkspacePath
                            val workspaceLabel = activeWorkspace?.name ?: activeWorkspacePath
                            val boundIds = currentSlots.mapNotNull { it?.boundAgentId }.distinct()
                            orbitClearEpochByWorkspace[targetWorkspace] =
                                (orbitClearEpochByWorkspace[targetWorkspace] ?: 0) + 1
                            setCurrentSlots(List(TeamOrbitHelper.ORBIT_CAPACITY) { null })
                            focusedSlotIndex = null
                            if (!isDemoMode && connectionState.connected) {
                                statusBanner = tr(
                                    lang,
                                    "Clearing orbit subagent panes for $workspaceLabel — keeping orchestrator…",
                                    "正在关闭 $workspaceLabel 的子代理面板 — 保留调度核心…",
                                )
                                clearingWorkspaces[targetWorkspace] =
                                    (clearingWorkspaces[targetWorkspace] ?: 0) + 1
                                coroutineScope.launch {
                                    try {
                                        backend.closeOrbitSubagentPanes(targetWorkspace, boundIds)
                                            .onSuccess { closed ->
                                                val curLang = AppLanguageController.language.value
                                                statusBanner = if (closed > 0) {
                                                    tr(
                                                        curLang,
                                                        "Cleared orbit — closed $closed subagent pane(s), orchestrator kept.",
                                                        "已清空轨道 — 关闭 $closed 个子代理面板，保留调度核心。",
                                                    )
                                                } else {
                                                    tr(
                                                        curLang,
                                                        "Cleared orbit — only orchestrator pane remains.",
                                                        "已清空轨道 — 仅保留调度核心面板。",
                                                    )
                                                }
                                            }
                                            .onFailure { err ->
                                                val curLang = AppLanguageController.language.value
                                                statusBanner = tr(
                                                    curLang,
                                                    "Cleared orbit slots (could not close pane: ${err.message ?: "SSH error"}).",
                                                    "已清空轨道槽位（关闭面板失败：${err.message ?: "SSH 错误"}）。",
                                                )
                                            }
                                    } finally {
                                        val left = (clearingWorkspaces[targetWorkspace] ?: 1) - 1
                                        if (left <= 0) clearingWorkspaces.remove(targetWorkspace)
                                        else clearingWorkspaces[targetWorkspace] = left
                                    }
                                }
                            } else {
                                if (isDemoMode && boundIds.isNotEmpty()) {
                                    coroutineScope.launch {
                                        backend.closeOrbitSubagentPanes(targetWorkspace, boundIds)
                                    }
                                }
                                statusBanner = tr(
                                    lang,
                                    "Cleared orbit for $workspaceLabel — only orchestrator remains.",
                                    "已清空 $workspaceLabel 轨道 — 仅保留调度核心。",
                                )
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
                        .onGloballyPositioned { tutorialTargetBounds[TutorialTargetId.WORKSPACES] = it.boundsInRoot() }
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
                            text = tr(lang, "WORKSPACES", "工作空间"),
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
                                    suppressedAutoOrchestratorWorkspaces =
                                        suppressedAutoOrchestratorWorkspaces - group.path
                                    selectedWorkspacePath = group.path
                                    focusedSlotIndex = null
                                },
                                onLongClick = {
                                    workspaceToClose = group
                                },
                            )
                        }
                    }

                    HorizontalDivider(color = SpatialPalette.DividerColor)

                    CrystalEyeButton(
                        label = tr(lang, "+ Add Workspace", "+ 添加工作空间"),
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
                        .onGloballyPositioned {
                            val b = it.boundsInRoot()
                            orbitStageBounds = b
                            tutorialTargetBounds[TutorialTargetId.ORBIT_STAGE] = b
                        }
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
                            val draggedLabel = AppStrings.roleName(lang, draggedRole!!)
                            Text(
                                text = tr(
                                    lang,
                                    "Drop $draggedLabel into 3D Orbit",
                                    "松手将${draggedLabel}放入 3D 轨道",
                                ),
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
                                    label = tr(lang, "↺ Launch", "↺ 启动动画"),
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
                                        statusBanner = tr(
                                            lang,
                                            "Conductor aura: ${nextCore.displayName}",
                                            "核心雕塑：${nextCore.displayName}",
                                        )
                                    },
                                    hoverKey = "cycle_core_sculpture",
                                )
                                if (orbitFreePose.isDisplaced) {
                                    CrystalBarDivider()
                                    CrystalEyeButton(
                                        label = tr(lang, "↺ Dock Orbit", "↺ 归位轨道"),
                                        contentColor = SpatialPalette.Accent,
                                        fontSize = 11.sp,
                                        height = 28.dp,
                                        horizontalPadding = 9.dp,
                                        onClick = {
                                            isReturningOrbit = true
                                            statusBanner = tr(
                                                lang,
                                                "Gliding 3D Orbit smoothly back to center hub.",
                                                "正在将 3D 轨道平滑收回主窗口中心。",
                                            )
                                        },
                                        hoverKey = "dock_orbit_home",
                                    )
                                }
                                CrystalBarDivider()
                                CrystalEyeButton(
                                    label = tr(lang, "✦ Desk Window", "✦ 桌面窗口"),
                                    contentColor = SpatialPalette.TextPrimary,
                                    fontSize = 11.sp,
                                    height = 28.dp,
                                    horizontalPadding = 9.dp,
                                    onClick = {
                                        onOpenDeskOrbit()
                                        statusBanner = tr(
                                            lang,
                                            "Opened separate 3D Desk Window! Grab its bottom bar to rest it on your desk.",
                                            "已打开独立 3D 桌面窗口！拖动底栏可将其放置在实体桌面上。",
                                        )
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
                            isOccluded = showHostDialog ||
                                showBotStyleDialog ||
                                showWorkspaceDialog ||
                                workspaceToClose != null ||
                                paneToClose != null ||
                                modelPickerTarget != null ||
                                tutorialStepIndex != null,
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
                                statusBanner = tr(
                                    lang,
                                    "Detached 3D Orbit into room! Grab its bottom bar to place it anywhere.",
                                    "已将 3D 轨道分离至桌面空间！拖动底栏可自由放置。",
                                )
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
                                    text = tr(
                                        lang,
                                        "✦ Release to detach 3D Orbit into room",
                                        "✦ 松手将 3D 轨道分离至桌面空间",
                                    ),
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
                                    text = "✦ ${AppStrings.guidedDemoCaption(lang, activeTourStep.phase)}",
                                    color = SpatialPalette.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                CrystalEyeButton(
                                    label = tr(lang, "Stop", "停止"),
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
                                text = tr(lang, "✦ Waking Neural Constellation…", "✦ 正在唤醒神经星群…"),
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
                                val resetTxt = AppStrings.quotaResetLabel(lang, q.resetLabel)
                                val lowRoleLbl = AppStrings.roleName(lang, lowSlot.role)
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
                                        text = tr(
                                            lang,
                                            "⚠ ${rt.label} quota low (${q.remainingPercent}% · $resetTxt)",
                                            "⚠ ${rt.label} 额度不足（${q.remainingPercent}% · $resetTxt）",
                                        ),
                                        color = lowColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (best != null) {
                                        CrystalBarDivider()
                                        CrystalEyeButton(
                                            label = tr(
                                                lang,
                                                "Switch → ${best.runtime.label} (${best.remainingPercent}%)",
                                                "切换 → ${best.runtime.label}（${best.remainingPercent}%）",
                                            ),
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
                                                statusBanner = tr(
                                                    lang,
                                                    "Switched $lowRoleLbl → ${best.runtime.label} (${best.remainingPercent}% left)!",
                                                    "已将 $lowRoleLbl 切换至 ${best.runtime.label}（剩余 ${best.remainingPercent}%）！",
                                                )
                                                NeuralChoreographyController.triggerCelebration(
                                                    tr(
                                                        lang,
                                                        "Switched $lowRoleLbl → ${best.runtime.label} (${best.remainingPercent}%)!",
                                                        "已切换 $lowRoleLbl → ${best.runtime.label}（${best.remainingPercent}%）！",
                                                    )
                                                )
                                            },
                                            hoverKey = "low_quota_switch_${activeLowQuotaSlotIndex}_${best.runtime.cliName}",
                                        )
                                    }
                                    CrystalBarDivider()
                                    CrystalEyeButton(
                                        label = tr(lang, "Quota", "额度"),
                                        contentColor = SpatialPalette.Accent,
                                        fontSize = 11.sp,
                                        height = 28.dp,
                                        horizontalPadding = 8.dp,
                                        onClick = onOpenAccountQuota,
                                        hoverKey = "low_quota_open_dialog",
                                    )
                                    CrystalEyeButton(
                                        label = tr(lang, "Pause", "暂停"),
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
                                            statusBanner = tr(
                                                lang,
                                                "Paused $lowRoleLbl (${rt.label} at ${q.remainingPercent}%).",
                                                "已暂停 $lowRoleLbl（${rt.label} 剩余 ${q.remainingPercent}%）。",
                                            )
                                        },
                                        hoverKey = "low_quota_pause_$activeLowQuotaSlotIndex",
                                    )
                                }
                            }
                        } else if (launchFrame.bottomAlpha > 0.01f && filledSlots.isEmpty() && !isDragHovering && launchFrame.brandCurtainAlpha <= 0.01f) {
                            Text(
                                text = tr(
                                    lang,
                                    "1-Bot Solo Orchestrator active · Pinch & drag the 3D orbit anywhere in space, or drag roles from right",
                                    "独立调度核心已就绪 · 可捏合拖动 3D 轨道，或从右侧拖入专职代理角色",
                                ),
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
                                    val targetWorkspace = activeWorkspacePath
                                    val removedBoundId = slot?.boundAgentId
                                    val removedName = bound?.name ?: slot?.botName ?: ""
                                    setCurrentSlots(TeamOrbitHelper.removeSlot(currentSlots, i))
                                    if (focusedSlotIndex == i) focusedSlotIndex = null
                                    if (removedBoundId != null && (isDemoMode || connectionState.connected)) {
                                        clearingWorkspaces[targetWorkspace] =
                                            (clearingWorkspaces[targetWorkspace] ?: 0) + 1
                                        coroutineScope.launch {
                                            try {
                                                backend.closeAgentPane(removedBoundId)
                                                    .onSuccess { closed ->
                                                        if (closed) {
                                                            val curLang = AppLanguageController.language.value
                                                            statusBanner = tr(
                                                                curLang,
                                                                "Removed $removedName and closed its pane.",
                                                                "已移除 $removedName 并关闭对应终端面板。",
                                                            )
                                                        }
                                                    }
                                            } finally {
                                                val left = (clearingWorkspaces[targetWorkspace] ?: 1) - 1
                                                if (left <= 0) clearingWorkspaces.remove(targetWorkspace)
                                                else clearingWorkspaces[targetWorkspace] = left
                                            }
                                        }
                                    }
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
                                        label = tr(lang, "Approve", "批准"),
                                        contentColor = SpatialPalette.StatusRunning,
                                        onClick = {
                                            coroutineScope.launch {
                                                backend.approve(focusedAgent.id)
                                                NeuralChoreographyController.triggerCelebration(
                                                    tr(
                                                        lang,
                                                        "Approved ${focusedAgent.name} — emerald neural surge!",
                                                        "已批准 ${focusedAgent.name} — 翡翠能量脉冲已触发！",
                                                    )
                                                )
                                            }
                                        },
                                        hoverKey = "focus_approve_${focusedAgent.id}",
                                    )
                                    CrystalEyeButton(
                                        label = tr(lang, "Reject", "拒绝"),
                                        contentColor = SpatialPalette.StatusError,
                                        onClick = { coroutineScope.launch { backend.reject(focusedAgent.id) } },
                                        hoverKey = "focus_reject_${focusedAgent.id}",
                                    )
                                }
                                AgentStatus.ERROR -> {
                                    CrystalEyeButton(
                                        label = tr(lang, "Retry", "重试"),
                                        contentColor = SpatialPalette.Accent,
                                        onClick = { coroutineScope.launch { backend.retry(focusedAgent.id) } },
                                        hoverKey = "focus_retry_${focusedAgent.id}",
                                    )
                                }
                                else -> Unit
                            }

                            CrystalEyeButton(
                                label = tr(lang, "Terminal", "终端"),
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
                        .onGloballyPositioned { tutorialTargetBounds[TutorialTargetId.ROLE_ORBIT] = it.boundsInRoot() }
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
                            label = tr(lang, "Role Orbit", "角色轨道"),
                            active = rightTab == RightColumnTab.ROLE_ORBIT,
                            fillWidth = true,
                            modifier = Modifier.weight(1f),
                            onClick = { rightTab = RightColumnTab.ROLE_ORBIT },
                            hoverKey = "tab_role_orbit",
                        )
                        CrystalBarDivider()
                        CrystalEyeButton(
                            label = tr(lang, "Panes (${workspaceAgents.size})", "终端面板 (${workspaceAgents.size})"),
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
                                    text = tr(lang, "ORCHESTRATOR", "调度核心"),
                                    color = SpatialPalette.TextMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = tr(lang, "Center", "中心"),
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
                                    add(tr(lang, "Default", "默认"))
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
                                        text = tr(lang, "Model ▾", "模型 ▾"),
                                        color = SpatialPalette.Accent,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = SpatialPalette.DividerColor)

                        Text(
                            text = tr(lang, "SUBAGENTS", "子代理"),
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
                            label = tr(lang, "✦ Auto-Fill 4-Bot Team", "✦ 一键配齐 4 机器人团队"),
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
                                    val addedIndices = newlyAdded.map { it.first }.toSet()
                                    pendingSpawnSlotsByWorkspace[targetWorkspace] =
                                        (pendingSpawnSlotsByWorkspace[targetWorkspace] ?: emptySet()) + addedIndices
                                    statusBanner = tr(
                                        lang,
                                        "Opening ${newlyAdded.size} bot-named pane(s) in $targetWorkspace…",
                                        "正在 $targetWorkspace 中打开 ${newlyAdded.size} 个机器人终端面板…",
                                    )
                                    coroutineScope.launch {
                                        var openedCount = 0
                                        var lastError: String? = null
                                        try {
                                            val orchBotDisplay = BotStyleCatalog.optionForAssetPath(
                                                BotStyleCatalog.resolveOrchestratorAssetPath(selectedBotStyle)
                                            )?.let { BotStyleCatalog.cleanBotDisplayName(it) } ?: "Pink Orb"
                                            backend.ensureOrchestratorPane(
                                                workspacePath = targetWorkspace,
                                                runtime = selectedRuntime,
                                                provider = selectedProvider,
                                                model = selectedModel,
                                                botDisplayName = orchBotDisplay,
                                            )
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
                                                        backend.closeAgentPane(session.id)
                                                        return@onSuccess
                                                    }
                                                    openedCount++
                                                    val resolvedWs = TeamOrbitHelper.normalizePath(session.workspace)
                                                    fun bindSlot(wsKey: String) {
                                                        val cur = orbitByWorkspace[wsKey] ?: return
                                                        if (cur.getOrNull(slotIdx)?.role == slot.role) {
                                                            orbitByWorkspace[wsKey] = cur.mapIndexed { idx, s ->
                                                                if (idx == slotIdx && s != null) s.copy(boundAgentId = session.id) else s
                                                            }
                                                        }
                                                    }
                                                    bindSlot(targetWorkspace)
                                                    if (resolvedWs.isNotEmpty() && resolvedWs != targetWorkspace) {
                                                        if (targetWorkspace == "~" && orbitByWorkspace[resolvedWs]?.none { it != null } != false) {
                                                            orbitByWorkspace[resolvedWs] = orbitByWorkspace[targetWorkspace]
                                                                ?: List(TeamOrbitHelper.ORBIT_CAPACITY) { null }
                                                        } else {
                                                            bindSlot(resolvedWs)
                                                        }
                                                        if (targetWorkspace == "~") {
                                                            selectedWorkspacePath = resolvedWs
                                                        }
                                                    }
                                                }.onFailure { err ->
                                                    lastError = err.message ?: "SSH error"
                                                }
                                            }
                                        } finally {
                                            val rem = (pendingSpawnSlotsByWorkspace[targetWorkspace] ?: emptySet()) - addedIndices
                                            if (rem.isEmpty()) pendingSpawnSlotsByWorkspace.remove(targetWorkspace)
                                            else pendingSpawnSlotsByWorkspace[targetWorkspace] = rem
                                        }
                                        if ((orbitClearEpochByWorkspace[targetWorkspace] ?: 0) == spawnEpoch) {
                                            val curLang = AppLanguageController.language.value
                                            statusBanner = if (lastError == null) {
                                                tr(
                                                    curLang,
                                                    "Opened $openedCount bot-named pane(s) for 4-bot team ($summary).",
                                                    "已为 4 机器人团队打开 $openedCount 个终端面板（$summary）。",
                                                )
                                            } else {
                                                tr(
                                                    curLang,
                                                    "Opened $openedCount/${newlyAdded.size} pane(s) ($lastError).",
                                                    "已打开 $openedCount/${newlyAdded.size} 个面板（$lastError）。",
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    statusBanner = tr(
                                        lang,
                                        "Auto-filled 4-bot team ($summary) in 3D orbit!",
                                        "已在 3D 轨道中一键配齐 4 机器人团队（$summary）！",
                                    )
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
                                    text = tr(
                                        lang,
                                        "No live panes in this workspace yet.\nDrag roles into orbit & click Run Team Together.",
                                        "当前工作空间暂无活跃终端面板。\n将角色拖入轨道并点击“团队执行”。",
                                    ),
                                    color = SpatialPalette.TextSecondary,
                                    fontSize = 12.sp,
                                )
                            }
                        } else {
                            val boundIdsInOrbit = remember(currentSlots) {
                                currentSlots.mapNotNull { it?.boundAgentId }.toSet()
                            }
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(bottom = 4.dp),
                            ) {
                                items(workspaceAgents, key = { it.id }) { agent ->
                                    val isOrchestratorPane = agent.id.equals("orchestrator", ignoreCase = true) ||
                                        agent.name.equals("orchestrator", ignoreCase = true) ||
                                        agent.roleId.equals("orchestrator", ignoreCase = true) ||
                                        agent.role.equals("orchestrator", ignoreCase = true)
                                    val matchingSlotIdx = currentSlots.indexOfFirst { it?.boundAgentId == agent.id }
                                    val isSelectedPane = selectedPaneId == agent.id ||
                                        (matchingSlotIdx >= 0 && focusedSlotIndex == matchingSlotIdx)
                                    CompactPaneCard(
                                        agent = agent,
                                        selected = isSelectedPane,
                                        inOrbit = agent.id in boundIdsInOrbit,
                                        canClose = !isOrchestratorPane && (isDemoMode || connectionState.connected),
                                        onSelect = {
                                            selectedPaneId = agent.id
                                            if (matchingSlotIdx >= 0) {
                                                focusedSlotIndex = matchingSlotIdx
                                            }
                                        },
                                        onRequestClose = { paneToClose = agent },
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
                    .onGloballyPositioned { tutorialTargetBounds[TutorialTargetId.MISSION_BAR] = it.boundsInRoot() }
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
                    text = tr(lang, "Mission", "协同任务"),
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
                            tr(lang, "Type a shared mission for the team…", "输入下发给代理团队的协同任务…"),
                            color = SpatialPalette.TextMuted,
                            fontSize = 12.sp,
                        )
                    },
                    singleLine = true,
                    colors = fieldColors,
                )

                CrystalBarDivider()

                CrystalEyeButton(
                    label = if (isLaunchingTeam) {
                        tr(lang, "Launching…", "启动中…")
                    } else {
                        tr(lang, "▶ Run Team", "▶ 团队执行")
                    },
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
                        statusBanner = tr(
                            lang,
                            "Launching ${launchSlots.size}-bot team in $activeWorkspacePath…",
                            "正在 $activeWorkspacePath 启动 ${launchSlots.size} 机器人团队…",
                        )
                        coroutineScope.launch {
                            val result = backend.launchTeam(
                                workspacePath = activeWorkspacePath,
                                slots = launchSlots,
                                sharedGoal = missionGoal,
                            )
                            isLaunchingTeam = false
                            val curLang = AppLanguageController.language.value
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
                                statusBanner = tr(
                                    curLang,
                                    "Running ${spawned.size}-bot swarm together in ${activeWorkspace?.name ?: activeWorkspacePath}!",
                                    "正在 ${activeWorkspace?.name ?: activeWorkspacePath} 中协同运行 ${spawned.size} 个机器人代理！",
                                )
                                // Fire real green message pips as the Orchestrator dispatches the shared mission
                                val dispatchedGoal = missionGoal.trim().ifBlank {
                                    tr(curLang, "Run team mission", "执行团队任务")
                                }.take(44)
                                coroutineScope.launch {
                                    for (slot in launchSlots) {
                                        val botLabel = slot.botName ?: AppStrings.roleName(curLang, slot.role)
                                        NeuralChoreographyController.firePulse(
                                            fromSlot = -1,
                                            toSlot = slot.slotIndex,
                                            routeLabel = tr(curLang, "Orchestrator ──⚡──▶ $botLabel", "调度核心 ──⚡──▶ $botLabel"),
                                            message = dispatchedGoal,
                                            accentRgb = RgbColor(0.10f, 0.94f, 0.52f),
                                            accentHex = 0xFF16A34AL,
                                        )
                                        delay(140L)
                                    }
                                }
                            }.onFailure { err ->
                                statusBanner = tr(
                                    curLang,
                                    "Team launch error: ${err.message}",
                                    "团队启动失败：${err.message}",
                                )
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
                    text = "${AppStrings.roleName(lang, role)} (${selectedRuntime.label})",
                    color = SpatialPalette.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // Left-Attached Cloud Crystal Demo Showcase Augment (sticks rigidly to Hub left edge when Hub moves!)
        if (isDemoMode && showDemoShowcasePanel) {
            DemoShowcaseAugment(
                onAction = { action -> handleDemoShowcaseAction(action) },
                onClose = { showDemoShowcasePanel = false },
                contentAlpha = launchFrame.augmentAlpha,
                language = lang,
            )
        }

        // Right-Attached Cloud Crystal Terminal Task Stack & Account Quota Augments
        // (stick rigidly 1:1 to Hub right edge when Hub moves or rotates in 3D space!)
        HubRightDockAugments(
            backend = backend,
            contentAlpha = launchFrame.augmentAlpha,
        )

        // Floating Cloud Crystal Bottom Control Bar anchored strictly BELOW the window edge
        HubControlAugment(
            isDemoMode = isDemoMode,
            connected = connectionState.connected,
            hostLabel = activeProfile?.displayLabel(),
            botStyleLabel = AppStrings.botShortLabel(lang, selectedBotStyle),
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
            language = lang,
            onToggleLanguage = { AppLanguageController.toggle() },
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
                    val styleName = AppStrings.botLabel(lang, style)
                    statusBanner = tr(
                        lang,
                        "Switched 3D bot style to $styleName.",
                        "已切换 3D 机器人外观为 $styleName。",
                    )
                },
                onSelectCoreSculpture = { core ->
                    CoreSculptureController.selectCore(core)
                    statusBanner = tr(
                        lang,
                        "Workspace core sculpture: ${core.displayName}.",
                        "工作空间核心雕塑：${core.displayName}。",
                    )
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
                        suppressedAutoOrchestratorWorkspaces =
                            suppressedAutoOrchestratorWorkspaces - resolved
                        if (workspaceGroups.none { it.path == resolved } && resolved !in customWorkspacePaths) {
                            customWorkspacePaths = customWorkspacePaths + resolved
                        }
                        selectedWorkspacePath = resolved
                        focusedSlotIndex = null
                        statusBanner = tr(
                            lang,
                            "Switched to workspace $resolved — drag roles into orbit!",
                            "已切换至工作空间 $resolved — 可拖动角色加入 3D 轨道！",
                        )
                    }
                    showWorkspaceDialog = false
                },
                onDismiss = { showWorkspaceDialog = false },
            )
        }

        val pendingCloseWorkspace = workspaceToClose
        if (pendingCloseWorkspace != null) {
            CloseWorkspaceConfirmDialog(
                workspaceName = pendingCloseWorkspace.name,
                workspacePath = pendingCloseWorkspace.path,
                paneCount = pendingCloseWorkspace.agents.size,
                isDemoMode = isDemoMode,
                onDismiss = { workspaceToClose = null },
                onConfirm = {
                    val target = pendingCloseWorkspace
                    workspaceToClose = null
                    val targetPath = target.path
                    suppressedAutoOrchestratorWorkspaces =
                        suppressedAutoOrchestratorWorkspaces + targetPath
                    clearingWorkspaces[targetPath] = (clearingWorkspaces[targetPath] ?: 0) + 1
                    orbitClearEpochByWorkspace[targetPath] = (orbitClearEpochByWorkspace[targetPath] ?: 0) + 1
                    pendingSpawnSlotsByWorkspace.remove(targetPath)
                    orbitByWorkspace.remove(targetPath)
                    customWorkspacePaths = customWorkspacePaths.filterNot { it == targetPath }
                    if (selectedWorkspacePath == targetPath || activeWorkspacePath == targetPath) {
                        selectedWorkspacePath = workspaceGroups
                            .firstOrNull { it.path != targetPath }
                            ?.path
                            .orEmpty()
                        focusedSlotIndex = null
                    }
                    val curLang = AppLanguageController.language.value
                    statusBanner = tr(
                        curLang,
                        "Closing workspace \"${target.name}\"…",
                        "正在关闭工作空间“${target.name}”…",
                    )
                    coroutineScope.launch {
                        try {
                            val res = backend.closeWorkspace(targetPath)
                            val doneLang = AppLanguageController.language.value
                            res.onSuccess { closed ->
                                statusBanner = tr(
                                    doneLang,
                                    "Closed workspace \"${target.name}\" ($closed panes closed).",
                                    "已关闭工作空间“${target.name}”（已结束 $closed 个面板）。",
                                )
                            }.onFailure { err ->
                                statusBanner = tr(
                                    doneLang,
                                    "Could not close workspace \"${target.name}\": ${err.message}",
                                    "关闭工作空间“${target.name}”失败：${err.message}",
                                )
                            }
                        } finally {
                            val left = (clearingWorkspaces[targetPath] ?: 1) - 1
                            if (left <= 0) clearingWorkspaces.remove(targetPath)
                            else clearingWorkspaces[targetPath] = left
                        }
                    }
                },
            )
        }

        val pendingClosePane = paneToClose
        if (pendingClosePane != null) {
            val isPaneInOrbit = currentSlots.any { it?.boundAgentId == pendingClosePane.id }
            ClosePaneConfirmDialog(
                paneName = pendingClosePane.name,
                paneMeta = "${pendingClosePane.role} • ${pendingClosePane.model}",
                inOrbit = isPaneInOrbit,
                isDemoMode = isDemoMode,
                onDismiss = { paneToClose = null },
                onConfirm = {
                    val target = pendingClosePane
                    paneToClose = null
                    if (selectedPaneId == target.id) selectedPaneId = null
                    val targetWorkspace = activeWorkspacePath
                    val slotIdx = currentSlots.indexOfFirst { it?.boundAgentId == target.id }
                    if (slotIdx >= 0) {
                        setCurrentSlots(TeamOrbitHelper.removeSlot(currentSlots, slotIdx))
                        if (focusedSlotIndex == slotIdx) focusedSlotIndex = null
                    }
                    clearingWorkspaces[targetWorkspace] =
                        (clearingWorkspaces[targetWorkspace] ?: 0) + 1
                    coroutineScope.launch {
                        try {
                            backend.closeAgentPane(target.id)
                                .onSuccess { closed ->
                                    if (closed) {
                                        val curLang = AppLanguageController.language.value
                                        statusBanner = tr(
                                            curLang,
                                            "Closed pane '${target.name}'.",
                                            "已关闭终端面板 '${target.name}'。",
                                        )
                                    }
                                }
                        } finally {
                            val left = (clearingWorkspaces[targetWorkspace] ?: 1) - 1
                            if (left <= 0) clearingWorkspaces.remove(targetWorkspace)
                            else clearingWorkspaces[targetWorkspace] = left
                        }
                    }
                },
            )
        }

        val activePicker = modelPickerTarget
        if (activePicker != null) {
            val editingSlot = activePicker.slotIndex?.let { currentSlots.getOrNull(it) }
            val pickerRuntime = editingSlot?.runtime ?: selectedRuntime
            val pickerProvider = if (editingSlot != null) editingSlot.provider else selectedProvider
            val pickerModel = if (editingSlot != null) editingSlot.model else selectedModel
            val pickerTitle = if (editingSlot != null) {
                val roleLbl = AppStrings.roleName(lang, editingSlot.role)
                tr(lang, "$roleLbl · Runtime & Model", "$roleLbl · 运行时与模型")
            } else {
                tr(lang, "Orchestrator · Model", "调度核心 · 模型")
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
                        val roleLbl = AppStrings.roleName(lang, editingSlot.role)
                        statusBanner = tr(
                            lang,
                            "Updated $roleLbl → $summary.",
                            "已更新 $roleLbl → $summary。",
                        )
                    } else {
                        selectedRuntime = chosenRuntime
                        selectedProviderByRuntime = selectedProviderByRuntime + (chosenRuntime to chosenProvider)
                        selectedModelByRuntime = selectedModelByRuntime + (chosenRuntime to chosenModel)
                        val provTxt = chosenProvider ?: tr(lang, "Auto", "自动")
                        val modelTxt = chosenModel?.let { ModelProviderCatalog.shortModelLabel(it) }
                            ?: tr(lang, "Default", "默认")
                        statusBanner = tr(
                            lang,
                            "Orchestrator (${chosenRuntime.label}): $provTxt · $modelTxt.",
                            "调度核心 (${chosenRuntime.label})：$provTxt · $modelTxt。",
                        )
                    }
                    modelPickerTarget = null
                },
            )
        }

        val activeTutorialStep = tutorialStepIndex
        if (activeTutorialStep != null) {
            SpatialTutorialOverlay(
                stepIndex = activeTutorialStep,
                targetBounds = tutorialTargetBounds,
                onPrev = {
                    tutorialStepIndex = (activeTutorialStep - 1).coerceAtLeast(0)
                },
                onNext = {
                    val lastIdx = SpatialTutorialCatalog.steps.lastIndex
                    tutorialStepIndex = if (activeTutorialStep < lastIdx) activeTutorialStep + 1 else null
                },
                onDismiss = { tutorialStepIndex = null },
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
    onLongClick: () -> Unit = {},
) {
    val lang = currentAppLanguage()
    // Matches PICO Settings sidebar rows: bare ink on glass at rest, crisp frosted-white capsule when
    // selected or eye-focused! Long-press opens the Close Workspace confirmation dialog.
    CrystalEyeItemContainer(
        selected = selected,
        showSelectedCapsule = true,
        cornerRadius = 18.dp,
        hoverKey = "ws_${group.path}",
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        onLongClick = onLongClick,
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
                        tr(lang, "${group.needsApprovalCount} gate", "${group.needsApprovalCount} 项待审批")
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
                    text = tr(lang, "$orbitCount/4 in orbit", "$orbitCount/4 在轨道中"),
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
    val lang = currentAppLanguage()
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
                    text = tr(lang, "Slot ${slotIndex + 1} · Open", "槽位 ${slotIndex + 1} · 空闲"),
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
                    val roleLbl = AppStrings.roleName(lang, slot.role)
                    Text(
                        text = if (paneOrBotLabel != null) {
                            "$paneOrBotLabel · $roleLbl"
                        } else {
                            roleLbl
                        },
                        color = if (isFocused) SpatialPalette.Accent else SpatialPalette.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = boundAgent?.let { AppStrings.statusLabel(lang, it.status) }
                            ?: TeamOrbitHelper.formatSlotRuntimeSummary(slot),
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
    val lang = currentAppLanguage()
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
                val roleLbl = AppStrings.roleName(lang, role)
                Text(
                    text = if (assignedSlot != null && paneOrBotLabel != null) {
                        "$paneOrBotLabel · $roleLbl"
                    } else {
                        roleLbl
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
                        AppStrings.roleDescription(lang, role)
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
                    label = tr(lang, "Model", "模型"),
                    contentColor = SpatialPalette.Accent,
                    fontSize = 11.sp,
                    height = 26.dp,
                    horizontalPadding = 8.dp,
                    onClick = { onConfigureModel(assignedSlot.slotIndex) },
                    hoverKey = "role_model_${role.id}_${assignedSlot.slotIndex}",
                )
            } else {
                Text(
                    text = tr(lang, "+ Add", "+ 添加"),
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
    selected: Boolean = false,
    inOrbit: Boolean = false,
    canClose: Boolean = false,
    onSelect: () -> Unit = {},
    onRequestClose: () -> Unit = {},
    onPopOut: () -> Unit,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onRetry: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val lang = currentAppLanguage()
    // Matches WorkspaceItemRow: bare translucent Cloud Crystal glass at rest, crisp frosted-white
    // capsule when eye-focused or selected; long-press opens Close Pane confirmation dialog.
    CrystalEyeItemContainer(
        selected = selected,
        showSelectedCapsule = true,
        cornerRadius = 18.dp,
        hoverKey = "pane_card_${agent.id}",
        modifier = Modifier.fillMaxWidth(),
        onClick = onSelect,
        onLongClick = if (canClose) onRequestClose else null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = agent.name,
                    color = if (inOrbit) SpatialPalette.Accent else SpatialPalette.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (inOrbit) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = tr(lang, "In Orbit", "在轨道"),
                        color = SpatialPalette.Accent,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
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
                            label = tr(lang, "Approve", "批准"),
                            contentColor = SpatialPalette.StatusRunning,
                            fontSize = 11.sp,
                            height = 28.dp,
                            horizontalPadding = 8.dp,
                            onClick = onApprove,
                            hoverKey = "pane_app_${agent.id}",
                        )
                        CrystalEyeButton(
                            label = tr(lang, "Reject", "拒绝"),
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
                            label = tr(lang, "Retry", "重试"),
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
                            label = tr(lang, "Pause", "暂停"),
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
                            label = tr(lang, "Resume", "继续"),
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
                    label = tr(lang, "Terminal", "终端"),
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
