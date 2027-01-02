package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.spatialagents.app.backend.AccountQuotaController
import com.spatialagents.app.backend.AgentGraphEdge
import com.spatialagents.app.backend.AgentGraphNode
import com.spatialagents.app.backend.AgentRolePreset
import com.spatialagents.app.backend.AgentRuntimeOption
import com.spatialagents.app.backend.BackendMode
import com.spatialagents.app.backend.DemoTourPhase
import com.spatialagents.app.backend.DemoTourState
import com.spatialagents.app.backend.GraphNodeState
import com.spatialagents.app.backend.GuidedDemoScript
import com.spatialagents.app.backend.KanbanStageCounts
import com.spatialagents.app.backend.OrbitSlotAssignment
import com.spatialagents.app.backend.OrchestratorAutoLinker
import com.spatialagents.app.backend.ProjectWorkspaceGroup
import com.spatialagents.app.backend.QuotaHealth
import com.spatialagents.app.backend.SwitchableAgentBackend
import com.spatialagents.app.backend.TeamOrbitHelper
import com.spatialagents.app.spatial.BotStyleCatalog
import com.spatialagents.app.spatial.BotStyleController
import com.spatialagents.app.spatial.CoreSculptureController
import com.spatialagents.app.spatial.KanbanViewportPx
import com.spatialagents.app.spatial.NeuralChoreographyController
import com.spatialagents.app.spatial.SpatialAudioAlerts
import com.spatialagents.app.spatial.SpatialLaunchAnimator
import com.spatialagents.app.spatial.SwarmOrbitStateController
import com.spatialagents.app.voice.SpatialVoiceController
import com.spatialagents.app.voice.VoiceCommandRouter
import com.spatialagents.app.voice.VoiceIntent
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private data class ModelPickerTarget(val slotIndex: Int?)

private val ORCH_ACCENT_PINK = Color(0xFFC81E68)

/**
 * Main **3D Orchestrator Auto-Link Agent Graph** Cockpit (`agent_hub`) for PICO OS 6.3 Shared Space MR.
 *
 * Two-step user paradigm:
 * 1. **Step 1 — User chooses their agents** (tap or drag specialists onto the open 3D canvas).
 * 2. **Step 2 — User gives any goal** (voice, typed, or scenario chip) → the Root **Orchestrator**
 *    decides the optimal topology and dynamically links the user's chosen agents in 3D space!
 *
 * Spatial wings:
 * - **Left Curved Wing (`+14°` Augment):** [HubLeftDockAugment] — **Workspaces only** (no Quota).
 * - **Right Curved Wing (`-16°` Augment):** [HubRightDockAugments] — Changes Diff / Timeline / Terminal.
 * - **Bottom Floating Control Bar:** [HubControlAugment] strictly outside the bottom window edge.
 */
