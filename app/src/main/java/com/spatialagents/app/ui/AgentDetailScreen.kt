package com.spatialagents.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import kotlin.math.abs
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.spatialagents.app.backend.ActivityStepEntry
import com.spatialagents.app.backend.ActivityStepKind
import com.spatialagents.app.backend.ActivityTimelineBuilder
import com.spatialagents.app.backend.AgentBackend
import com.spatialagents.app.backend.AgentSession
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.BackendMode
import com.spatialagents.app.backend.DiffFileChange
import com.spatialagents.app.backend.DiffLineKind
import com.spatialagents.app.backend.TerminalAttachment
import com.spatialagents.app.backend.WorkspaceDiffSnapshot
import com.spatialagents.app.spatial.NeuralChoreographyController
import com.spatialagents.app.spatial.RgbColor
import com.spatialagents.app.spatial.SwarmOrbitStateController
import com.spatialagents.app.terminal.TerminalKey
import com.spatialagents.app.terminal.TerminalLine
import com.spatialagents.app.terminal.TerminalSnapshot
import com.spatialagents.app.terminal.Vt100TerminalEmulator
import com.spatialagents.app.voice.QuickPromptCatalog
import com.spatialagents.app.voice.SpatialVoiceController
import com.spatialagents.app.voice.VoiceCommandRouter
import com.spatialagents.app.voice.VoiceIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun AgentDetailScreen(
    backend: AgentBackend,
    agentId: String,
    onCloseWindow: () -> Unit,
    modifier: Modifier = Modifier,
    headerStatusHint: String? = null,
    isPinnedOpen: Boolean? = null,
    onTogglePinOpen: (() -> Unit)? = null,
    onPromptFocusChanged: (Boolean) -> Unit = {},
    useWindowGlass: Boolean = true,
    enableTaskStack: Boolean = false,
    clearDeckOnDispose: Boolean = false,
) {
    val lang = currentAppLanguage()
    val agents by backend.agents.collectAsState()
    val connectionState by backend.connectionState.collectAsState()
    val deckState by TerminalDeckController.state.collectAsState()

    // Seed deck on initial launch & optionally clear stack if a standalone OS window closes via system ×
    if (enableTaskStack) {
        LaunchedEffect(agentId) {
            if (agentId.isNotBlank() && TerminalDeckController.state.value.isEmpty) {
                TerminalDeckController.open(agentId)
            }
        }
        LaunchedEffect(agents) {
            if (agents.isNotEmpty() && TerminalDeckController.state.value.openAgentIds.isNotEmpty()) {
                val becameEmpty = TerminalDeckController.pruneMissing(agents.map { it.id }.toSet())
                if (becameEmpty) {
                    onCloseWindow()
                }
            }
        }
        if (clearDeckOnDispose) {
            DisposableEffect(Unit) {
                onDispose {
                    TerminalDeckController.closeAll()
                }
            }
        }
    }

    val effectiveAgentId = if (enableTaskStack) {
        deckState.activeAgentId ?: agentId
    } else {
        agentId
    }
    val agent = remember(agents, effectiveAgentId) {
        agents.firstOrNull { it.id == effectiveAgentId } ?: agents.firstOrNull()
    }
    val resolvedId = agent?.id ?: effectiveAgentId
    val isStackViewOpen = enableTaskStack && deckState.isStackViewOpen && deckState.count > 0

    fun handleDismissCard(cardId: String) {
        val nowEmpty = TerminalDeckController.dismiss(cardId)
        if (nowEmpty) {
            onCloseWindow()
        }
    }

    fun handleCloseAll() {
        TerminalDeckController.closeAll()
        onCloseWindow()
    }

    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val liveListState = rememberLazyListState()
    val historyListState = rememberLazyListState()
    val diffListState = rememberLazyListState()
    val timelineListState = rememberLazyListState()

    val voiceController = remember(context) { SpatialVoiceController(context) }
    val voiceState by voiceController.state.collectAsState()
    DisposableEffect(voiceController) {
        onDispose { voiceController.release() }
    }

    var activeTab by remember { mutableStateOf(InspectorTerminalTab.LIVE_TERMINAL) }
    var promptText by remember { mutableStateOf("") }
    var diffSnapshot by remember(agent?.workspace, connectionState.mode) {
        mutableStateOf<WorkspaceDiffSnapshot?>(null)
    }
    var diffLoading by remember { mutableStateOf(false) }
    var diffError by remember { mutableStateOf<String?>(null) }

    val agentLogs by remember(backend, resolvedId) {
        backend.observeLogs(resolvedId)
    }.collectAsState()
    val timelineSteps = remember(agentLogs, agent) {
        ActivityTimelineBuilder.build(agentLogs, agent)
    }

    LaunchedEffect(deckState.preferredTab) {
        val req = deckState.preferredTab ?: return@LaunchedEffect
        activeTab = req
        TerminalDeckController.consumePreferredTab()
    }

    fun loadWorkspaceDiff() {
        val ws = agent?.workspace?.ifBlank { "~" } ?: return
        diffLoading = true
        diffError = null
        coroutineScope.launch {
            backend.readWorkspaceDiff(ws)
                .onSuccess { diffSnapshot = it }
                .onFailure { diffError = it.message ?: "Unable to read git diff" }
            diffLoading = false
        }
    }

    // Keep diff badge warm when opening an agent or switching into Changes tab
    LaunchedEffect(agent?.workspace, activeTab, connectionState.mode) {
        if (activeTab == InspectorTerminalTab.CHANGES_DIFF || diffSnapshot == null) {
            loadWorkspaceDiff()
        }
    }

    var attachment by remember { mutableStateOf<TerminalAttachment?>(null) }

    // Live VT100/ANSI emulator attached via `herdr-core attach --history 500 <t>` over SSH PTY
    val emulator = remember(resolvedId, connectionState.mode) {
        Vt100TerminalEmulator(
            initialCols = 76,
            initialRows = 28,
            maxScrollback = 1000,
            isDarkTheme = { UiThemeController.mode.value == UiThemeMode.NIGHT },
            onReply = { reply -> attachment?.writeText(reply) },
        )
    }
    var terminalSnapshot by remember(resolvedId, connectionState.mode) {
        mutableStateOf(emulator.snapshot())
    }
    var terminalStatusNote by remember(resolvedId, connectionState.mode) {
        mutableStateOf(tr(lang, "Attaching live SSH terminal…", "正在连接实时 SSH 终端…"))
    }

    // Full stitched scrollback history (`herdr-core read <t> --lines 500 --json`)
    var historyLines by remember(resolvedId, connectionState.mode) {
        mutableStateOf<List<TerminalLine>>(emptyList())
    }
    var historyLoading by remember { mutableStateOf(false) }

    fun loadFullHistory() {
        if (resolvedId.isBlank()) return
        historyLoading = true
        coroutineScope.launch {
            backend.readFullHistory(resolvedId, lines = 500)
                .onSuccess { raw ->
                    val histEmu = Vt100TerminalEmulator(initialCols = 110, initialRows = 36, maxScrollback = 2000)
                    histEmu.feedText(raw.replace("\n", "\r\n"))
                    historyLines = histEmu.snapshot().lines
                }
                .onFailure { err ->
                    historyLines = listOf(
                        TerminalLine(
                            index = 0,
                            spans = listOf(
                                com.spatialagents.app.terminal.TerminalSpan(
                                    text = tr(
                                        AppLanguageController.language.value,
                                        "Unable to read full history: ${err.message}",
                                        "无法读取完整历史：${err.message}",
                                    ),
                                    fgArgb = 0xFFEF4444L,
                                )
                            ),
                        )
                    )
                }
            historyLoading = false
        }
    }

    // Attach live SSH PTY (`herdr-core attach --history 500`) whenever Inspector is mounted
    DisposableEffect(backend, resolvedId, connectionState.mode, connectionState.connected) {
        emulator.reset()
        terminalSnapshot = emulator.snapshot()
        terminalStatusNote = tr(
            AppLanguageController.language.value,
            "Attaching live terminal ($resolvedId)…",
            "正在连接实时终端 ($resolvedId)…",
        )

        val handle = backend.attachTerminal(
            agentId = resolvedId,
            cols = 76,
            rows = 28,
            onData = { bytes ->
                emulator.feed(bytes)
                val snap = emulator.snapshot()
                coroutineScope.launch(Dispatchers.Main.immediate) {
                    val curLang = AppLanguageController.language.value
                    terminalSnapshot = snap
                    terminalStatusNote = if (snap.inAltScreen) {
                        tr(
                            curLang,
                            "Live SSH TUI • tap Full History for full prior scrollback",
                            "实时 SSH TUI • 点击“完整历史”查看全部回滚记录",
                        )
                    } else {
                        tr(
                            curLang,
                            "Live SSH PTY (${snap.lines.size} lines)",
                            "实时 SSH PTY（${snap.lines.size} 行）",
                        )
                    }
                }
            },
            onClosed = { err ->
                coroutineScope.launch(Dispatchers.Main.immediate) {
                    val curLang = AppLanguageController.language.value
                    terminalStatusNote = if (err != null) {
                        tr(curLang, "Terminal closed: $err", "终端已关闭：$err")
                    } else {
                        tr(curLang, "Terminal detached", "终端已断开")
                    }
                }
            },
        )
        attachment = handle
        if (handle != null) {
            activeTab = InspectorTerminalTab.LIVE_TERMINAL
        } else {
            terminalStatusNote = tr(
                AppLanguageController.language.value,
                "Showing read-only history (live PTY unavailable)",
                "正在显示只读历史（实时 PTY 不可用）",
            )
            loadFullHistory()
            activeTab = InspectorTerminalTab.FULL_HISTORY
        }

        onDispose {
            handle?.close()
            if (attachment === handle) {
                attachment = null
            }
        }
    }

    // Load full stitched history on demand when user switches to Full History tab
    LaunchedEffect(activeTab, resolvedId) {
        if (activeTab == InspectorTerminalTab.FULL_HISTORY) {
            loadFullHistory()
        }
    }

    // Smart auto-scroll: follow new output only when already near bottom so user can scroll up freely
    LaunchedEffect(terminalSnapshot.lines.size) {
        val count = terminalSnapshot.lines.size
        if (count > 0) {
            val lastVisible = liveListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val nearBottom = lastVisible >= count - 6 || count <= 35
            if (nearBottom) {
                liveListState.scrollToItem(count - 1)
            }
        }
    }

    LaunchedEffect(historyLines.size, activeTab) {
        if (activeTab == InspectorTerminalTab.FULL_HISTORY && historyLines.isNotEmpty()) {
            historyListState.scrollToItem(historyLines.lastIndex)
        }
    }

    fun submitPromptText(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || agent == null) return
        val slotIdx = SwarmOrbitStateController.snapshot.value.slots.indexOfFirst { it?.boundAgentId == agent.id }
        NeuralChoreographyController.firePulse(
            fromSlot = -1,
            toSlot = slotIdx,
            routeLabel = tr(lang, "Orchestrator ──⚡──▶ ${agent.name}", "调度核心 ──⚡──▶ ${agent.name}"),
            message = text.take(44),
            accentRgb = RgbColor(0.10f, 0.94f, 0.52f),
            accentHex = 0xFF16A34AL,
        )
        val livePty = attachment
        if (activeTab == InspectorTerminalTab.LIVE_TERMINAL && livePty != null) {
            coroutineScope.launch(Dispatchers.IO) {
                val ok = livePty.writeText("$text\r")
                if (!ok) {
                    backend.sendPrompt(agent.id, text)
                }
            }
        } else {
            coroutineScope.launch {
                backend.sendPrompt(agent.id, text)
                if (activeTab == InspectorTerminalTab.FULL_HISTORY) {
                    loadFullHistory()
                } else if (activeTab == InspectorTerminalTab.CHANGES_DIFF) {
                    loadWorkspaceDiff()
                }
            }
        }
    }

    fun submitPrompt() {
        val text = promptText.trim()
        if (text.isEmpty()) return
        promptText = ""
        submitPromptText(text)
    }

    fun handleVoiceTranscript(transcript: String) {
        val currentAgent = agent ?: return
        when (val intent = VoiceCommandRouter.parse(transcript)) {
            is VoiceIntent.Approve -> {
                coroutineScope.launch {
                    backend.approve(currentAgent.id)
                    NeuralChoreographyController.triggerCelebration(
                        tr(lang, "Voice approved ${currentAgent.name}!", "语音已批准 ${currentAgent.name}！")
                    )
                }
            }
            is VoiceIntent.Reject -> {
                coroutineScope.launch { backend.reject(currentAgent.id, intent.reason) }
            }
            is VoiceIntent.Retry -> {
                coroutineScope.launch { backend.retry(currentAgent.id) }
            }
            is VoiceIntent.ShowDiff -> {
                activeTab = InspectorTerminalTab.CHANGES_DIFF
                loadWorkspaceDiff()
            }
            is VoiceIntent.OpenTerminal -> {
                activeTab = InspectorTerminalTab.LIVE_TERMINAL
            }
            is VoiceIntent.DispatchTeam -> {
                promptText = intent.goal
                submitPromptText(intent.goal)
            }
            is VoiceIntent.Prompt -> {
                promptText = intent.text
                submitPromptText(intent.text)
            }
            null -> Unit
        }
    }

    fun sendTerminalKey(key: TerminalKey) {
        val livePty = attachment
        if (livePty != null) {
            coroutineScope.launch(Dispatchers.IO) {
                livePty.sendKey(key)
            }
            if (key == TerminalKey.YES && agent != null && agent.pendingApproval != null) {
                NeuralChoreographyController.triggerCelebration(
                    tr(lang, "Approved ${agent.name} via Terminal!", "已通过终端批准 ${agent.name}！")
                )
            }
        } else if (agent != null) {
            coroutineScope.launch {
                when (key) {
                    TerminalKey.YES -> {
                        backend.approve(agent.id)
                        NeuralChoreographyController.triggerCelebration(
                            tr(lang, "Approved ${agent.name} via Terminal!", "已通过终端批准 ${agent.name}！")
                        )
                    }
                    TerminalKey.NO -> backend.reject(agent.id)
                    TerminalKey.CTRL_C -> backend.stop(agent.id)
                    else -> Unit
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(if (useWindowGlass) SpatialPalette.WindowOverlayBg else SpatialPalette.PanelBg)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (agent == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = tr(lang, "Agent not found ($agentId)", "未找到代理 ($agentId)"),
                        color = SpatialPalette.TextSecondary,
                        fontSize = 16.sp,
                    )
                    Button(onClick = onCloseWindow, size = ButtonDefaults.Small) {
                        Text(tr(lang, "Close Window", "关闭窗口"))
                    }
                }
            }
            return
        }

        // Physical iOS-style Peeking Card Stack Ledges (replaces flat browser tabs: shows real stacked cards behind!)
        if (enableTaskStack && deckState.count > 1 && !isStackViewOpen) {
            val behindIds = remember(deckState.openAgentIds, resolvedId) {
                deckState.openAgentIds.filter { it != resolvedId }
            }
            val visibleBehind = behindIds.take(2).reversed()
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy((-4).dp),
            ) {
                visibleBehind.forEachIndexed { idx, backId ->
                    val backAgent = agents.firstOrNull { it.id == backId }
                    val depthRank = visibleBehind.size - idx // 2 = farthest back, 1 = directly behind
                    val sideInset = (depthRank * 22).dp
                    val ledgeAlpha = if (depthRank == 2) 0.62f else 0.84f
                    val dotColor = if (backAgent != null) {
                        SpatialPalette.colorFor(backAgent.status)
                    } else {
                        SpatialPalette.StatusIdle
                    }
                    val ledgeShape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
                    CrystalEyeItemContainer(
                        selected = false,
                        showSelectedCapsule = false,
                        onClick = { TerminalDeckController.setStackViewOpen(true) },
                        cornerRadius = 14.dp,
                        hoverKey = "term_peek_ledge_$backId",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = sideInset)
                            .graphicsLayer { alpha = ledgeAlpha }
                            .clip(ledgeShape)
                            .background(SpatialPalette.CardBg)
                            .border(1.dp, SpatialPalette.CardBorder, ledgeShape),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(dotColor),
                                )
                                Text(
                                    text = backAgent?.name ?: backId,
                                    color = SpatialPalette.TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (depthRank == 1) {
                                Text(
                                    text = tr(
                                        lang,
                                        "⊞ ${behindIds.size} stacked behind · Tap to fan out",
                                        "⊞ 后方堆叠 ${behindIds.size} 个 · 点击展开卡片堆叠",
                                    ),
                                    color = SpatialPalette.Accent,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Header Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = if (isStackViewOpen) {
                            tr(lang, "Terminal Task Stack", "终端任务堆叠")
                        } else {
                            agent.name
                        },
                        color = SpatialPalette.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!isStackViewOpen) {
                        StatusBadge(status = agent.status)
                    }
                }
                Text(
                    text = if (isStackViewOpen) {
                        tr(
                            lang,
                            "${deckState.count} stacked terminals · Tap any card to bring forward or × to dismiss",
                            "已堆叠 ${deckState.count} 个终端 · 点击卡片切换至前台，点击 × 单独关闭",
                        )
                    } else {
                        "${agent.id}  •  ${agent.workspace} (${agent.branch})  •  ${agent.model}"
                    },
                    color = SpatialPalette.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!headerStatusHint.isNullOrBlank()) {
                    Text(
                        text = headerStatusHint,
                        color = SpatialPalette.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                if (onTogglePinOpen != null && isPinnedOpen != null) {
                    CrystalEyeButton(
                        label = if (isPinnedOpen) tr(lang, "Pinned", "已固定") else tr(lang, "Pin", "固定"),
                        active = isPinnedOpen,
                        onClick = onTogglePinOpen,
                        hoverKey = "detail_pin_$resolvedId",
                    )
                }

                if (enableTaskStack) {
                    val stackCount = deckState.count.coerceAtLeast(1)
                    CrystalEyeButton(
                        label = tr(lang, "⊞ Stack ($stackCount)", "⊞ 堆叠 ($stackCount)"),
                        active = isStackViewOpen,
                        onClick = { TerminalDeckController.toggleStackView() },
                        hoverKey = "detail_stack_toggle",
                    )
                }

                CrystalEyeButton(
                    label = if (enableTaskStack && deckState.count > 1) {
                        tr(lang, "Close All", "全部关闭")
                    } else {
                        tr(lang, "Close", "关闭")
                    },
                    contentColor = SpatialPalette.StatusError,
                    onClick = {
                        if (enableTaskStack) {
                            handleCloseAll()
                        } else {
                            onCloseWindow()
                        }
                    },
                    hoverKey = "detail_close_$resolvedId",
                )
            }
        }

        AnimatedContent(
            targetState = isStackViewOpen,
            transitionSpec = {
                if (targetState) {
                    (fadeIn(tween(200)) + scaleIn(initialScale = 0.92f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow))) togetherWith
                        (fadeOut(tween(150)) + scaleOut(targetScale = 0.88f, animationSpec = tween(150)))
                } else {
                    (fadeIn(tween(200)) + scaleIn(initialScale = 0.90f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow))) togetherWith
                        (fadeOut(tween(150)) + scaleOut(targetScale = 1.04f, animationSpec = tween(150)))
                }
            },
            label = "ios_terminal_task_stack_transition",
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { showingStack ->
            if (showingStack) {
                TerminalTaskStackView(
                    backend = backend,
                    deckState = deckState,
                    agents = agents,
                    onSelectCard = { cardId -> TerminalDeckController.select(cardId) },
                    onDismissCard = { cardId -> handleDismissCard(cardId) },
                    onBackToActive = { TerminalDeckController.setStackViewOpen(false) },
                    onCloseAll = { handleCloseAll() },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
        // Approval Action Panel
        agent.pendingApproval?.let { approval ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SpatialPalette.StatusApproval.copy(alpha = 0.14f))
                    .border(
                        1.dp,
                        SpatialPalette.StatusApproval.copy(alpha = 0.6f),
                        RoundedCornerShape(12.dp),
                    )
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = tr(
                            lang,
                            "PENDING APPROVAL • ${approval.riskLevel}: ${approval.summary}",
                            "待审批 • ${approval.riskLevel}：${approval.summary}",
                        ),
                        color = SpatialPalette.StatusApproval,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
                Spacer(modifier = Modifier.width(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    CrystalEyeButton(
                        label = tr(lang, "Approve", "批准"),
                        contentColor = SpatialPalette.StatusRunning,
                        onClick = {
                            coroutineScope.launch {
                                backend.approve(agent.id)
                                NeuralChoreographyController.triggerCelebration(
                                    tr(lang, "Approved ${agent.name}!", "已批准 ${agent.name}！")
                                )
                            }
                        },
                        hoverKey = "detail_approve_${agent.id}",
                    )
                    CrystalEyeButton(
                        label = tr(lang, "Reject", "拒绝"),
                        contentColor = SpatialPalette.StatusError,
                        onClick = { coroutineScope.launch { backend.reject(agent.id) } },
                        hoverKey = "detail_reject_${agent.id}",
                    )
                }
            }
        }

        // Error Banner
        agent.lastError?.let { errorMsg ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SpatialPalette.StatusError.copy(alpha = 0.14f))
                    .border(
                        1.dp,
                        SpatialPalette.StatusError.copy(alpha = 0.55f),
                        RoundedCornerShape(12.dp),
                    )
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = errorMsg,
                    color = SpatialPalette.StatusError,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.width(10.dp))
                CrystalEyeButton(
                    label = tr(lang, "Retry", "重试"),
                    contentColor = SpatialPalette.Accent,
                    onClick = { coroutineScope.launch { backend.retry(agent.id) } },
                    hoverKey = "detail_retry_${agent.id}",
                )
            }
        }

        HorizontalDivider(color = SpatialPalette.CardBorder)

        // Original Agent Terminal Surface (Live PTY + Full History)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SpatialPalette.TerminalBg)
                .border(1.dp, SpatialPalette.CardBorder, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Terminal / Diff / Timeline Toolbar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CrystalEyeButton(
                        label = tr(lang, "Terminal", "实时终端"),
                        active = activeTab == InspectorTerminalTab.LIVE_TERMINAL,
                        fontSize = 12.5.sp,
                        onClick = { activeTab = InspectorTerminalTab.LIVE_TERMINAL },
                        hoverKey = "detail_tab_live",
                    )
                    CrystalBarDivider()
                    val diffCount = diffSnapshot?.files?.size ?: 0
                    val diffTabLabel = if (diffCount > 0) {
                        tr(lang, "Changes ($diffCount)", "代码变更 ($diffCount)")
                    } else {
                        tr(lang, "Changes", "代码变更")
                    }
                    CrystalEyeButton(
                        label = diffTabLabel,
                        active = activeTab == InspectorTerminalTab.CHANGES_DIFF,
                        fontSize = 12.5.sp,
                        onClick = {
                            activeTab = InspectorTerminalTab.CHANGES_DIFF
                            loadWorkspaceDiff()
                        },
                        hoverKey = "detail_tab_diff",
                    )
                    CrystalBarDivider()
                    CrystalEyeButton(
                        label = tr(lang, "Timeline (${timelineSteps.size})", "轨迹 (${timelineSteps.size})"),
                        active = activeTab == InspectorTerminalTab.TIMELINE,
                        fontSize = 12.5.sp,
                        onClick = { activeTab = InspectorTerminalTab.TIMELINE },
                        hoverKey = "detail_tab_timeline",
                    )
                    CrystalBarDivider()
                    CrystalEyeButton(
                        label = if (historyLoading) {
                            tr(lang, "History…", "加载历史…")
                        } else {
                            tr(lang, "History", "完整历史")
                        },
                        active = activeTab == InspectorTerminalTab.FULL_HISTORY,
                        fontSize = 12.5.sp,
                        onClick = {
                            activeTab = InspectorTerminalTab.FULL_HISTORY
                            loadFullHistory()
                        },
                        hoverKey = "detail_tab_hist",
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (activeTab == InspectorTerminalTab.CHANGES_DIFF) {
                        CrystalEyeButton(
                            label = if (diffLoading) tr(lang, "Refreshing…", "刷新中…") else tr(lang, "↻ Refresh", "↻ 刷新"),
                            contentColor = SpatialPalette.Accent,
                            fontSize = 12.sp,
                            height = 30.dp,
                            onClick = { loadWorkspaceDiff() },
                            hoverKey = "detail_diff_refresh",
                        )
                    } else {
                        Text(
                            text = terminalStatusNote,
                            color = SpatialPalette.TextMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        CrystalEyeButton(
                            label = tr(lang, "↓ Latest", "↓ 最新"),
                            contentColor = SpatialPalette.TextSecondary,
                            fontSize = 12.sp,
                            height = 30.dp,
                            onClick = {
                                coroutineScope.launch {
                                    when (activeTab) {
                                        InspectorTerminalTab.LIVE_TERMINAL -> {
                                            if (terminalSnapshot.lines.isNotEmpty()) {
                                                liveListState.scrollToItem(terminalSnapshot.lines.lastIndex)
                                            }
                                        }
                                        InspectorTerminalTab.FULL_HISTORY -> {
                                            if (historyLines.isNotEmpty()) {
                                                historyListState.scrollToItem(historyLines.lastIndex)
                                            }
                                        }
                                        InspectorTerminalTab.TIMELINE -> {
                                            if (timelineSteps.isNotEmpty()) {
                                                timelineListState.scrollToItem(timelineSteps.lastIndex)
                                            }
                                        }
                                        InspectorTerminalTab.CHANGES_DIFF -> Unit
                                    }
                                }
                            },
                            hoverKey = "detail_latest",
                        )
                    }
                }
            }

            when (activeTab) {
                InspectorTerminalTab.CHANGES_DIFF -> {
                    WorkspaceDiffView(
                        snapshot = diffSnapshot,
                        loading = diffLoading,
                        error = diffError,
                        listState = diffListState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
                InspectorTerminalTab.TIMELINE -> {
                    ActivityTimelineView(
                        steps = timelineSteps,
                        listState = timelineListState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
                InspectorTerminalTab.LIVE_TERMINAL,
                InspectorTerminalTab.FULL_HISTORY,
                -> {
                    val displayLines = if (activeTab == InspectorTerminalTab.LIVE_TERMINAL) {
                        terminalSnapshot.lines
                    } else {
                        historyLines
                    }
                    val listState = if (activeTab == InspectorTerminalTab.LIVE_TERMINAL) {
                        liveListState
                    } else {
                        historyListState
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        items(displayLines, key = { it.index }) { line ->
                            AnsiTerminalRow(line = line)
                        }
                    }
                }
            }
        }

        // 1-Tap Slash Commands + Interactive Terminal Key Strip (zero XR typing for routine ops!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (cmd in QuickPromptCatalog.commands) {
                CrystalEyeButton(
                    label = "${cmd.chip} ${tr(lang, cmd.labelEn, cmd.labelZh)}",
                    contentColor = SpatialPalette.Accent,
                    fontSize = 12.sp,
                    height = 32.dp,
                    horizontalPadding = 9.dp,
                    onClick = {
                        if (cmd.chip == "/diff") {
                            activeTab = InspectorTerminalTab.CHANGES_DIFF
                            loadWorkspaceDiff()
                        } else {
                            submitPromptText(tr(lang, cmd.promptEn, cmd.promptZh))
                        }
                    },
                    hoverKey = "term_slash_${cmd.chip}",
                )
            }
            CrystalBarDivider()
            for (key in TerminalKey.entries) {
                CrystalEyeButton(
                    label = key.label,
                    contentColor = if (key == TerminalKey.CTRL_C) {
                        SpatialPalette.StatusError
                    } else {
                        SpatialPalette.TextPrimary
                    },
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    height = 32.dp,
                    horizontalPadding = 9.dp,
                    onClick = { sendTerminalKey(key) },
                    hoverKey = "term_key_${key.name}",
                )
            }
        }

        // Live Voice Waveform Banner when dictating into this terminal
        if (voiceState.isListening || !voiceState.statusNote.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .crystalSurface(
                        cornerRadius = 12.dp,
                        fill = SpatialPalette.HoverCapsuleBg,
                        borderColor = SpatialPalette.Accent.copy(alpha = 0.5f),
                        borderWidth = 1.dp,
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (voiceState.isListening) SpatialPalette.StatusError else SpatialPalette.Accent)
                    )
                    Text(
                        text = voiceState.partialTranscript.ifBlank {
                            voiceState.statusNote ?: tr(lang, "Listening…", "正在聆听…")
                        },
                        color = SpatialPalette.TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (voiceState.isListening) {
                    CrystalEyeButton(
                        label = tr(lang, "Stop", "停止"),
                        contentColor = SpatialPalette.StatusError,
                        fontSize = 12.sp,
                        height = 28.dp,
                        onClick = { voiceController.stopListening() },
                        hoverKey = "detail_voice_stop",
                    )
                }
            }
        }

        // Prompt / Terminal Input Bar + Voice Dictation Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CrystalEyeButton(
                label = if (voiceState.isListening) tr(lang, "● Listening", "● 聆听中") else tr(lang, "🎙 Voice", "🎙 语音"),
                active = voiceState.isListening,
                contentColor = if (voiceState.isListening) SpatialPalette.StatusError else SpatialPalette.Accent,
                fontSize = 13.sp,
                height = 38.dp,
                horizontalPadding = 12.dp,
                onClick = {
                    voiceController.startListening(
                        language = lang,
                        isDemoMode = connectionState.mode == BackendMode.DEMO,
                        onFinalTranscript = { spoken -> handleVoiceTranscript(spoken) },
                    )
                },
                hoverKey = "detail_voice_mic",
            )
            TextField(
                value = promptText,
                onValueChange = { promptText = it },
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { onPromptFocusChanged(it.isFocused) },
                placeholder = {
                    Text(
                        text = tr(
                            lang,
                            "Speak or type into ${agent.name}…",
                            "语音或输入指令发送给 ${agent.name}…",
                        ),
                        color = SpatialPalette.TextMuted,
                        fontSize = 14.sp,
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submitPrompt() }),
                colors = SpatialPalette.textFieldColors(),
            )
            CrystalEyeButton(
                label = tr(lang, "Send", "发送"),
                enabled = promptText.isNotBlank(),
                contentColor = SpatialPalette.Accent,
                fontSize = 14.sp,
                height = 38.dp,
                horizontalPadding = 16.dp,
                onClick = { submitPrompt() },
                hoverKey = "detail_send",
            )
        }

        // iOS-style bottom Home / Task Switcher Indicator Pill when multiple terminals are stacked
        if (enableTaskStack && deckState.count > 1) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                CrystalEyeItemContainer(
                    selected = false,
                    showSelectedCapsule = false,
                    onClick = { TerminalDeckController.setStackViewOpen(true) },
                    cornerRadius = 999.dp,
                    hoverKey = "ios_home_stack_pill",
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(SpatialPalette.TextMuted.copy(alpha = 0.55f)),
                        )
                        Text(
                            text = tr(
                                lang,
                                "⊞ ${deckState.count} Tasks · Fan Out",
                                "⊞ ${deckState.count} 个终端 · 展开任务栈",
                            ),
                            color = SpatialPalette.Accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(SpatialPalette.TextMuted.copy(alpha = 0.55f)),
                        )
                    }
                }
            }
        }
                }
            }
        }
    }
}

