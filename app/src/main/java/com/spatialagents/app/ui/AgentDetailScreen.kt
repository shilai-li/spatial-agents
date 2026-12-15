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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.TerminalAttachment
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
) {
    val agents by backend.agents.collectAsState()
    val connectionState by backend.connectionState.collectAsState()
    val agent = remember(agents, agentId) {
        agents.firstOrNull { it.id == agentId } ?: agents.firstOrNull()
    }
    val resolvedId = agent?.id ?: agentId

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
        mutableStateOf("Attaching live SSH terminal…")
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
                                    text = "Unable to read full history: ${err.message}",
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
        terminalStatusNote = "Attaching live terminal ($resolvedId)…"

        val handle = backend.attachTerminal(
            agentId = resolvedId,
            cols = 76,
            rows = 28,
            onData = { bytes ->
                emulator.feed(bytes)
                val snap = emulator.snapshot()
                coroutineScope.launch(Dispatchers.Main.immediate) {
                    terminalSnapshot = snap
                    terminalStatusNote = if (snap.inAltScreen) {
                        "Live SSH TUI • tap Full History for full prior scrollback"
                    } else {
                        "Live SSH PTY (${snap.lines.size} lines)"
                    }
                }
            },
            onClosed = { err ->
                coroutineScope.launch(Dispatchers.Main.immediate) {
                    terminalStatusNote = if (err != null) {
                        "Terminal closed: $err"
                    } else {
                        "Terminal detached"
                    }
                }
            },
        )
        attachment = handle
        if (handle != null) {
            activeTab = InspectorTerminalTab.LIVE_TERMINAL
        } else {
            terminalStatusNote = "Showing read-only history (live PTY unavailable)"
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
        } else if (agent != null) {
            coroutineScope.launch {
                when (key) {
                    TerminalKey.YES -> backend.approve(agent.id)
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
            .background(SpatialPalette.PanelBg)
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
                        text = "Agent not found ($agentId)",
                        color = SpatialPalette.TextSecondary,
                        fontSize = 16.sp,
                    )
                    Button(onClick = onCloseWindow, size = ButtonDefaults.Small) {
                        Text("Close Window")
                    }
                }
            }
            return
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
                        text = agent.name,
                        color = SpatialPalette.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    StatusBadge(status = agent.status)
                }
                Text(
                    text = "${agent.id}  •  ${agent.workspace} (${agent.branch})  •  ${agent.model}",
                    color = SpatialPalette.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                    Button(
                        onClick = onTogglePinOpen,
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isPinnedOpen) {
                                SpatialPalette.Accent.copy(alpha = 0.22f)
                            } else {
                                SpatialPalette.SecondaryButtonBg
                            },
                            contentColor = if (isPinnedOpen) {
                                SpatialPalette.Accent
                            } else {
                                SpatialPalette.TextSecondary
                            },
                        ),
                    ) {
                        Text(if (isPinnedOpen) "Pinned" else "Pin", fontSize = 12.sp)
                    }
                }

                Button(
                    onClick = onCloseWindow,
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
                        text = "PENDING APPROVAL • ${approval.riskLevel}: ${approval.summary}",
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { coroutineScope.launch { backend.approve(agent.id) } },
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.ApproveButtonBg,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text("Approve", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = { coroutineScope.launch { backend.reject(agent.id) } },
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.RejectButtonBg,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text("Reject", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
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
                Button(
                    onClick = { coroutineScope.launch { backend.retry(agent.id) } },
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SpatialPalette.PrimaryButtonBg,
                        contentColor = Color.White,
                    ),
                ) {
                    Text("Retry", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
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
                    Button(
                        onClick = { activeTab = InspectorTerminalTab.LIVE_TERMINAL },
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (activeTab == InspectorTerminalTab.LIVE_TERMINAL) {
                                SpatialPalette.PrimaryButtonBg
                            } else {
                                SpatialPalette.SecondaryButtonBg
                            },
                            contentColor = if (activeTab == InspectorTerminalTab.LIVE_TERMINAL) {
                                Color.White
                            } else {
                                SpatialPalette.TextSecondary
                            },
                        ),
                    ) {
                        Text("Live Terminal", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = {
                            activeTab = InspectorTerminalTab.FULL_HISTORY
                            loadFullHistory()
                        },
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (activeTab == InspectorTerminalTab.FULL_HISTORY) {
                                SpatialPalette.PrimaryButtonBg
                            } else {
                                SpatialPalette.SecondaryButtonBg
                            },
                            contentColor = if (activeTab == InspectorTerminalTab.FULL_HISTORY) {
                                Color.White
                            } else {
                                SpatialPalette.TextSecondary
                            },
                        ),
                    ) {
                        Text(
                            if (historyLoading) "Loading History…" else "Full History",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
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
                    Button(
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
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.SecondaryButtonBg,
                            contentColor = SpatialPalette.TextSecondary,
                        ),
                    ) {
                        Text("↓ Latest", fontSize = 11.sp)
                    }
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
                Button(
                    onClick = { sendTerminalKey(key) },
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (key == TerminalKey.CTRL_C) {
                            SpatialPalette.RejectButtonBg.copy(alpha = 0.25f)
                        } else {
                            SpatialPalette.SecondaryButtonBg
                        },
                        contentColor = if (key == TerminalKey.CTRL_C) {
                            SpatialPalette.StatusError
                        } else {
                            SpatialPalette.TextPrimary
                        },
                    ),
                ) {
                    Text(
                        text = key.label,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                    )
                }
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
                        text = "Type into ${agent.name} terminal and press Send…",
                        color = SpatialPalette.TextMuted,
                        fontSize = 15.sp,
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submitPrompt() }),
                colors = SpatialPalette.textFieldColors(),
            )
            Button(
                onClick = { submitPrompt() },
                enabled = promptText.isNotBlank(),
                size = ButtonDefaults.Regular,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SpatialPalette.PrimaryButtonBg,
                    contentColor = Color.White,
                ),
            ) {
                Text("Send", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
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