@Composable
fun AgentHubScreen(
    backend: SwitchableAgentBackend,
    onPopOutAgent: (String) -> Unit,
    onOpenQuota: () -> Unit = {},
) {
    val lang = currentAppLanguage()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val connectionState by backend.connectionState.collectAsState()
    val agents by backend.agents.collectAsState()
    val savedProfiles by backend.savedProfiles.collectAsState()
    val activeProfile by backend.activeProfile.collectAsState()
    val selectedBotStyle by BotStyleController.style.collectAsState()
    val selectedCoreStyle by CoreSculptureController.coreStyle.collectAsState()
    val showThoughtShards by CoreSculptureController.showThoughtShards.collectAsState()
    val showRoleHalos by CoreSculptureController.showRoleHalos.collectAsState()
    val showRippleBase by CoreSculptureController.showRippleBase.collectAsState()
    val deskSwitchRequest by SwarmOrbitStateController.runtimeSwitchRequest.collectAsState()
    val quotaState by AccountQuotaController.state.collectAsState()

    val voiceController = remember(context) { SpatialVoiceController(context) }
    val voiceState by voiceController.state.collectAsState()
    var audioMuted by remember { mutableStateOf(SpatialAudioAlerts.globalMuted) }

    var autoLinkJob by remember { mutableStateOf<Job?>(null) }
    var demoTourJob by remember { mutableStateOf<Job?>(null) }
    var demoTourState by remember { mutableStateOf(DemoTourState()) }
    var isOrchestratorThinking by remember { mutableStateOf(false) }

    // Smooth non-blank Spatial Launch Choreography
    var sceneReady by remember { mutableStateOf(false) }
    var launchElapsedSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        delay(350L)
        if (!sceneReady) sceneReady = true
    }
    LaunchedEffect(sceneReady) {
        if (!sceneReady) return@LaunchedEffect
        launchElapsedSec = 0f
        var startNs = 0L
        while (launchElapsedSec < SpatialLaunchAnimator.LAUNCH_DURATION_SEC) {
            withFrameNanos { frameNs ->
                if (startNs == 0L) startNs = frameNs
                launchElapsedSec = ((frameNs - startNs) / 1_000_000_000f)
                    .coerceIn(0f, SpatialLaunchAnimator.LAUNCH_DURATION_SEC)
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            autoLinkJob?.cancel()
            demoTourJob?.cancel()
            voiceController.release()
        }
    }
    val launchFrame = SpatialLaunchAnimator.evaluate(launchElapsedSec)

    // Dialog & overlay state
    var showHostDialog by remember { mutableStateOf(false) }
    var showBotStyleDialog by remember { mutableStateOf(false) }
    var showWorkspaceDialog by remember { mutableStateOf(false) }
    var workspaceToClose by remember { mutableStateOf<ProjectWorkspaceGroup?>(null) }
    var modelPickerTarget by remember { mutableStateOf<ModelPickerTarget?>(null) }
    var tutorialStepIndex by remember { mutableStateOf<Int?>(null) }
    var showDemoShowcasePanel by remember { mutableStateOf(false) }
    val tutorialTargetBounds = remember { mutableStateMapOf<TutorialTargetId, Rect>() }

    // Workspace, runtime & goal states
    var customWorkspacePaths by remember { mutableStateOf(listOf<String>()) }
    var selectedWorkspacePath by remember { mutableStateOf("") }
    var suppressedAutoOrchestratorWorkspaces by remember { mutableStateOf(setOf<String>()) }
    var selectedRuntime by remember { mutableStateOf(AgentRuntimeOption.AGY) }
    var selectedProviderByRuntime by remember { mutableStateOf<Map<AgentRuntimeOption, String?>>(emptyMap()) }
    var selectedModelByRuntime by remember { mutableStateOf<Map<AgentRuntimeOption, String?>>(emptyMap()) }
    val selectedProvider = selectedProviderByRuntime[selectedRuntime]
    val selectedModel = selectedModelByRuntime[selectedRuntime]

    var goalInput by remember { mutableStateOf("") }
    var selectedNodeId by remember { mutableStateOf(OrchestratorAutoLinker.ORCHESTRATOR_NODE_ID) }
    var reasoningEn by remember {
        mutableStateOf("Orchestrator ready — choose your agents above, then give a goal to auto-link them.")
    }
    var reasoningZh by remember {
        mutableStateOf("调度核心就绪 — 先在上方挑选代理，再输入目标即可自动连线。")
    }

    // Per-workspace chosen agents (`orbitByWorkspace`), graph nodes & Orchestrator-decided edges
    val orbitByWorkspace = remember { mutableStateMapOf<String, List<OrbitSlotAssignment?>>() }
    val graphNodesByWorkspace = remember { mutableStateMapOf<String, List<AgentGraphNode>>() }
    val graphEdgesByWorkspace = remember { mutableStateMapOf<String, List<AgentGraphEdge>>() }
    val pendingSpawnSlotsByWorkspace = remember { mutableStateMapOf<String, Set<Int>>() }
    val clearingWorkspaces = remember { mutableStateMapOf<String, Int>() }

    // Canvas coordinates & drag-to-add agent state
    var canvasRootTopLeft by remember { mutableStateOf(Offset.Zero) }
    var canvasBoundsRoot by remember { mutableStateOf(Rect.Zero) }
    var canvasViewportPx by remember { mutableStateOf(KanbanViewportPx(1180f, 500f)) }
    val nodeAnchorsPx = remember { mutableStateMapOf<String, GraphNodeAnchorsPx>() }
    var draggedRole by remember { mutableStateOf<AgentRolePreset?>(null) }
    var dragRootOffset by remember { mutableStateOf(Offset.Zero) }

    val isDemoMode = connectionState.mode == BackendMode.DEMO
    val agentsById = remember(agents) { agents.associateBy { it.id } }

    LaunchedEffect(connectionState.mode) {
        autoLinkJob?.cancel()
        orbitByWorkspace.clear()
        graphNodesByWorkspace.clear()
        graphEdgesByWorkspace.clear()
        pendingSpawnSlotsByWorkspace.clear()
        clearingWorkspaces.clear()
        suppressedAutoOrchestratorWorkspaces = emptySet()
        selectedNodeId = OrchestratorAutoLinker.ORCHESTRATOR_NODE_ID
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

    // Seed / sync chosen specialist slots per workspace
    LaunchedEffect(activeWorkspacePath, workspaceAgents, isDemoMode, connectionState.connected, selectedBotStyle) {
        if (activeWorkspacePath.isBlank()) return@LaunchedEffect
        if (isDemoMode) {
            if (!orbitByWorkspace.containsKey(activeWorkspacePath)) {
                val seeded = MutableList<OrbitSlotAssignment?>(TeamOrbitHelper.ORBIT_CAPACITY) { null }
                val starterRoles = listOf(AgentRolePreset.RESEARCHER, AgentRolePreset.BUILDER, AgentRolePreset.QA)
                val usedAssets = mutableSetOf(BotStyleCatalog.resolveOrchestratorAssetPath(selectedBotStyle))
                starterRoles.forEachIndexed { idx, role ->
                    val matchingAgent = workspaceAgents.getOrNull(idx)
                    val asset = BotStyleCatalog.resolveUniqueSubagentAssetPath(
                        selectedStyle = selectedBotStyle,
                        role = role,
                        usedAssets = usedAssets,
                        agentId = matchingAgent?.id,
                        agentName = matchingAgent?.name,
                        agentRole = matchingAgent?.role,
                    )
                    val botDisplay = BotStyleCatalog.optionForAssetPath(asset)
                        ?.let { BotStyleCatalog.cleanBotDisplayName(it) }
                        ?: role.displayName
                    val defaultRt = when (role) {
                        AgentRolePreset.RESEARCHER -> AgentRuntimeOption.HERMES
                        AgentRolePreset.BUILDER -> AgentRuntimeOption.CLAUDE
                        AgentRolePreset.QA -> AgentRuntimeOption.CODEX
                        else -> AgentRuntimeOption.AGY
                    }
                    seeded[idx] = OrbitSlotAssignment(
                        slotIndex = idx,
                        role = role,
                        runtime = defaultRt,
                        boundAgentId = matchingAgent?.id,
                        botName = botDisplay,
                        botAssetPath = asset,
                    )
                }
                orbitByWorkspace[activeWorkspacePath] = seeded
            }
        } else {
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
            }
        }
    }

    // Live SSH: ensure active workspace has a live orchestrator pane
    LaunchedEffect(isDemoMode, connectionState.connected, activeWorkspacePath, suppressedAutoOrchestratorWorkspaces) {
        if (isDemoMode || !connectionState.connected) return@LaunchedEffect
        val targetWs = activeWorkspacePath.trim()
        if (targetWs.isEmpty() || targetWs in suppressedAutoOrchestratorWorkspaces) return@LaunchedEffect
        if (targetWs == "~" && (workspaceGroups.isNotEmpty() || suppressedAutoOrchestratorWorkspaces.isNotEmpty())) {
            return@LaunchedEffect
        }
        val orchDisplay = BotStyleCatalog.optionForAssetPath(
            BotStyleCatalog.resolveOrchestratorAssetPath(selectedBotStyle)
        )?.let { BotStyleCatalog.cleanBotDisplayName(it) } ?: "Pink Orb"
        backend.ensureOrchestratorPane(
            workspacePath = targetWs,
            runtime = selectedRuntime,
            provider = selectedProvider,
            model = selectedModel,
            botDisplayName = orchDisplay,
        )
    }

    val currentSlots: List<OrbitSlotAssignment?> = orbitByWorkspace[activeWorkspacePath]
        ?: List(TeamOrbitHelper.ORBIT_CAPACITY) { null }

    // Synchronize Graph Nodes with chosen slots & live agent statuses
    val hasActiveLinks = graphEdgesByWorkspace[activeWorkspacePath].orEmpty().isNotEmpty()
    LaunchedEffect(activeWorkspacePath, currentSlots, workspaceAgents, selectedRuntime, lang, hasActiveLinks, isDemoMode) {
        if (activeWorkspacePath.isBlank()) return@LaunchedEffect
        val existingNodes = graphNodesByWorkspace[activeWorkspacePath].orEmpty()
        val rebuilt = OrchestratorAutoLinker.buildCanvasNodes(
            existingNodes = existingNodes,
            slots = currentSlots,
            agentsById = agentsById,
            orchestratorRuntime = selectedRuntime,
            isChinese = lang == AppLanguage.CHINESE,
            respectLiveAlertStates = !isDemoMode || hasActiveLinks,
        )
        if (rebuilt != existingNodes) {
            graphNodesByWorkspace[activeWorkspacePath] = rebuilt
        }
    }

    val currentNodes: List<AgentGraphNode> = graphNodesByWorkspace[activeWorkspacePath].orEmpty()
    val currentEdges: List<AgentGraphEdge> = graphEdgesByWorkspace[activeWorkspacePath].orEmpty()
    val chosenSpecialistCount = remember(currentNodes) { currentNodes.count { !it.isOrchestrator } }
    val isTeamRunning = remember(currentNodes, currentEdges) {
        currentEdges.isNotEmpty() || currentNodes.any { !it.isOrchestrator && it.state == GraphNodeState.RUNNING }
    }

    // Sync runtime switches from freestanding Desk Totem or Quota dialog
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

    // Keep freestanding Desk Totem synchronized with active graph node stages
    val stageSummaryCounts = remember(currentNodes) {
        val specs = currentNodes.filter { !it.isOrchestrator }
        KanbanStageCounts(
            planCount = specs.count { it.state == GraphNodeState.STANDBY },
            codingCount = specs.count { it.state == GraphNodeState.RUNNING },
            reviewCount = specs.count { it.state == GraphNodeState.REVIEW },
            shippedCount = specs.count { it.state == GraphNodeState.DONE },
        )
    }
    LaunchedEffect(activeWorkspacePath, activeWorkspace?.name, currentSlots, selectedNodeId, isTeamRunning, stageSummaryCounts) {
        val focusIdx = currentNodes.firstOrNull { it.id == selectedNodeId && !it.isOrchestrator }?.slotIndex
        SwarmOrbitStateController.publish(
            workspacePath = activeWorkspacePath,
            workspaceName = activeWorkspace?.name ?: "spatial-agents",
            slots = currentSlots,
            focusedSlotIndex = focusIdx,
            isTeamRunning = isTeamRunning,
            kanbanCounts = stageSummaryCounts,
        )
    }

    LaunchedEffect(demoTourState.isRunning) {
        DemoShowcaseController.updateStatus(isTourRunning = demoTourState.isRunning)
    }
    LaunchedEffect(isDemoMode) {
        if (!isDemoMode) showDemoShowcasePanel = false
    }

    fun setCurrentSlots(next: List<OrbitSlotAssignment?>) {
        orbitByWorkspace[activeWorkspacePath] = next
    }

    fun addOrToggleRole(role: AgentRolePreset, dropNormX: Float? = null, dropNormY: Float? = null) {
        val existingIdx = currentSlots.indexOfFirst { it?.role == role }
        if (existingIdx >= 0 && dropNormX == null) {
            // Single-pointer toggle OFF: remove this specialist from canvas
            val removed = currentSlots[existingIdx]
            setCurrentSlots(TeamOrbitHelper.removeSlot(currentSlots, existingIdx))
            val removedNodeId = OrchestratorAutoLinker.nodeIdForSlot(existingIdx)
            graphNodesByWorkspace[activeWorkspacePath] = currentNodes.filterNot { it.id == removedNodeId }
            graphEdgesByWorkspace[activeWorkspacePath] = emptyList()
            if (selectedNodeId == removedNodeId) selectedNodeId = OrchestratorAutoLinker.ORCHESTRATOR_NODE_ID
            removed?.boundAgentId?.let { boundId ->
                if (!isDemoMode && connectionState.connected) {
                    coroutineScope.launch { backend.closeAgentPane(boundId) }
                }
            }
            return
        }
        if (existingIdx >= 0) return

        val usedAssets = mutableSetOf(BotStyleCatalog.resolveOrchestratorAssetPath(selectedBotStyle))
        currentSlots.forEach { s -> s?.botAssetPath?.let { usedAssets.add(it) } }
        val botAsset = BotStyleCatalog.resolveUniqueSubagentAssetPath(
            selectedStyle = selectedBotStyle,
            role = role,
            usedAssets = usedAssets,
        )
        val botDisplay = BotStyleCatalog.optionForAssetPath(botAsset)
            ?.let { BotStyleCatalog.cleanBotDisplayName(it) }
            ?: role.displayName
        val roleRuntime = when (role) {
            AgentRolePreset.RESEARCHER -> AgentRuntimeOption.HERMES
            AgentRolePreset.BUILDER -> AgentRuntimeOption.CLAUDE
            AgentRolePreset.QA -> AgentRuntimeOption.CODEX
            else -> selectedRuntime
        }
        val (updated, assignedIdx) = TeamOrbitHelper.assignRoleToOrbit(
            current = currentSlots,
            role = role,
            runtime = roleRuntime,
            provider = selectedProvider,
            model = selectedModel,
            botName = botDisplay,
            botAssetPath = botAsset,
        )
        if (assignedIdx < 0) {
            reasoningEn = "Canvas supports up to 4 simultaneous specialists — remove one to swap."
            reasoningZh = "画布最多支持同时放置 4 位专职代理 — 移除一位即可替换。"
            return
        }
        setCurrentSlots(updated)
        graphEdgesByWorkspace[activeWorkspacePath] = emptyList()

        val nodeId = OrchestratorAutoLinker.nodeIdForSlot(assignedIdx)
        if (dropNormX != null && dropNormY != null) {
            val built = OrchestratorAutoLinker.buildCanvasNodes(
                existingNodes = currentNodes,
                slots = updated,
                agentsById = agentsById,
                orchestratorRuntime = selectedRuntime,
                isChinese = lang == AppLanguage.CHINESE,
            ).map { n ->
                if (n.id == nodeId) {
                    n.copy(
                        normX = dropNormX.coerceIn(0.24f, 0.88f),
                        normY = dropNormY.coerceIn(0.22f, 0.82f),
                    )
                } else {
                    n
                }
            }
            graphNodesByWorkspace[activeWorkspacePath] = built
        }
        selectedNodeId = nodeId
        reasoningEn = "Added ${role.displayName} — tap Link & Run so Orchestrator connects your team."
        reasoningZh = "已添加 ${AppStrings.roleName(AppLanguage.CHINESE, role)} — 点击「自动连线并运行」由调度核心编排连线。"
    }

    fun runOrchestratorAutoLink(goalOverride: String? = null) {
        val chosen = currentNodes.filter { !it.isOrchestrator }
        if (chosen.isEmpty()) {
            reasoningEn = "Pick at least 1 agent in Step 1 so Orchestrator can build a linked graph."
            reasoningZh = "请先在第 1 步选择至少 1 位代理，调度核心才能自动连线。"
            return
        }
        val effectiveGoal = (goalOverride ?: goalInput).trim().ifBlank {
            tr(lang, "Build OAuth2 login & pass all unit tests", "实现 OAuth2 登录并通过全部单测")
        }
        if (goalOverride != null) goalInput = effectiveGoal

        autoLinkJob?.cancel()
        val targetWs = activeWorkspacePath
        autoLinkJob = coroutineScope.launch {
            isOrchestratorThinking = true
            graphEdgesByWorkspace[targetWs] = emptyList()
            reasoningEn = "Orchestrator analyzing ${chosen.size} chosen agent(s) for \"$effectiveGoal\"…"
            reasoningZh = "调度核心正在分析 ${chosen.size} 位已选代理，规划「$effectiveGoal」最优拓扑…"

            delay(380L)
            val plan = OrchestratorAutoLinker.autoLinkChosenAgents(
                currentNodes = graphNodesByWorkspace[targetWs].orEmpty().ifEmpty { currentNodes },
                goal = effectiveGoal,
                isChinese = AppLanguageController.language.value == AppLanguage.CHINESE,
            )

            // Dispatch live mission BEFORE growing edges so stale demo ERROR / NEEDS_APPROVAL
            // alerts on bound panes are cleared to RUNNING before `hasActiveLinks` activates.
            val activeSlots = (orbitByWorkspace[targetWs] ?: currentSlots).filterNotNull()
            var plannedNodes = plan.nodes
            if (activeSlots.isNotEmpty() && (isDemoMode || connectionState.connected)) {
                backend.launchTeam(
                    workspacePath = targetWs,
                    slots = activeSlots,
                    sharedGoal = effectiveGoal,
                ).onSuccess { spawned ->
                    val reboundSlots = (orbitByWorkspace[targetWs] ?: currentSlots).mapIndexed { idx, s ->
                        val sIdx = activeSlots.indexOfFirst { it.slotIndex == idx }
                        val sess = spawned.getOrNull(sIdx)
                        if (s != null && sess != null) s.copy(boundAgentId = sess.id) else s
                    }
                    orbitByWorkspace[targetWs] = reboundSlots
                    plannedNodes = plan.nodes.map { n ->
                        val matching = reboundSlots.getOrNull(n.slotIndex)?.boundAgentId
                        if (!n.isOrchestrator && matching != null) n.copy(boundAgentId = matching) else n
                    }
                }
            }

            isOrchestratorThinking = false
            graphNodesByWorkspace[targetWs] = plannedNodes
            reasoningEn = plan.reasoningEn
            reasoningZh = plan.reasoningZh

            // Grow Orchestrator-decided 3D optical-fiber edges sequentially so the user sees it wire live!
            val progressiveEdges = mutableListOf<AgentGraphEdge>()
            for (edge in plan.edges) {
                progressiveEdges += edge
                graphEdgesByWorkspace[targetWs] = progressiveEdges.toList()
                delay(180L)
            }
        }
    }

    fun openNodeInRightWing(node: AgentGraphNode, preferredTab: InspectorTerminalTab? = null) {
        selectedNodeId = node.id
        val agentId = node.boundAgentId
            ?: currentSlots.getOrNull(node.slotIndex)?.boundAgentId
            ?: workspaceAgents.firstOrNull()?.id
        if (agentId != null) {
            val tab = preferredTab ?: if (node.state == GraphNodeState.REVIEW) {
                InspectorTerminalTab.CHANGES_DIFF
            } else {
                InspectorTerminalTab.LIVE_TERMINAL
            }
            TerminalDeckController.open(agentId, preferredTab = tab)
        }
    }

    fun approveGraphNode(node: AgentGraphNode) {
        val next = OrchestratorAutoLinker.approveNode(
            nodes = currentNodes,
            nodeId = node.id,
            isChinese = lang == AppLanguage.CHINESE,
        )
        graphNodesByWorkspace[activeWorkspacePath] = next
        reasoningEn = "Approved ${node.title} — delivered cleanly!"
        reasoningZh = "已批准 ${node.title} — 任务交付完成！"
        NeuralChoreographyController.triggerCelebration(tr(lang, "Approved ${node.title}", "已批准 ${node.title}"))
        node.boundAgentId?.let { id -> coroutineScope.launch { backend.approve(id) } }
    }

    fun retryGraphNode(node: AgentGraphNode) {
        val en = "Retrying task live…"
        val zh = "正在重新执行任务…"
        graphNodesByWorkspace[activeWorkspacePath] = currentNodes.map {
            if (it.id == node.id) {
                it.copy(
                    state = GraphNodeState.RUNNING,
                    isError = false,
                    pendingCommand = null,
                    taskSummary = tr(lang, en, zh),
                    taskSummaryEn = en,
                    taskSummaryZh = zh,
                )
            } else {
                it
            }
        }
        node.boundAgentId?.let { id -> coroutineScope.launch { backend.retry(id) } }
    }

    fun handleVoiceTranscript(transcript: String) {
        val topGate = currentNodes.firstOrNull { !it.isOrchestrator && it.state == GraphNodeState.REVIEW }
        when (val intent = VoiceCommandRouter.parse(transcript)) {
            is VoiceIntent.Approve -> topGate?.let { approveGraphNode(it) }
            is VoiceIntent.Reject -> {
                if (topGate != null) {
                    graphNodesByWorkspace[activeWorkspacePath] = currentNodes.map {
                        if (it.id == topGate.id) it.copy(state = GraphNodeState.RUNNING) else it
                    }
                    topGate.boundAgentId?.let { id -> coroutineScope.launch { backend.reject(id) } }
                }
            }
            is VoiceIntent.Retry -> currentNodes.firstOrNull { it.isError }?.let { retryGraphNode(it) }
            is VoiceIntent.ShowDiff -> {
                (currentNodes.firstOrNull { it.id == selectedNodeId } ?: topGate)?.let {
                    openNodeInRightWing(it, InspectorTerminalTab.CHANGES_DIFF)
                }
            }
            is VoiceIntent.OpenTerminal -> {
                (currentNodes.firstOrNull { it.id == selectedNodeId } ?: topGate)?.let {
                    openNodeInRightWing(it, InspectorTerminalTab.LIVE_TERMINAL)
                }
            }
            is VoiceIntent.DispatchTeam -> runOrchestratorAutoLink(intent.goal)
            is VoiceIntent.Prompt -> runOrchestratorAutoLink(intent.text)
            null -> Unit
        }
    }

    fun handleDemoShowcaseAction(action: DemoShowcaseAction) {
        if (!isDemoMode) return
        when (action) {
            DemoShowcaseAction.TOGGLE_GUIDED_TOUR -> {
                if (demoTourState.isRunning) {
                    demoTourJob?.cancel()
                    demoTourState = DemoTourState()
                } else {
                    demoTourJob?.cancel()
                    demoTourJob = coroutineScope.launch {
                        try {
                            for (step in GuidedDemoScript.steps) {
                                demoTourState = DemoTourState(isRunning = true, activeStep = step)
                                when (step.phase) {
                                    DemoTourPhase.LAUNCH_AND_DELEGATE -> runOrchestratorAutoLink(
                                        tr(lang, "Build OAuth2 login & pass all unit tests", "实现 OAuth2 登录并通过全部单测")
                                    )
                                    DemoTourPhase.OPEN_TERMINAL -> currentNodes.firstOrNull { it.state == GraphNodeState.REVIEW }
                                        ?.let { openNodeInRightWing(it, InspectorTerminalTab.CHANGES_DIFF) }
                                    DemoTourPhase.APPROVE_CELEBRATE -> currentNodes.firstOrNull { it.state == GraphNodeState.REVIEW }
                                        ?.let { approveGraphNode(it) }
                                    else -> Unit
                                }
                                delay(step.holdMs)
                            }
                        } finally {
                            demoTourState = DemoTourState()
                        }
                    }
                }
            }
            DemoShowcaseAction.RUN_STORY,
            DemoShowcaseAction.LIVE_COLLAB,
            -> runOrchestratorAutoLink(tr(lang, "Parallel PR security & 90 FPS audit", "并行审计 PR 安全与 90 FPS 性能"))
            DemoShowcaseAction.TRIGGER_APPROVAL -> runOrchestratorAutoLink(tr(lang, "Build OAuth2 & verify unit tests", "开发 OAuth2 并验证单测"))
            DemoShowcaseAction.TRIGGER_ERROR -> runOrchestratorAutoLink(tr(lang, "Diagnose & fix SSH keepalive timeout crash", "排查并修复 SSH 保活超时崩溃"))
            DemoShowcaseAction.CYCLE_MISSION_IDEA -> runOrchestratorAutoLink(tr(lang, "Research 2026 spatial UX & write RFC", "调研 2026 空间交互并输出 RFC"))
            DemoShowcaseAction.RESET_DEMO -> {
                autoLinkJob?.cancel()
                demoTourJob?.cancel()
                orbitByWorkspace.clear()
                graphNodesByWorkspace.clear()
                graphEdgesByWorkspace.clear()
                backend.resetDemoSwarm()
                selectedNodeId = OrchestratorAutoLinker.ORCHESTRATOR_NODE_ID
            }
        }
    }

    val activeRuntimes = remember(currentSlots) {
        currentSlots.mapNotNull { it?.runtime }.ifEmpty { AgentRuntimeOption.entries }
    }
    val worstQuotaHealth = remember(quotaState, activeRuntimes) { quotaState.worstHealth(activeRuntimes) }
    val anyModalOpen = showHostDialog ||
        showBotStyleDialog ||
        showWorkspaceDialog ||
        workspaceToClose != null ||
        modelPickerTarget != null ||
        tutorialStepIndex != null
    val isDropOverCanvas = draggedRole != null && canvasBoundsRoot.contains(dragRootOffset)
    val fieldColors = SpatialPalette.textFieldColors()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    (keyEvent.isCtrlPressed || keyEvent.isMetaPressed) && keyEvent.key == Key.Enter -> {
                        runOrchestratorAutoLink(); true
                    }
                    keyEvent.isAltPressed && keyEvent.key == Key.Y -> {
                        currentNodes.firstOrNull { !it.isOrchestrator && it.state == GraphNodeState.REVIEW && !it.isError }
                            ?.let { approveGraphNode(it) }
                        true
                    }
                    keyEvent.isAltPressed && keyEvent.key == Key.D -> {
                        currentNodes.firstOrNull { it.id == selectedNodeId }
                            ?.let { openNodeInRightWing(it, InspectorTerminalTab.CHANGES_DIFF) }
                        true
                    }
                    else -> false
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SpatialPalette.WindowOverlayBg)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // ── TOP BAR (Clean ink on Cloud Crystal frosted glass, zero emoji chrome) ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = launchFrame.headerAlpha },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = activeWorkspace?.name ?: "spatial-agents",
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
                            text = tr(
                                lang,
                                "1 Orchestrator · $chosenSpecialistCount Agents · ${currentEdges.size} Links",
                                "1 调度核心 · $chosenSpecialistCount 代理 · ${currentEdges.size} 连线",
                            ),
                            color = SpatialPalette.TextSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    CrystalEyeButton(
                        label = tr(lang, "Unlink", "断开连线"),
                        contentColor = SpatialPalette.TextSecondary,
                        onClick = {
                            autoLinkJob?.cancel()
                            graphEdgesByWorkspace[activeWorkspacePath] = emptyList()
                            graphNodesByWorkspace[activeWorkspacePath] = OrchestratorAutoLinker.unlinkToStandby(
                                currentNodes,
                                isChinese = lang == AppLanguage.CHINESE,
                            )
                        },
                        hoverKey = "ag_hdr_unlink",
                    )
                    CrystalEyeButton(
                        label = tr(lang, "Solo", "清空团队"),
                        contentColor = SpatialPalette.TextSecondary,
                        onClick = {
                            autoLinkJob?.cancel()
                            setCurrentSlots(List(TeamOrbitHelper.ORBIT_CAPACITY) { null })
                            graphEdgesByWorkspace[activeWorkspacePath] = emptyList()
                            graphNodesByWorkspace[activeWorkspacePath] = currentNodes.filter { it.isOrchestrator }
                            selectedNodeId = OrchestratorAutoLinker.ORCHESTRATOR_NODE_ID
                        },
                        hoverKey = "ag_hdr_solo",
                    )
                    CrystalEyeButton(
                        label = tr(lang, "4-Agent Team", "一键 4 代理"),
                        contentColor = SpatialPalette.Accent,
                        onClick = {
                            for (role in listOf(
                                AgentRolePreset.RESEARCHER,
                                AgentRolePreset.BUILDER,
                                AgentRolePreset.QA,
                                AgentRolePreset.REVIEWER,
                            )) {
                                if (currentSlots.none { it?.role == role }) {
                                    addOrToggleRole(role)
                                }
                            }
                        },
                        hoverKey = "ag_hdr_team4",
                    )
                    CrystalBarDivider()
                    if (isDemoMode) {
                        CrystalEyeButton(
                            label = tr(lang, "Demo", "演示"),
                            active = showDemoShowcasePanel,
                            contentColor = if (showDemoShowcasePanel) SpatialPalette.Accent else SpatialPalette.TextSecondary,
                            onClick = { showDemoShowcasePanel = !showDemoShowcasePanel },
                            hoverKey = "ag_hdr_demo",
                        )
                    }
                    CrystalEyeButton(
                        label = tr(lang, "Guide", "引导"),
                        active = tutorialStepIndex != null,
                        contentColor = if (tutorialStepIndex != null) SpatialPalette.Accent else SpatialPalette.TextSecondary,
                        onClick = { tutorialStepIndex = if (tutorialStepIndex == null) 0 else null },
                        hoverKey = "ag_hdr_guide",
                    )
                }
            }

            // ── STEP 1: USER CHOOSES AGENTS (TAP OR DRAG ONTO CANVAS) ──
            AgentChoiceTray(
                slots = currentSlots,
                defaultRuntime = selectedRuntime,
                onToggleRole = { role -> addOrToggleRole(role) },
                onConfigureRoleModel = { slotIdx -> modelPickerTarget = ModelPickerTarget(slotIndex = slotIdx) },
                onRoleDragStart = { role, startRoot ->
                    draggedRole = role
                    dragRootOffset = startRoot
                },
                onRoleDragMove = { delta -> dragRootOffset += delta },
                onRoleDragEnd = {
                    val dropped = draggedRole
                    val pt = dragRootOffset
                    draggedRole = null
                    if (dropped != null && canvasBoundsRoot.contains(pt) && canvasViewportPx.widthPx > 10f && canvasViewportPx.heightPx > 10f) {
                        val nx = (pt.x - canvasRootTopLeft.x) / canvasViewportPx.widthPx
                        val ny = (pt.y - canvasRootTopLeft.y) / canvasViewportPx.heightPx
                        addOrToggleRole(dropped, dropNormX = nx, dropNormY = ny)
                    }
                },
                onRoleDragCancel = { draggedRole = null },
                modifier = Modifier.graphicsLayer { alpha = launchFrame.headerAlpha },
            )

            // ── OPEN 3D SPATIAL AGENT GRAPH CANVAS (SINGLE SPATIALVIEW + DRAGGABLE CARDS) ──
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        canvasRootTopLeft = coords.positionInRoot()
                        val r = coords.boundsInRoot()
                        canvasBoundsRoot = r
                        canvasViewportPx = KanbanViewportPx(
                            widthPx = coords.size.width.toFloat(),
                            heightPx = coords.size.height.toFloat(),
                        )
                        tutorialTargetBounds[TutorialTargetId.ORBIT_STAGE] = r
                        tutorialTargetBounds[TutorialTargetId.WORKSPACES] = Rect(r.left, r.top, r.left + 220f, r.bottom)
                        tutorialTargetBounds[TutorialTargetId.ROLE_ORBIT] = Rect(r.right - 220f, r.top, r.right, r.bottom)
                    },
            ) {
                AgentGraph3DView(
                    viewportPx = canvasViewportPx,
                    nodeAnchorsPx = nodeAnchorsPx.toMap(),
                    nodes = currentNodes,
                    edges = currentEdges,
                    slots = currentSlots,
                    agentsById = agentsById,
                    selectedNodeId = selectedNodeId,
                    isOccluded = anyModalOpen,
                    onBotTapped = { tappedSlot ->
                        val tappedNode = currentNodes.firstOrNull { it.slotIndex == tappedSlot }
                        if (tappedNode != null) {
                            openNodeInRightWing(tappedNode)
                        }
                    },
                    onSceneReady = { sceneReady = true },
                    modifier = Modifier.fillMaxSize(),
                )

                AgentGraphCanvasOverlay(
                    viewportPx = canvasViewportPx,
                    canvasRootTopLeft = canvasRootTopLeft,
                    nodes = currentNodes,
                    edges = currentEdges,
                    selectedNodeId = selectedNodeId,
                    isDropHighlighted = isDropOverCanvas,
                    isOrchestratorThinking = isOrchestratorThinking,
                    orchestratorReasoning = tr(lang, reasoningEn, reasoningZh),
                    isOccluded = anyModalOpen,
                    onNodeAnchorsReported = { nodeId, anchors -> nodeAnchorsPx[nodeId] = anchors },
                    onMoveNodeNorm = { nodeId, nx, ny ->
                        graphNodesByWorkspace[activeWorkspacePath] = currentNodes.map { n ->
                            if (n.id == nodeId) n.copy(normX = nx, normY = ny) else n
                        }
                    },
                    onSelectNode = { node -> openNodeInRightWing(node) },
                    onRemoveNode = { node -> node.role?.let { addOrToggleRole(it) } },
                    onApproveNode = { node -> approveGraphNode(node) },
                    onRetryNode = { node -> retryGraphNode(node) },
                    onOpenNodeDiff = { node -> openNodeInRightWing(node, InspectorTerminalTab.CHANGES_DIFF) },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // ── STEP 2: GOAL BAR + SCENARIO CHIPS → ORCHESTRATOR AUTO-LINKS ──
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { tutorialTargetBounds[TutorialTargetId.MISSION_BAR] = it.boundsInRoot() }
                    .graphicsLayer { alpha = launchFrame.bottomAlpha },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = tr(lang, "SCENARIOS", "示例目标"),
                        color = SpatialPalette.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    CrystalEyeButton(
                        label = tr(lang, "Build Feature & Tests", "开发功能与测试"),
                        contentColor = SpatialPalette.Accent,
                        fontSize = 12.sp,
                        height = 28.dp,
                        horizontalPadding = 9.dp,
                        onClick = { runOrchestratorAutoLink(tr(lang, "Build OAuth2 login & pass all unit tests", "实现 OAuth2 登录并通过全部单测")) },
                        hoverKey = "sc_feature",
                    )
                    CrystalEyeButton(
                        label = tr(lang, "Fix SSH Crash", "排查 SSH 崩溃"),
                        contentColor = SpatialPalette.StatusError,
                        fontSize = 12.sp,
                        height = 28.dp,
                        horizontalPadding = 9.dp,
                        onClick = { runOrchestratorAutoLink(tr(lang, "Diagnose & fix SSH keepalive timeout crash", "排查并修复 SSH 保活超时崩溃")) },
                        hoverKey = "sc_debug",
                    )
                    CrystalEyeButton(
                        label = tr(lang, "Research RFC", "调研架构 RFC"),
                        contentColor = Color(0xFF6D28D9),
                        fontSize = 12.sp,
                        height = 28.dp,
                        horizontalPadding = 9.dp,
                        onClick = { runOrchestratorAutoLink(tr(lang, "Research 2026 spatial UX & write RFC", "调研 2026 空间交互并输出 RFC")) },
                        hoverKey = "sc_research",
                    )
                    CrystalEyeButton(
                        label = tr(lang, "Parallel Security Audit", "并行安全审计"),
                        contentColor = SpatialPalette.StatusApproval,
                        fontSize = 12.sp,
                        height = 28.dp,
                        horizontalPadding = 9.dp,
                        onClick = { runOrchestratorAutoLink(tr(lang, "Parallel PR security & 90 FPS audit", "并行审计 PR 安全与 90 FPS 性能")) },
                        hoverKey = "sc_audit",
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .crystalSurface(cornerRadius = 20.dp, fill = SpatialPalette.CardBg)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CrystalEyeButton(
                        label = if (voiceState.isListening) tr(lang, "Listening…", "聆听中…") else tr(lang, "Voice", "语音"),
                        active = voiceState.isListening,
                        contentColor = if (voiceState.isListening) SpatialPalette.StatusError else SpatialPalette.Accent,
                        fontSize = 12.5.sp,
                        height = 36.dp,
                        horizontalPadding = 11.dp,
                        onClick = {
                            voiceController.startListening(
                                language = lang,
                                isDemoMode = isDemoMode,
                                onFinalTranscript = { spoken -> handleVoiceTranscript(spoken) },
                            )
                        },
                        hoverKey = "ag_voice_btn",
                    )

                    CrystalBarDivider()

                    Text(
                        text = tr(lang, "Step 2 · Goal", "第 2 步 · 目标"),
                        color = SpatialPalette.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )

                    TextField(
                        value = if (voiceState.isListening && voiceState.partialTranscript.isNotBlank()) {
                            voiceState.partialTranscript
                        } else {
                            goalInput
                        },
                        onValueChange = { goalInput = it },
                        modifier = Modifier.weight(1f),
                        placeholder = {
                            Text(
                                text = tr(
                                    lang,
                                    "Describe what your chosen agents should accomplish…",
                                    "描述你想让已选代理完成的目标，调度核心将自动决定连线…",
                                ),
                                color = SpatialPalette.TextMuted,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        singleLine = true,
                        colors = fieldColors,
                    )

                    CrystalBarDivider()

                    CrystalEyeButton(
                        label = if (isOrchestratorThinking) {
                            tr(lang, "Linking…", "连线中…")
                        } else {
                            tr(lang, "Link & Run", "自动连线并运行")
                        },
                        contentColor = ORCH_ACCENT_PINK,
                        fontSize = 13.sp,
                        height = 36.dp,
                        horizontalPadding = 14.dp,
                        onClick = { runOrchestratorAutoLink() },
                        hoverKey = "ag_link_and_run",
                    )
                }
            }
        }

        // Drag Ghost when dragging an agent from Step 1 Tray onto the open canvas
        draggedRole?.let { role ->
            val roleColor = Color(role.accentHex)
            Row(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (dragRootOffset.x - 80f).roundToInt(),
                            y = (dragRootOffset.y - 22f).roundToInt(),
                        )
                    }
                    .crystalSurface(
                        cornerRadius = 999.dp,
                        fill = SpatialPalette.HoverCapsuleBg,
                        borderColor = roleColor,
                        borderWidth = 1.2.dp,
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(roleColor))
                Text(
                    text = AppStrings.roleName(lang, role),
                    color = SpatialPalette.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // ── LEFT CURVED WING (+14° Augment): WORKSPACES ONLY (OR DEMO SCENARIOS WHEN TOGGLED) ──
        if (isDemoMode && showDemoShowcasePanel) {
            DemoShowcaseAugment(
                onAction = { action -> handleDemoShowcaseAction(action) },
                onClose = { showDemoShowcasePanel = false },
                contentAlpha = launchFrame.augmentAlpha,
                language = lang,
            )
        } else {
            HubLeftDockAugment(
                workspaceGroups = workspaceGroups,
                activeWorkspacePath = activeWorkspacePath,
                contentAlpha = launchFrame.augmentAlpha,
                onSelectWorkspace = { path ->
                    suppressedAutoOrchestratorWorkspaces = suppressedAutoOrchestratorWorkspaces - path
                    selectedWorkspacePath = path
                    selectedNodeId = OrchestratorAutoLinker.ORCHESTRATOR_NODE_ID
                    // Keep the Right Curved Wing synchronized when switching workspaces.
                    if (!TerminalDeckController.state.value.isEmpty) {
                        val nextWsAgent = workspaceGroups.firstOrNull { it.path == path }?.agents?.firstOrNull()
                        if (nextWsAgent != null) {
                            TerminalDeckController.open(nextWsAgent.id)
                        }
                    }
                },
                onLongPressWorkspace = { group -> workspaceToClose = group },
                onAddWorkspace = { showWorkspaceDialog = true },
            )
        }

        // ── RIGHT CURVED WING (-16° Augment): CHANGES DIFF / TIMELINE / TERMINAL INSPECTOR ──
        HubRightDockAugments(
            backend = backend,
            contentAlpha = launchFrame.augmentAlpha,
        )

        // ── BOTTOM FLOATING CONTROL BAR (STRICTLY OUTSIDE BOTTOM WINDOW EDGE) ──
        HubControlAugment(
            isDemoMode = isDemoMode,
            connected = connectionState.connected,
            hostLabel = if (isDemoMode) activeProfile?.name else (activeProfile?.name ?: connectionState.hostLabel),
            botStyleLabel = AppStrings.botLabel(lang, selectedBotStyle),
            quotaDotColor = when (worstQuotaHealth) {
                QuotaHealth.HEALTHY -> SpatialPalette.StatusRunning
                QuotaHealth.WARNING -> SpatialPalette.StatusApproval
                QuotaHealth.CRITICAL, QuotaHealth.EXHAUSTED -> SpatialPalette.StatusError
            },
            audioMuted = audioMuted,
            onSelectDemo = { backend.switchToDemo() },
            onSelectLiveSsh = {
                val prof = activeProfile ?: savedProfiles.firstOrNull()
                if (prof != null) backend.saveAndConnectLive(prof) else showHostDialog = true
            },
            onHostClick = { showHostDialog = true },
            onBotStyleClick = { showBotStyleDialog = true },
            onQuotaClick = onOpenQuota,
            onToggleAudioMute = {
                audioMuted = !audioMuted
                SpatialAudioAlerts.globalMuted = audioMuted
            },
            contentAlpha = launchFrame.augmentAlpha,
            language = lang,
            onToggleLanguage = { AppLanguageController.toggle() },
        )

        // ── MODAL DIALOGS (3D AgentGraph3DView automatically hides via isOccluded = anyModalOpen) ──
        if (showBotStyleDialog) {
            BotStylePickerDialog(
                selectedStyle = selectedBotStyle,
                selectedCoreSculpture = selectedCoreStyle,
                showThoughtShards = showThoughtShards,
                showRoleHalos = showRoleHalos,
                showRippleBase = showRippleBase,
                onSelect = { BotStyleController.select(it) },
                onSelectCoreSculpture = { CoreSculptureController.selectCore(it) },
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
                        suppressedAutoOrchestratorWorkspaces = suppressedAutoOrchestratorWorkspaces - resolved
                        if (workspaceGroups.none { it.path == resolved } && resolved !in customWorkspacePaths) {
                            customWorkspacePaths = customWorkspacePaths + resolved
                        }
                        selectedWorkspacePath = resolved
                        selectedNodeId = OrchestratorAutoLinker.ORCHESTRATOR_NODE_ID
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
                    suppressedAutoOrchestratorWorkspaces = suppressedAutoOrchestratorWorkspaces + targetPath
                    clearingWorkspaces[targetPath] = (clearingWorkspaces[targetPath] ?: 0) + 1
                    orbitByWorkspace.remove(targetPath)
                    graphNodesByWorkspace.remove(targetPath)
                    graphEdgesByWorkspace.remove(targetPath)
                    customWorkspacePaths = customWorkspacePaths.filterNot { it == targetPath }
                    if (selectedWorkspacePath == targetPath || activeWorkspacePath == targetPath) {
                        selectedWorkspacePath = workspaceGroups.firstOrNull { it.path != targetPath }?.path.orEmpty()
                        selectedNodeId = OrchestratorAutoLinker.ORCHESTRATOR_NODE_ID
                    }
                    coroutineScope.launch {
                        try {
                            backend.closeWorkspace(targetPath)
                        } finally {
                            val left = (clearingWorkspaces[targetPath] ?: 1) - 1
                            if (left <= 0) clearingWorkspaces.remove(targetPath)
                            else clearingWorkspaces[targetPath] = left
                        }
                    }
                },
            )
        }

        val activePicker = modelPickerTarget
        if (activePicker != null) {
            val slotIdx = activePicker.slotIndex
            val editingSlot = slotIdx?.let { currentSlots.getOrNull(it) }
            ModelProviderPickerDialog(
                title = if (editingSlot != null) {
                    val roleLbl = AppStrings.roleName(lang, editingSlot.role)
                    tr(lang, "$roleLbl · Runtime & Model", "$roleLbl · 运行时与模型")
                } else {
                    tr(lang, "Orchestrator · Model", "调度核心 · 模型")
                },
                initialRuntime = editingSlot?.runtime ?: selectedRuntime,
                initialProvider = if (editingSlot != null) editingSlot.provider else selectedProvider,
                initialModel = if (editingSlot != null) editingSlot.model else selectedModel,
                allowRuntimeSwitch = true,
                backend = backend,
                onDismiss = { modelPickerTarget = null },
                onApply = { chosenRuntime, chosenProvider, chosenModel ->
                    if (editingSlot != null) {
                        setCurrentSlots(
                            currentSlots.mapIndexed { idx, s ->
                                if (idx == slotIdx && s != null) {
                                    s.copy(runtime = chosenRuntime, provider = chosenProvider, model = chosenModel)
                                } else {
                                    s
                                }
                            }
                        )
                    } else {
                        selectedRuntime = chosenRuntime
                        selectedProviderByRuntime = selectedProviderByRuntime + (chosenRuntime to chosenProvider)
                        selectedModelByRuntime = selectedModelByRuntime + (chosenRuntime to chosenModel)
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
                onPrev = { tutorialStepIndex = (activeTutorialStep - 1).coerceAtLeast(0) },
                onNext = {
                    val lastIdx = SpatialTutorialCatalog.steps.lastIndex
                    tutorialStepIndex = if (activeTutorialStep < lastIdx) activeTutorialStep + 1 else null
                },
                onDismiss = { tutorialStepIndex = null },
            )
        }
    }
}
