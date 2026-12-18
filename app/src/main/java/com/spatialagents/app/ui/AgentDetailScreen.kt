package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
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
import com.spatialagents.app.backend.AgentBackend
import com.spatialagents.app.backend.AgentSession
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.TerminalAttachment
import com.spatialagents.app.spatial.NeuralChoreographyController
import com.spatialagents.app.spatial.RgbColor
import com.spatialagents.app.spatial.SwarmOrbitStateController
import com.spatialagents.app.terminal.TerminalKey
import com.spatialagents.app.terminal.TerminalLine
import com.spatialagents.app.terminal.TerminalSnapshot
import com.spatialagents.app.terminal.Vt100TerminalEmulator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private enum class InspectorTerminalTab {
    LIVE_TERMINAL,
    FULL_HISTORY,
}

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
    val liveListState = rememberLazyListState()
    val historyListState = rememberLazyListState()

    var activeTab by remember { mutableStateOf(InspectorTerminalTab.LIVE_TERMINAL) }
    var promptText by remember { mutableStateOf("") }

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

    fun submitPrompt() {
        val text = promptText.trim()
        if (text.isEmpty() || agent == null) return
        promptText = ""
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
                }
            }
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

        // Compact Top Stack Switcher Strip (shown whenever 2+ terminals are stacked in this window)
        if (enableTaskStack && deckState.count > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (cardId in deckState.openAgentIds) {
                    val cardAgent = agents.firstOrNull { it.id == cardId }
                    val isActiveCard = cardId == resolvedId && !isStackViewOpen
                    val dotColor = if (cardAgent != null) {
                        SpatialPalette.colorFor(cardAgent.status)
                    } else {
                        SpatialPalette.StatusIdle
                    }
                    CrystalEyeItemContainer(
                        selected = isActiveCard,
                        showSelectedCapsule = true,
                        onClick = { TerminalDeckController.select(cardId) },
                        cornerRadius = 14.dp,
                        hoverKey = "term_deck_tab_$cardId",
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                            Text(
                                text = cardAgent?.name ?: cardId,
                                color = if (isActiveCard) SpatialPalette.Accent else SpatialPalette.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (isActiveCard) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            CrystalEyeCloseButton(
                                onClick = { handleDismissCard(cardId) },
                                hoverKey = "term_deck_tab_close_$cardId",
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = SpatialPalette.CardBorder)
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

        if (isStackViewOpen) {
            HorizontalDivider(color = SpatialPalette.CardBorder)
            TerminalTaskStackView(
                backend = backend,
                deckState = deckState,
                agents = agents,
                onSelectCard = { cardId -> TerminalDeckController.select(cardId) },
                onDismissCard = { cardId -> handleDismissCard(cardId) },
                onBackToActive = { TerminalDeckController.setStackViewOpen(false) },
                onCloseAll = { handleCloseAll() },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
            return
        }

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
            // Terminal Toolbar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CrystalEyeButton(
                        label = tr(lang, "Live Terminal", "实时终端"),
                        active = activeTab == InspectorTerminalTab.LIVE_TERMINAL,
                        onClick = { activeTab = InspectorTerminalTab.LIVE_TERMINAL },
                        hoverKey = "detail_tab_live",
                    )
                    CrystalBarDivider()
                    CrystalEyeButton(
                        label = if (historyLoading) {
                            tr(lang, "Loading History…", "正在加载历史…")
                        } else {
                            tr(lang, "Full History", "完整历史")
                        },
                        active = activeTab == InspectorTerminalTab.FULL_HISTORY,
                        onClick = {
                            activeTab = InspectorTerminalTab.FULL_HISTORY
                            loadFullHistory()
                        },
                        hoverKey = "detail_tab_hist",
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = terminalStatusNote,
                        color = SpatialPalette.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    CrystalEyeButton(
                        label = tr(lang, "↓ Latest", "↓ 最新"),
                        contentColor = SpatialPalette.TextSecondary,
                        fontSize = 11.sp,
                        height = 30.dp,
                        onClick = {
                            coroutineScope.launch {
                                if (activeTab == InspectorTerminalTab.LIVE_TERMINAL) {
                                    if (terminalSnapshot.lines.isNotEmpty()) {
                                        liveListState.scrollToItem(terminalSnapshot.lines.lastIndex)
                                    }
                                } else if (historyLines.isNotEmpty()) {
                                    historyListState.scrollToItem(historyLines.lastIndex)
                                }
                            }
                        },
                        hoverKey = "detail_latest",
                    )
                }
            }

            // ANSI Styled Terminal Lines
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

        // Interactive Terminal Key Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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
                    horizontalPadding = 10.dp,
                    onClick = { sendTerminalKey(key) },
                    hoverKey = "term_key_${key.name}",
                )
            }
        }

        // Prompt / Terminal Input Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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
                            "Type into ${agent.name} terminal and press Send…",
                            "向 ${agent.name} 终端发送指令…",
                        ),
                        color = SpatialPalette.TextMuted,
                        fontSize = 15.sp,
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

