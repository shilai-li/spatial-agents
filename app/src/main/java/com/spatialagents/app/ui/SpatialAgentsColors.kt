package com.spatialagents.app.ui

import androidx.compose.ui.graphics.Color
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.LogLevel

object SpatialPalette {
    val PanelBg = Color(0xCC0D131F)
    val CardBg = Color(0xFF151E2E)
    val CardBorder = Color(0xFF26344B)
    val TerminalBg = Color(0xFF090E17)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
    val Accent = Color(0xFF38BDF8)

    val StatusRunning = Color(0xFF34D399)
    val StatusIdle = Color(0xFF94A3B8)
    val StatusApproval = Color(0xFFFBBF24)
    val StatusError = Color(0xFFF87171)

    val ApproveButtonBg = Color(0xFF15803D)
    val RejectButtonBg = Color(0xFFB91C1C)
    val SecondaryButtonBg = Color(0xFF243247)
    val PrimaryButtonBg = Color(0xFF0284C7)

    fun colorFor(status: AgentStatus): Color = when (status) {
        AgentStatus.RUNNING -> StatusRunning
        AgentStatus.IDLE -> StatusIdle
        AgentStatus.NEEDS_APPROVAL -> StatusApproval
        AgentStatus.ERROR -> StatusError
    }

    fun colorFor(level: LogLevel): Color = when (level) {
        LogLevel.INFO -> Color(0xFFCBD5E1)
        LogLevel.TOOL -> Color(0xFF38BDF8)
        LogLevel.STDOUT -> Color(0xFF86EFAC)
        LogLevel.WARN -> Color(0xFFFBBF24)
        LogLevel.ERROR -> Color(0xFFF87171)
        LogLevel.USER -> Color(0xFFC084FC)
    }

    fun tagFor(level: LogLevel): String = when (level) {
        LogLevel.INFO -> "INFO"
        LogLevel.TOOL -> "TOOL"
        LogLevel.STDOUT -> "OUT "
        LogLevel.WARN -> "WARN"
        LogLevel.ERROR -> "ERR "
        LogLevel.USER -> "YOU "
    }
}
