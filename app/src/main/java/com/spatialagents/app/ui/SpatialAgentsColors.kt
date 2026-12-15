package com.spatialagents.app.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.TextFieldColors
import com.pico.spatial.ui.design.TextFieldDefaults
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.backend.LogLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class UiThemeMode(val label: String) {
    DAY("Day"),
    NIGHT("Night"),
}

@Immutable
data class SpatialColorPalette(
    val isDark: Boolean,
    val panelBg: Color,
    val cardBg: Color,
    val cardBorder: Color,
    val terminalBg: Color,
    val inputBg: Color,
    val scrimBg: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val statusRunning: Color,
    val statusIdle: Color,
    val statusApproval: Color,
    val statusError: Color,
    val approveButtonBg: Color,
    val rejectButtonBg: Color,
    val secondaryButtonBg: Color,
    val primaryButtonBg: Color,
    val podButtonBg: Color,
    val roomModeButtonBg: Color,
    val logInfo: Color,
    val logTool: Color,
    val logStdout: Color,
    val logWarn: Color,
    val logError: Color,
    val logUser: Color,
) {
    fun colorFor(status: AgentStatus): Color = when (status) {
        AgentStatus.RUNNING -> statusRunning
        AgentStatus.IDLE -> statusIdle
        AgentStatus.NEEDS_APPROVAL -> statusApproval
        AgentStatus.ERROR -> statusError
    }

    fun colorFor(level: LogLevel): Color = when (level) {
        LogLevel.INFO -> logInfo
        LogLevel.TOOL -> logTool
        LogLevel.STDOUT -> logStdout
        LogLevel.WARN -> logWarn
        LogLevel.ERROR -> logError
        LogLevel.USER -> logUser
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

val DaySpatialPalette = SpatialColorPalette(
    isDark = false,
    panelBg = Color(0xEAF4F7FC),
    cardBg = Color(0xFFFFFFFF),
    cardBorder = Color(0xFFD5E0EE),
    terminalBg = Color(0xFFEEF3FA),
    inputBg = Color(0xFFFFFFFF),
    scrimBg = Color(0x880F172A),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B),
    accent = Color(0xFF0284C7),
    statusRunning = Color(0xFF059669),
    statusIdle = Color(0xFF64748B),
    statusApproval = Color(0xFFD97706),
    statusError = Color(0xFFDC2626),
    approveButtonBg = Color(0xFF16A34A),
    rejectButtonBg = Color(0xFFDC2626),
    secondaryButtonBg = Color(0xFFE2E8F0),
    primaryButtonBg = Color(0xFF0284C7),
    podButtonBg = Color(0xFF4F46E5),
    roomModeButtonBg = Color(0xFF7C3AED),
    logInfo = Color(0xFF1E293B),
    logTool = Color(0xFF0369A1),
    logStdout = Color(0xFF15803D),
    logWarn = Color(0xFFB45309),
    logError = Color(0xFFDC2626),
    logUser = Color(0xFF7E22CE),
)

val NightSpatialPalette = SpatialColorPalette(
    isDark = true,
    panelBg = Color(0xCC0D131F),
    cardBg = Color(0xFF151E2E),
    cardBorder = Color(0xFF26344B),
    terminalBg = Color(0xFF090E17),
    inputBg = Color(0xFF101827),
    scrimBg = Color(0xB305080F),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFF94A3B8),
    textMuted = Color(0xFF64748B),
    accent = Color(0xFF38BDF8),
    statusRunning = Color(0xFF34D399),
    statusIdle = Color(0xFF94A3B8),
    statusApproval = Color(0xFFFBBF24),
    statusError = Color(0xFFF87171),
    approveButtonBg = Color(0xFF15803D),
    rejectButtonBg = Color(0xFFB91C1C),
    secondaryButtonBg = Color(0xFF243247),
    primaryButtonBg = Color(0xFF0284C7),
    podButtonBg = Color(0xFF4F46E5),
    roomModeButtonBg = Color(0xFF7C3AED),
    logInfo = Color(0xFFCBD5E1),
    logTool = Color(0xFF38BDF8),
    logStdout = Color(0xFF86EFAC),
    logWarn = Color(0xFFFBBF24),
    logError = Color(0xFFF87171),
    logUser = Color(0xFFC084FC),
)

