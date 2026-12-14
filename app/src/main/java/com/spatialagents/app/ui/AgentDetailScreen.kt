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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.spatialagents.app.backend.AgentBackend
import com.spatialagents.app.backend.AgentLogEntry
import com.spatialagents.app.backend.AgentStatus
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AgentDetailScreen(
    backend: AgentBackend,
    agentId: String,
    onCloseWindow: () -> Unit,
) {
    val agents by backend.agents.collectAsState()
    val agent = remember(agents, agentId) {
        agents.firstOrNull { it.id == agentId } ?: agents.firstOrNull()
    }
    val resolvedId = agent?.id ?: agentId
    val logsFlow = remember(backend, resolvedId) { backend.observeLogs(resolvedId) }
    val logs by logsFlow.collectAsState()

    val coroutineScope = rememberCoroutineScope()
    val logListState = rememberLazyListState()
    var promptText by remember { mutableStateOf("") }

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            logListState.animateScrollToItem(logs.lastIndex)
        }
    }

    fun submitPrompt() {
        val text = promptText.trim()
        if (text.isEmpty() || agent == null) return
        promptText = ""
        coroutineScope.launch {
            backend.sendPrompt(agent.id, text)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SpatialPalette.PanelBg)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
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
                verticalArrangement = Arrangement.spacedBy(3.dp),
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
                    text = "${agent.role}  •  ${agent.workspace} (${agent.branch})  •  ${agent.model}",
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
                when (agent.status) {
                    AgentStatus.RUNNING -> {
                        Button(
                            onClick = { coroutineScope.launch { backend.stop(agent.id) } },
                            size = ButtonDefaults.Small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SpatialPalette.SecondaryButtonBg,
                                contentColor = SpatialPalette.TextPrimary,
                            ),
                        ) {
                            Text("Pause", fontSize = 13.sp)
                        }
                    }
                    AgentStatus.IDLE -> {
                        Button(
                            onClick = { coroutineScope.launch { backend.start(agent.id) } },
                            size = ButtonDefaults.Small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SpatialPalette.SecondaryButtonBg,
                                contentColor = SpatialPalette.TextPrimary,
                            ),
                        ) {
                            Text("Resume", fontSize = 13.sp)
                        }
                    }
                    AgentStatus.ERROR -> {
                        Button(
                            onClick = { coroutineScope.launch { backend.retry(agent.id) } },
                            size = ButtonDefaults.Small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SpatialPalette.PrimaryButtonBg,
                                contentColor = Color.White,
                            ),
                        ) {
                            Text("Retry", fontSize = 13.sp)
                        }
                    }
                    AgentStatus.NEEDS_APPROVAL -> Unit
                }

                Button(
                    onClick = onCloseWindow,
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SpatialPalette.SecondaryButtonBg,
                        contentColor = SpatialPalette.TextSecondary,
                    ),
                ) {
                    Text("Close", fontSize = 13.sp)
                }
            }
        }

        // Approval Action Panel
        agent.pendingApproval?.let { approval ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SpatialPalette.StatusApproval.copy(alpha = 0.14f))
                    .border(
                        1.dp,
                        SpatialPalette.StatusApproval.copy(alpha = 0.6f),
                        RoundedCornerShape(14.dp)
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "PENDING APPROVAL • ${approval.riskLevel} RISK",
                    color = SpatialPalette.StatusApproval,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = approval.summary,
                    color = SpatialPalette.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(SpatialPalette.TerminalBg)
                        .padding(10.dp),
                ) {
                    Text(
                        text = approval.command,
                        color = SpatialPalette.TextPrimary,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { coroutineScope.launch { backend.approve(agent.id) } },
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.ApproveButtonBg,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text("Approve", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = { coroutineScope.launch { backend.reject(agent.id) } },
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.RejectButtonBg,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text("Reject", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
                        RoundedCornerShape(12.dp)
                    )
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = errorMsg,
                    color = SpatialPalette.StatusError,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Button(
                    onClick = { coroutineScope.launch { backend.retry(agent.id) } },
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SpatialPalette.PrimaryButtonBg,
                        contentColor = Color.White,
                    ),
                ) {
                    Text("Retry", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        HorizontalDivider(color = SpatialPalette.CardBorder)

        // Live Log Stream
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(SpatialPalette.TerminalBg)
                .border(1.dp, SpatialPalette.CardBorder, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "LIVE AGENT LOG",
                    color = SpatialPalette.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "${logs.size} lines",
                    color = SpatialPalette.TextMuted,
                    fontSize = 11.sp,
                )
            }

            LazyColumn(
                state = logListState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                items(logs, key = { it.id }) { entry ->
                    LogLineRow(entry = entry)
                }
            }
        }

        // Prompt Input Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                value = promptText,
                onValueChange = { promptText = it },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        text = "Send prompt to ${agent.name} (try 'deploy staging' to test approval)...",
                        color = SpatialPalette.TextMuted,
                        fontSize = 14.sp,
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submitPrompt() }),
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
private fun LogLineRow(entry: AgentLogEntry) {
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    val timeText = remember(entry.timestampMs) { timeFormat.format(Date(entry.timestampMs)) }
    val levelColor = SpatialPalette.colorFor(entry.level)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = timeText,
            color = SpatialPalette.TextMuted,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
        )
        Text(
            text = "[${SpatialPalette.tagFor(entry.level)}]",
            color = levelColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
        )
        Text(
            text = entry.message,
            color = if (entry.level == com.spatialagents.app.backend.LogLevel.ERROR) {
                SpatialPalette.StatusError
            } else {
                SpatialPalette.TextPrimary
            },
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f),
        )
    }
}
