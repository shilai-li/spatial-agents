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
import com.pico.spatial.ui.design.vibrantColorScheme
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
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
    /** Floating panel background for 3D attachments / overlays without window-level glass. */
    val panelBg: Color,
    val cardBg: Color,
    val subCardBg: Color,
    val stageBg: Color,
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

/**
 * Official PICO OS 6.3 Cloud Crystal Light Glass palette:
 * Transparent root so the system `materialbackground=1` optical frosted glass shines through,
 * paired with luminous translucent glass surfaces and crisp specular hairline edges.
 */
val DaySpatialPalette = SpatialColorPalette(
    isDark = false,
    windowOverlayBg = Color.Transparent,
    panelBg = Color(0xCCF2F6FC),
    cardBg = Color(0x52FFFFFF),
    subCardBg = Color(0x3DFFFFFF),
    stageBg = Color(0x2EF5F9FF),
    cardBorder = Color(0x88FFFFFF),
    terminalBg = Color(0x66EEF3FA),
    inputBg = Color(0x75FFFFFF),
    scrimBg = Color(0x660F172A),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF334155),
    textMuted = Color(0xFF64748B),
    accent = Color(0xFF0A7AFF),
    statusRunning = Color(0xFF059669),
    statusIdle = Color(0xFF64748B),
    statusApproval = Color(0xFFD97706),
    statusError = Color(0xFFDC2626),
    approveButtonBg = Color(0xFF16A34A),
    rejectButtonBg = Color(0xFFE53935),
    secondaryButtonBg = Color(0x6BFFFFFF),
    primaryButtonBg = Color(0xFF0A7AFF),
    podButtonBg = Color(0xFF0A7AFF),
    roomModeButtonBg = Color(0xFF0A7AFF),
    logInfo = Color(0xFF1E293B),
    logTool = Color(0xFF0369A1),
    logStdout = Color(0xFF15803D),
    logWarn = Color(0xFFB45309),
    logError = Color(0xFFDC2626),
    logUser = Color(0xFF7E22CE),
)

/**
 * Cloud Crystal Dark Obsidian Glass palette for low-light spatial environments.
 */
val NightSpatialPalette = SpatialColorPalette(
    isDark = true,
    windowOverlayBg = Color(0x8A0A101D),
    panelBg = Color(0xB80C1322),
    cardBg = Color(0x4D172236),
    subCardBg = Color(0x3D111A2B),
    stageBg = Color(0x3A080E1C),
    cardBorder = Color(0x2EFFFFFF),
    terminalBg = Color(0x99070B14),
    inputBg = Color(0x5C141E30),
    scrimBg = Color(0xA605080F),
    textPrimary = Color(0xFFF8FAFC),
    textSecondary = Color(0xFFCBD5E1),
    textMuted = Color(0xFF94A3B8),
    accent = Color(0xFF38BDF8),
    statusRunning = Color(0xFF34D399),
    statusIdle = Color(0xFF94A3B8),
    statusApproval = Color(0xFFFBBF24),
    statusError = Color(0xFFF87171),
    approveButtonBg = Color(0xFF16A34A),
    rejectButtonBg = Color(0xFFDC2626),
    secondaryButtonBg = Color(0x2EFFFFFF),
    primaryButtonBg = Color(0xFF2B8CFF),
    podButtonBg = Color(0xFF2B8CFF),
    roomModeButtonBg = Color(0xFF2B8CFF),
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
 * Official PICO OS 6.3 Cloud Crystal Button Role factory:
 * 1. [primary] — Prominent default CTA (use at most 1-2 per operation area)
 * 2. [auxiliary] — Translucent Cloud Crystal frosted glass pill for secondary actions
 * 3. [positive] — Accessible / Start / Approve action (PICO semantic Passable green)
 * 4. [danger] — Destructive / Reject action (PICO semantic Error red)
 * 5. [borderless] — Plain transparent button for infrequent actions (Clear, Close)
 * 6. [tinted] — Translucent accent-washed crystal pill for active toggles/tags
 */
object CrystalButtons {
    @Composable
    fun primary(): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = if (SpatialPalette.current.isDark) {
            SpatialPalette.PrimaryButtonBg
        } else {
            PicoTheme.colorScheme.fillPrimary
        },
        contentColor = Color.White,
    )

    @Composable
    fun auxiliary(): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = SpatialPalette.SecondaryButtonBg,
        contentColor = SpatialPalette.TextPrimary,
    )

    @Composable
    fun tinted(accent: Color): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = accent.copy(alpha = if (SpatialPalette.current.isDark) 0.24f else 0.16f),
        contentColor = accent,
    )

    @Composable
    fun positive(): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = SpatialPalette.ApproveButtonBg,
        contentColor = Color.White,
    )

    @Composable
    fun danger(): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = SpatialPalette.RejectButtonBg,
        contentColor = Color.White,
    )

    @Composable
    fun borderless(): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = Color.Transparent,
        contentColor = SpatialPalette.TextSecondary,
    )
}

/**
 * Applies a PICO Cloud Crystal translucent card surface with specular 1 dp rim and optional
 * native [spatialHoverEffect] highlight.
 */
@Composable
fun Modifier.crystalSurface(
    cornerRadius: Dp = 18.dp,
    fill: Color = SpatialPalette.CardBg,
    borderColor: Color = SpatialPalette.CardBorder,
    borderWidth: Dp = 1.dp,
    hoverable: Boolean = false,
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    val base = this
        .clip(shape)
        .background(fill)
        .border(borderWidth, borderColor, shape)
    return if (hoverable) base.spatialHoverEffect() else base
}

/**
 * Convenience accessor resolving to either Cloud Crystal Day or Dark Glass Night inside Compose.
 */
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
        PicoTheme(colorScheme = vibrantColorScheme()) {
            content()
        }
    }
}