fun paletteForMode(mode: UiThemeMode): SpatialColorPalette = when (mode) {
    UiThemeMode.DAY -> DaySpatialPalette
    UiThemeMode.NIGHT -> NightSpatialPalette
}

/**
 * Process-wide Day / Night theme controller shared across all Spatial [WindowContainer]s
 * and MR Stages, persisted on-device in SharedPreferences.
 */
object UiThemeController {
    private const val PREFS_NAME = "spatial_agents_ui_theme"
    private const val KEY_MODE = "ui_theme_mode"

    private val _mode = MutableStateFlow(UiThemeMode.DAY)
    val mode: StateFlow<UiThemeMode> = _mode.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val saved = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MODE, UiThemeMode.DAY.name)
        _mode.value = runCatching { UiThemeMode.valueOf(saved ?: UiThemeMode.DAY.name) }
            .getOrDefault(UiThemeMode.DAY)
    }

    fun setMode(mode: UiThemeMode) {
        _mode.value = mode
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_MODE, mode.name)
            ?.apply()
    }

    fun toggle(): UiThemeMode {
        val next = if (_mode.value == UiThemeMode.DAY) UiThemeMode.NIGHT else UiThemeMode.DAY
        setMode(next)
        return next
    }
}

val LocalSpatialPalette = staticCompositionLocalOf { DaySpatialPalette }

/**
 * Convenience accessor matching the existing `SpatialPalette.*` call sites while dynamically
 * resolving to either [DaySpatialPalette] or [NightSpatialPalette] inside Compose.
 */
object SpatialPalette {
    val current: SpatialColorPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalSpatialPalette.current

    val PanelBg: Color @Composable @ReadOnlyComposable get() = current.panelBg
    val CardBg: Color @Composable @ReadOnlyComposable get() = current.cardBg
    val CardBorder: Color @Composable @ReadOnlyComposable get() = current.cardBorder
    val TerminalBg: Color @Composable @ReadOnlyComposable get() = current.terminalBg
    val InputBg: Color @Composable @ReadOnlyComposable get() = current.inputBg
    val ScrimBg: Color @Composable @ReadOnlyComposable get() = current.scrimBg
    val TextPrimary: Color @Composable @ReadOnlyComposable get() = current.textPrimary
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = current.textSecondary
    val TextMuted: Color @Composable @ReadOnlyComposable get() = current.textMuted
    val Accent: Color @Composable @ReadOnlyComposable get() = current.accent

    val StatusRunning: Color @Composable @ReadOnlyComposable get() = current.statusRunning
    val StatusIdle: Color @Composable @ReadOnlyComposable get() = current.statusIdle
    val StatusApproval: Color @Composable @ReadOnlyComposable get() = current.statusApproval
    val StatusError: Color @Composable @ReadOnlyComposable get() = current.statusError

    val ApproveButtonBg: Color @Composable @ReadOnlyComposable get() = current.approveButtonBg
    val RejectButtonBg: Color @Composable @ReadOnlyComposable get() = current.rejectButtonBg
    val SecondaryButtonBg: Color @Composable @ReadOnlyComposable get() = current.secondaryButtonBg
    val PrimaryButtonBg: Color @Composable @ReadOnlyComposable get() = current.primaryButtonBg
    val PodButtonBg: Color @Composable @ReadOnlyComposable get() = current.podButtonBg
    val RoomModeButtonBg: Color @Composable @ReadOnlyComposable get() = current.roomModeButtonBg

    @Composable
    @ReadOnlyComposable
    fun colorFor(status: AgentStatus): Color = current.colorFor(status)

    @Composable
    @ReadOnlyComposable
    fun colorFor(level: LogLevel): Color = current.colorFor(level)

    fun tagFor(level: LogLevel): String = DaySpatialPalette.tagFor(level)

    @Composable
    fun textFieldColors(): TextFieldColors {
        val p = current
        return TextFieldDefaults.textFieldColors(
            textColor = p.textPrimary,
            backgroundColor = p.inputBg,
            focusedColor = p.accent,
            placeholderColor = p.textMuted,
            errorColor = p.statusError,
        )
    }
}

@Composable
fun SpatialAgentsTheme(
    content: @Composable () -> Unit,
) {
    val themeMode by UiThemeController.mode.collectAsState()
    val palette = paletteForMode(themeMode)
    CompositionLocalProvider(LocalSpatialPalette provides palette) {
        PicoTheme {
            content()
        }
    }
}