@Composable
private fun AnsiTerminalRow(line: TerminalLine) {
    val defaultFg = SpatialPalette.TextPrimary
    val isDark = SpatialPalette.current.isDark
    val styled = remember(line, defaultFg, isDark) {
        buildAnnotatedString {
            for (span in line.spans) {
                val hasExplicitBg = span.bgArgb != null
                val fgColor = span.fgArgb?.let { argb ->
                    val raw = Color(argb)
                    val lum = raw.luminance()
                    when {
                        // Keep dark/light foreground legible across Day and Night themes
                        !hasExplicitBg && isDark && lum < 0.12f -> defaultFg
                        !hasExplicitBg && !isDark && lum > 0.86f -> defaultFg
                        else -> raw
                    }
                } ?: defaultFg
                val effectiveFg = if (span.dim) fgColor.copy(alpha = 0.62f) else fgColor
                val bgColor = span.bgArgb?.let { Color(it) } ?: Color.Unspecified
                withStyle(
                    SpanStyle(
                        color = effectiveFg,
                        background = bgColor,
                        fontWeight = if (span.bold) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (span.italic) FontStyle.Italic else FontStyle.Normal,
                        textDecoration = if (span.underline) TextDecoration.Underline else TextDecoration.None,
                    )
                ) {
                    append(span.text)
                }
            }
        }
    }

    Text(
        text = styled,
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun WorkspaceDiffView(
    snapshot: WorkspaceDiffSnapshot?,
    loading: Boolean,
    error: String?,
    listState: androidx.compose.foundation.lazy.LazyListState,
    modifier: Modifier = Modifier,
) {
    val lang = currentAppLanguage()
    when {
        loading && snapshot == null -> {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                Text(
                    text = tr(lang, "Loading git diff…", "正在加载代码变更…"),
                    color = SpatialPalette.TextSecondary,
                    fontSize = 13.sp,
                )
            }
        }
        error != null -> {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                Text(
                    text = error,
                    color = SpatialPalette.StatusError,
                    fontSize = 13.sp,
                )
            }
        }
        snapshot == null || snapshot.files.isEmpty() -> {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                Text(
                    text = tr(
                        lang,
                        "Working tree is clean — no uncommitted changes yet.",
                        "工作区暂无未提交的代码变更。",
                    ),
                    color = SpatialPalette.TextSecondary,
                    fontSize = 13.sp,
                )
            }
        }
        else -> {
            LazyColumn(
                state = listState,
                modifier = modifier,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                item(key = "diff_summary_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(SpatialPalette.CardBg)
                            .border(0.75.dp, SpatialPalette.CardBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = snapshot.summaryNote ?: tr(
                                lang,
                                "${snapshot.branch} · ${snapshot.files.size} file(s) changed",
                                "${snapshot.branch} · ${snapshot.files.size} 个文件已修改",
                            ),
                            color = SpatialPalette.TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "+${snapshot.totalAdded}",
                                color = SpatialPalette.StatusRunning,
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "-${snapshot.totalRemoved}",
                                color = SpatialPalette.StatusError,
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                items(snapshot.files, key = { it.path }) { file ->
                    DiffFileCard(file = file)
                }
            }
        }
    }
}

@Composable
private fun DiffFileCard(file: DiffFileChange) {
    val badgeColor = when (file.statusCode.uppercase()) {
        "A", "??" -> SpatialPalette.StatusRunning
        "D" -> SpatialPalette.StatusError
        else -> SpatialPalette.Accent
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SpatialPalette.CardBg)
            .border(0.75.dp, SpatialPalette.CardBorder, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = file.statusCode,
                    color = badgeColor,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = file.path,
                    color = SpatialPalette.TextPrimary,
                    fontSize = 12.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (file.addedLines > 0) {
                    Text(
                        text = "+${file.addedLines}",
                        color = SpatialPalette.StatusRunning,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                if (file.removedLines > 0) {
                    Text(
                        text = "-${file.removedLines}",
                        color = SpatialPalette.StatusError,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
        if (file.patchLines.isNotEmpty()) {
            HorizontalDivider(color = SpatialPalette.DividerColor)
            for (line in file.patchLines.take(40)) {
                val (fg, bg) = when (line.kind) {
                    DiffLineKind.ADDED -> SpatialPalette.StatusRunning to SpatialPalette.StatusRunning.copy(alpha = 0.10f)
                    DiffLineKind.REMOVED -> SpatialPalette.StatusError to SpatialPalette.StatusError.copy(alpha = 0.10f)
                    DiffLineKind.HUNK -> SpatialPalette.Accent to SpatialPalette.Accent.copy(alpha = 0.08f)
                    DiffLineKind.HEADER, DiffLineKind.CONTEXT -> SpatialPalette.TextSecondary to Color.Transparent
                }
                Text(
                    text = line.text,
                    color = fg,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(bg)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun ActivityTimelineView(
    steps: List<ActivityStepEntry>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    modifier: Modifier = Modifier,
) {
    val lang = currentAppLanguage()
    if (steps.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text(
                text = tr(lang, "No agent activity recorded yet.", "暂无执行轨迹记录。"),
                color = SpatialPalette.TextSecondary,
                fontSize = 13.sp,
            )
        }
        return
    }
    LazyColumn(
        state = listState,
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
    ) {
        items(steps, key = { it.id }) { step ->
            val accent = when (step.kind) {
                ActivityStepKind.TOOL -> SpatialPalette.Accent
                ActivityStepKind.SUCCESS -> SpatialPalette.StatusRunning
                ActivityStepKind.APPROVAL -> SpatialPalette.StatusApproval
                ActivityStepKind.ERROR -> SpatialPalette.StatusError
                ActivityStepKind.USER -> Color(0xFF7C3AED)
                ActivityStepKind.INFO -> SpatialPalette.TextSecondary
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SpatialPalette.CardBg)
                    .border(0.75.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = step.badge,
                    color = accent,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = step.title,
                        color = SpatialPalette.TextPrimary,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        fontFamily = if (step.kind == ActivityStepKind.TOOL) FontFamily.Monospace else FontFamily.Default,
                    )
                    if (!step.detail.isNullOrBlank()) {
                        Text(
                            text = step.detail,
                            color = accent,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }
    }
}

/**
 * True iOS App Switcher–style horizontal overlapping 3D card deck for switching or dismissing
 * multiple open agent terminals inside a single right-side Cloud Crystal window.
 *
 * - Horizontal overlapping portrait terminal window cards with center-weighted 3D perspective
 *   (`rotationY`, depth scale, `zIndex`).
 * - Swipe UP on any card to dismiss it (just like iOS multitasking), or tap the card's red `×`.
 * - Tap any card to smoothly zoom it back to the live interactive terminal.
 */
@Composable
private fun TerminalTaskStackView(
    backend: AgentBackend,
    deckState: TerminalDeckState,
    agents: List<AgentSession>,
    onSelectCard: (String) -> Unit,
    onDismissCard: (String) -> Unit,
    onBackToActive: () -> Unit,
    onCloseAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lang = currentAppLanguage()
    val density = LocalDensity.current.density
    val agentById = remember(agents) { agents.associateBy { it.id } }
    val carouselState = rememberLazyListState()

    val centeredIndex by remember {
        derivedStateOf {
            val info = carouselState.layoutInfo
            val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { item ->
                abs((item.offset + item.size / 2) - viewportCenter)
            }?.index ?: 0
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalDivider(color = SpatialPalette.CardBorder)

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            LazyRow(
                state = carouselState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 44.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy((-36).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(
                    items = deckState.openAgentIds,
                    key = { _, id -> id },
                ) { index, cardId ->
                    val cardAgent = agentById[cardId]
                    val isActive = cardId == deckState.activeAgentId
                    val logs by remember(backend, cardId) { backend.observeLogs(cardId) }.collectAsState()

                    // Compute smooth center-distance offset for true iOS App Switcher 3D fan & overlap
                    val layoutInfo = carouselState.layoutInfo
                    val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                    val viewportWidth = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(1)
                    val viewportCenter = layoutInfo.viewportStartOffset + viewportWidth / 2f
                    val normalizedOffset = if (itemInfo != null) {
                        val itemCenter = itemInfo.offset + itemInfo.size / 2f
                        ((itemCenter - viewportCenter) / (viewportWidth * 0.45f)).coerceIn(-1.5f, 1.5f)
                    } else {
                        (index - centeredIndex).toFloat().coerceIn(-1.5f, 1.5f)
                    }

                    val cardScale = (1f - abs(normalizedOffset) * 0.11f).coerceIn(0.82f, 1f)
                    val cardYaw = (-normalizedOffset * 13f).coerceIn(-18f, 18f)
                    val cardZIndex = 20f - abs(normalizedOffset) * 5f + if (isActive) 0.5f else 0f

                    // Swipe-up-to-dismiss state (just like flicking an app card away on iOS!)
                    var rawDragY by remember(cardId) { mutableFloatStateOf(0f) }
                    val animatedDragY by animateFloatAsState(
                        targetValue = rawDragY,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "ios_card_drag_y_$cardId",
                    )
                    val dismissAlpha = (1f - (-animatedDragY / 260f).coerceIn(0f, 0.85f))

                    val previewLines = remember(logs, cardAgent) {
                        buildList {
                            cardAgent?.pendingApproval?.let { approval ->
                                add("⚠ ${approval.summary}")
                                add("> ${approval.command}")
                            }
                            cardAgent?.lastError?.let { err ->
                                add("✕ $err")
                            }
                            val tailLogs = logs
                                .map { it.message.trim() }
                                .filter { it.isNotEmpty() }
                                .takeLast(12)
                            addAll(tailLogs)
                            if (isEmpty() && !cardAgent?.currentTask.isNullOrBlank()) {
                                add("> ${cardAgent?.currentTask}")
                            }
                        }.take(12)
                    }

                    val cardShape = RoundedCornerShape(22.dp)
                    val borderColor = if (isActive) {
                        SpatialPalette.Accent.copy(alpha = 0.65f)
                    } else {
                        SpatialPalette.CardBorder
                    }

                    Box(
                        modifier = Modifier
                            .zIndex(cardZIndex)
                            .width(316.dp)
                            .fillMaxHeight()
                            .graphicsLayer {
                                scaleX = cardScale
                                scaleY = cardScale
                                rotationY = cardYaw
                                translationY = animatedDragY
                                alpha = dismissAlpha
                                cameraDistance = 14f * density
                            }
                            .draggable(
                                orientation = Orientation.Vertical,
                                state = rememberDraggableState { delta ->
                                    rawDragY = (rawDragY + delta).coerceIn(-280f, 24f)
                                },
                                onDragStopped = {
                                    if (rawDragY < -115f) {
                                        onDismissCard(cardId)
                                    } else {
                                        rawDragY = 0f
                                    }
                                },
                            ),
                    ) {
                        CrystalEyeItemContainer(
                            selected = isActive,
                            showSelectedCapsule = false,
                            onClick = { onSelectCard(cardId) },
                            cornerRadius = 22.dp,
                            hoverKey = "term_ios_card_$cardId",
                            modifier = Modifier
                                .fillMaxSize()
                                .shadow(
                                    elevation = if (abs(normalizedOffset) < 0.35f) 16.dp else 8.dp,
                                    shape = cardShape,
                                    ambientColor = Color(0x260F172A),
                                    spotColor = Color(0x2E0F172A),
                                )
                                .clip(cardShape)
                                .background(if (isActive) SpatialPalette.HoverCapsuleBg else SpatialPalette.CardBg)
                                .border(if (isActive) 1.5.dp else 1.dp, borderColor, cardShape),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                // Mini-Window Header
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (cardAgent != null) {
                                                        SpatialPalette.colorFor(cardAgent.status)
                                                    } else {
                                                        SpatialPalette.StatusIdle
                                                    }
                                                ),
                                        )
                                        Text(
                                            text = cardAgent?.name ?: cardId,
                                            color = if (isActive) SpatialPalette.Accent else SpatialPalette.TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    CrystalEyeButton(
                                        label = "×",
                                        contentColor = SpatialPalette.StatusError,
                                        fontSize = 15.sp,
                                        height = 28.dp,
                                        horizontalPadding = 9.dp,
                                        onClick = { onDismissCard(cardId) },
                                        hoverKey = "term_ios_dismiss_$cardId",
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (cardAgent != null) {
                                            "${cardAgent.workspace} · ${cardAgent.model}"
                                        } else {
                                            cardId
                                        },
                                        color = SpatialPalette.TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (cardAgent != null) {
                                        StatusBadge(status = cardAgent.status)
                                    }
                                }

                                // Live Portrait Mini-Terminal Snapshot
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(SpatialPalette.TerminalBg)
                                        .border(1.dp, SpatialPalette.CardBorder, RoundedCornerShape(14.dp))
                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (previewLines.isEmpty()) {
                                        Text(
                                            text = tr(lang, "Live PTY ready — tap card to focus", "实时终端就绪 — 点击卡片切换前台"),
                                            color = SpatialPalette.TextMuted,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    } else {
                                        for (line in previewLines) {
                                            val lineColor = when {
                                                line.startsWith("✕") -> SpatialPalette.StatusError
                                                line.startsWith("⚠") -> SpatialPalette.StatusApproval
                                                line.startsWith(">") -> SpatialPalette.Accent
                                                line.contains("✓") -> SpatialPalette.StatusRunning
                                                else -> SpatialPalette.TextSecondary
                                            }
                                            Text(
                                                text = line,
                                                color = lineColor,
                                                fontSize = 10.5.sp,
                                                lineHeight = 14.5.sp,
                                                fontFamily = FontFamily.Monospace,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }

                                // Bottom iOS Swipe-Up Hint
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (isActive) {
                                            tr(lang, "● Active Terminal", "● 当前前台终端")
                                        } else {
                                            tr(lang, "Tap to bring forward", "点击切至前台")
                                        },
                                        color = if (isActive) SpatialPalette.Accent else SpatialPalette.TextMuted,
                                        fontSize = 10.5.sp,
                                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                    Text(
                                        text = tr(lang, "↑ Swipe up to close", "↑ 上滑关闭"),
                                        color = SpatialPalette.TextMuted,
                                        fontSize = 10.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = SpatialPalette.CardBorder)

        // iOS Task Switcher Footer (Page Dots + Back + Close All)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    deckState.openAgentIds.forEachIndexed { idx, _ ->
                        val isCenter = idx == centeredIndex
                        Box(
                            modifier = Modifier
                                .width(if (isCenter) 18.dp else 6.dp)
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (isCenter) SpatialPalette.Accent else SpatialPalette.TextMuted.copy(alpha = 0.45f)
                                ),
                        )
                    }
                }
                Text(
                    text = tr(
                        lang,
                        "${deckState.count} stacked · Drag ↔ or swipe ↑",
                        "共 ${deckState.count} 个堆叠 · 左右滑动切换，上滑关闭",
                    ),
                    color = SpatialPalette.TextMuted,
                    fontSize = 11.5.sp,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CrystalEyeButton(
                    label = tr(lang, "Back", "返回"),
                    contentColor = SpatialPalette.Accent,
                    onClick = onBackToActive,
                    hoverKey = "term_stack_back",
                )
                CrystalEyeButton(
                    label = tr(lang, "Close All", "全部关闭"),
                    contentColor = SpatialPalette.StatusError,
                    onClick = onCloseAll,
                    hoverKey = "term_stack_close_all",
                )
            }
        }
    }
}