/**
 * iOS-style vertical fanned card stack for switching or dismissing multiple open agent terminals
 * inside a single right-side Cloud Crystal window.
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
    val agentById = remember(agents) { agents.associateBy { it.id } }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp),
        ) {
            itemsIndexed(
                items = deckState.openAgentIds,
                key = { _, id -> id },
            ) { index, cardId ->
                val cardAgent = agentById[cardId]
                val isActive = cardId == deckState.activeAgentId
                val depthInset = (index.coerceAtMost(4) * 6).dp
                val depthScale = (1f - index.coerceAtMost(4) * 0.015f)
                val logs by remember(backend, cardId) { backend.observeLogs(cardId) }.collectAsState()

                val previewLines = remember(logs, cardAgent) {
                    buildList {
                        cardAgent?.pendingApproval?.let { approval ->
                            add("⚠ ${approval.summary}: ${approval.command}")
                        }
                        cardAgent?.lastError?.let { err ->
                            add("✕ $err")
                        }
                        val tailLogs = logs
                            .map { it.message.trim() }
                            .filter { it.isNotEmpty() }
                            .takeLast(3)
                        addAll(tailLogs)
                        if (isEmpty() && !cardAgent?.currentTask.isNullOrBlank()) {
                            add("> ${cardAgent?.currentTask}")
                        }
                    }.take(3)
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = depthInset)
                        .graphicsLayer {
                            scaleX = depthScale
                            scaleY = depthScale
                        },
                ) {
                    val cardShape = RoundedCornerShape(18.dp)
                    val borderColor = if (isActive) {
                        SpatialPalette.Accent.copy(alpha = 0.55f)
                    } else {
                        SpatialPalette.CardBorder
                    }
                    CrystalEyeItemContainer(
                        selected = isActive,
                        showSelectedCapsule = false,
                        onClick = { onSelectCard(cardId) },
                        cornerRadius = 18.dp,
                        hoverKey = "term_stack_card_$cardId",
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape)
                            .background(if (isActive) SpatialPalette.HoverCapsuleBg else SpatialPalette.CardBg)
                            .border(if (isActive) 1.5.dp else 1.dp, borderColor, cardShape),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "#${index + 1}",
                                        color = if (isActive) SpatialPalette.Accent else SpatialPalette.TextMuted,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                    )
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
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (cardAgent != null) {
                                        StatusBadge(status = cardAgent.status)
                                    }
                                    if (isActive) {
                                        Text(
                                            text = tr(lang, "Active", "当前"),
                                            color = SpatialPalette.Accent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }

                                CrystalEyeButton(
                                    label = "×",
                                    contentColor = SpatialPalette.StatusError,
                                    fontSize = 15.sp,
                                    height = 30.dp,
                                    horizontalPadding = 10.dp,
                                    onClick = { onDismissCard(cardId) },
                                    hoverKey = "term_stack_dismiss_$cardId",
                                )
                            }

                            if (cardAgent != null) {
                                Text(
                                    text = "${cardAgent.workspace} (${cardAgent.branch})  •  ${cardAgent.model}",
                                    color = SpatialPalette.TextSecondary,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SpatialPalette.TerminalBg)
                                    .border(1.dp, SpatialPalette.CardBorder, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                if (previewLines.isEmpty()) {
                                    Text(
                                        text = tr(lang, "Live PTY ready — tap to focus", "实时终端就绪 — 点击切换至前台"),
                                        color = SpatialPalette.TextMuted,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                } else {
                                    for (line in previewLines) {
                                        val lineColor = when {
                                            line.startsWith("✕") -> SpatialPalette.StatusError
                                            line.startsWith("⚠") -> SpatialPalette.StatusApproval
                                            else -> SpatialPalette.TextSecondary
                                        }
                                        Text(
                                            text = line,
                                            color = lineColor,
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = SpatialPalette.CardBorder)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = tr(
                    lang,
                    "${deckState.count} open · Tap a card to focus",
                    "共 ${deckState.count} 个终端 · 点击任意卡片恢复前台",
                ),
                color = SpatialPalette.TextMuted,
                fontSize = 12.sp,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CrystalEyeButton(
                    label = tr(lang, "Back to Terminal", "返回当前终端"),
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
