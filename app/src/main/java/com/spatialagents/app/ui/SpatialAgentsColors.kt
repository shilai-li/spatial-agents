package com.spatialagents.app.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.ButtonColors
import com.pico.spatial.ui.design.ButtonDefaults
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
    /** Root overlay inside a WindowContainer with `materialbackground=1` (Transparent lets native Cloud Crystal shine through). */
    val windowOverlayBg: Color,
    /** Floating panel background for modal dialogs / 3D attachments. */
    val panelBg: Color,
    val cardBg: Color,
    val subCardBg: Color,
    val stageBg: Color,
    val cardBorder: Color,
    val dividerColor: Color,
    val hoverCapsuleBg: Color,
    val hoverCloseBg: Color,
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

/**
 * Native PICO OS 6.3 Cloud Crystal day-theme palette matching system Settings & gliff-space:
 * - Transparent root (`Color.Transparent`) over `materialbackground=1` frosted glass
 * - Crisp dark ink `#1C1E21` primary / `#B31C1E21` secondary
 * - PICO semantic interaction blue `#2563EB` for active states
 * - Frosted-white `#EBFFFFFF` capsule revealed ONLY on eye-gaze hover
 */
val DaySpatialPalette = SpatialColorPalette(
    isDark = false,
    windowOverlayBg = Color.Transparent,
    panelBg = Color(0xE8F3F7FD),
    cardBg = Color(0x6BFFFFFF),
    subCardBg = Color(0x48FFFFFF),
    stageBg = Color(0x3DFFFFFF),
    cardBorder = Color(0x66FFFFFF),
    dividerColor = Color(0x261C1E21),
    hoverCapsuleBg = Color(0xEBFFFFFF),
    hoverCloseBg = Color(0xCCFFFFFF),
    terminalBg = Color(0x8AF4F8FD),
    inputBg = Color(0x99FFFFFF),
    scrimBg = Color(0x4D1C1E21),
    textPrimary = Color(0xFF1C1E21),
    textSecondary = Color(0xB31C1E21),
    textMuted = Color(0x801C1E21),
    accent = Color(0xFF2563EB),
    statusRunning = Color(0xFF16A34A),
    statusIdle = Color(0xFF64748B),
    statusApproval = Color(0xFFB45309),
    statusError = Color(0xFFDC2626),
    approveButtonBg = Color(0xFF16A34A),
    rejectButtonBg = Color(0xFFDC2626),
    secondaryButtonBg = Color(0xEBFFFFFF),
    primaryButtonBg = Color(0xFF2563EB),
    podButtonBg = Color(0xFF3377FF),
    roomModeButtonBg = Color(0xFF2563EB),
    logInfo = Color(0xFF1C1E21),
    logTool = Color(0xFF2563EB),
    logStdout = Color(0xFF15803D),
    logWarn = Color(0xFFB45309),
    logError = Color(0xFFDC2626),
    logUser = Color(0xFF7C3AED),
)

/**
 * Retained for unit-test compatibility; the spatial app always renders in native PICO OS 6.3
 * Cloud Crystal Day Theme.
 */
val NightSpatialPalette = SpatialColorPalette(
    isDark = true,
    windowOverlayBg = Color(0x8A0A101D),
    panelBg = Color(0xB80C1322),
    cardBg = Color(0x4D172236),
    subCardBg = Color(0x3D111A2B),
    stageBg = Color(0x3A080E1C),
    cardBorder = Color(0x2EFFFFFF),
    dividerColor = Color(0x33FFFFFF),
    hoverCapsuleBg = Color(0x38FFFFFF),
    hoverCloseBg = Color(0x2EFFFFFF),
    terminalBg = Color(0x99070B14),
    inputBg = Color(0x5C141E30),
    scrimBg = Color(0xA605080F),
    textPrimary = Color(0xFFF8FAFC),
    textSecondary = Color(0xFFCBD5E1),
    textMuted = Color(0xFF94A3B8),
    accent = Color(0xFF3377FF),
    statusRunning = Color(0xFF34D399),
    statusIdle = Color(0xFF94A3B8),
    statusApproval = Color(0xFFFBBF24),
    statusError = Color(0xFFF87171),
    approveButtonBg = Color(0xFF16A34A),
    rejectButtonBg = Color(0xFFDC2626),
    secondaryButtonBg = Color(0x2EFFFFFF),
    primaryButtonBg = Color(0xFF3377FF),
    podButtonBg = Color(0xFF3377FF),
    roomModeButtonBg = Color(0xFF3377FF),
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
 * Process-wide theme controller. Defaults to Cloud Crystal Day theme to match native PICO Settings.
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
        // Always start in native Cloud Crystal Day theme (matching PICO OS 6.3 Settings)
        _mode.value = UiThemeMode.DAY
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, UiThemeMode.DAY.name)
            .apply()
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
 * Legacy helper retained for compatibility with any remaining PICO [Button] call sites.
 * Prefer [CrystalEyeButton] for all Cloud Crystal eye-focus-only controls.
 */
object CrystalButtons {
    @Composable
    fun primary(): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = SpatialPalette.PrimaryButtonBg,
        contentColor = Color.White,
    )

    @Composable
    fun auxiliary(): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = Color.Transparent,
        contentColor = SpatialPalette.TextPrimary,
    )

    @Composable
    fun tinted(accent: Color): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = Color.Transparent,
        contentColor = accent,
    )

    @Composable
    fun positive(): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = Color.Transparent,
        contentColor = SpatialPalette.ApproveButtonBg,
    )

    @Composable
    fun danger(): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = Color.Transparent,
        contentColor = SpatialPalette.RejectButtonBg,
    )

    @Composable
    fun borderless(): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = Color.Transparent,
        contentColor = SpatialPalette.TextSecondary,
    )
}

/**
 * Soft Cloud Crystal translucent content card surface (matching PICO Settings content cards).
 */
@Composable
fun Modifier.crystalSurface(
    cornerRadius: Dp = 18.dp,
    fill: Color = SpatialPalette.CardBg,
    borderColor: Color = SpatialPalette.CardBorder,
    borderWidth: Dp = 0.75.dp,
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    return this
        .clip(shape)
        .background(fill)
        .border(borderWidth, borderColor, shape)
}

object SpatialPalette {
    val current: SpatialColorPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalSpatialPalette.current

    val WindowOverlayBg: Color @Composable @ReadOnlyComposable get() = current.windowOverlayBg
    val PanelBg: Color @Composable @ReadOnlyComposable get() = current.panelBg
    val CardBg: Color @Composable @ReadOnlyComposable get() = current.cardBg
    val SubCardBg: Color @Composable @ReadOnlyComposable get() = current.subCardBg
    val StageBg: Color @Composable @ReadOnlyComposable get() = current.stageBg
    val CardBorder: Color @Composable @ReadOnlyComposable get() = current.cardBorder
    val DividerColor: Color @Composable @ReadOnlyComposable get() = current.dividerColor
    val HoverCapsuleBg: Color @Composable @ReadOnlyComposable get() = current.hoverCapsuleBg
    val HoverCloseBg: Color @Composable @ReadOnlyComposable get() = current.hoverCloseBg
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
