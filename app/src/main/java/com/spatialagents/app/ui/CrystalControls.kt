package com.spatialagents.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.geometry.DpOffset3D
import com.pico.spatial.ui.foundation.geometry.NormalizedPoint3D
import com.pico.spatial.ui.foundation.hover.SpatialHoverEffectGroup
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.hover.spatialHoverEffectGroup
import com.pico.spatial.ui.foundation.hover.tween
import com.pico.spatial.ui.foundation.window.Augment
import com.pico.spatial.ui.foundation.window.AugmentContentAlignment
import com.pico.spatial.ui.foundation.window.WindowSizeBehaviors

/**
 * Native PICO OS 6.3 Cloud Crystal eye-focus-only button (matches system Settings & gliff-space):
 * - At rest: ONLY crisp text (and optional status/role dot) directly on the translucent glass —
 *   no permanent box, border, or solid pill fill.
 * - Active toggles are signaled via PICO interaction blue (`#2563EB`) text.
 * - ONLY when eye-focused / hovered does the compositor reveal a frosted-white Cloud Crystal
 *   capsule (`Color(0xEBFFFFFF)`, `18.dp` radius) via [SpatialHoverEffectGroup] + [spatialHoverEffect].
 */
@Composable
fun CrystalEyeButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
    contentColor: Color? = null,
    leadingDotColor: Color? = null,
    fontSize: TextUnit = 12.sp,
    fontFamily: FontFamily = FontFamily.Default,
    height: Dp = 34.dp,
    horizontalPadding: Dp = 12.dp,
    cornerRadius: Dp = 18.dp,
    fillWidth: Boolean = false,
    hoverKey: Any = label,
    interactionSource: MutableInteractionSource? = null,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val hoverGroup = remember(hoverKey) { SpatialHoverEffectGroup.obtain() }
    val resolvedColor = when {
        !enabled -> SpatialPalette.TextMuted
        contentColor != null -> contentColor
        active -> SpatialPalette.Accent
        else -> SpatialPalette.TextPrimary
    }
    val clickMod = if (interactionSource != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
    } else {
        Modifier.clickable(enabled = enabled, onClick = onClick)
    }

    Box(
        modifier = modifier
            .height(height)
            .then(if (fillWidth) Modifier else Modifier.width(IntrinsicSize.Max))
            .clip(shape)
            .spatialHoverEffectGroup(hoverGroup.behavior(SpatialHoverEffectGroup.Behavior.Trigger))
            .then(clickMod),
        contentAlignment = Alignment.Center,
    ) {
        // Frosted-white Cloud Crystal capsule revealed ONLY on eye gaze / hover in the compositor
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(shape)
                .spatialHoverEffectGroup(hoverGroup.behavior(SpatialHoverEffectGroup.Behavior.TriggerAndResponder))
                .spatialHoverEffect { ctx ->
                    animation(tween(durationMillis = 120)) {
                        alpha(if (ctx.isActive && enabled) 1f else 0f)
                    }
                }
                .background(SpatialPalette.HoverCapsuleBg)
        )
        Row(
            modifier = Modifier.padding(horizontal = horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (leadingDotColor != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(leadingDotColor)
                )
            }
            BasicText(
                text = label,
                style = TextStyle(
                    color = resolvedColor,
                    fontSize = fontSize,
                    fontFamily = fontFamily,
                    fontWeight = if (active || contentColor != null) FontWeight.SemiBold else FontWeight.Medium,
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Circular `×` close trigger that stays invisible until eye-focused, matching gliff-space.
 */
@Composable
fun CrystalEyeCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hoverKey: Any = "close",
) {
    val hoverGroup = remember(hoverKey) { SpatialHoverEffectGroup.obtain() }
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .spatialHoverEffectGroup(hoverGroup.behavior(SpatialHoverEffectGroup.Behavior.Trigger))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(CircleShape)
                .spatialHoverEffectGroup(hoverGroup.behavior(SpatialHoverEffectGroup.Behavior.TriggerAndResponder))
                .spatialHoverEffect { ctx ->
                    animation(tween(durationMillis = 100)) {
                        alpha(if (ctx.isActive) 1f else 0f)
                    }
                }
                .background(SpatialPalette.HoverCloseBg)
        )
        BasicText(
            text = "×",
            style = TextStyle(
                color = SpatialPalette.TextSecondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            ),
        )
    }
}

/**
 * Eye-focus-only Cloud Crystal container for list rows (Workspaces, Roles, Orbit Slots, Bot Picker):
 * - Unselected at rest: completely transparent (no permanent box or border).
 * - Selected (e.g. active workspace in sidebar, matching PICO Settings): crisp frosted-white capsule.
 * - Eye-focused / hovered: smoothly reveals `Color(0xEBFFFFFF)` frosted-white capsule in 120ms.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CrystalEyeItemContainer(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = 18.dp,
    showSelectedCapsule: Boolean = false,
    hoverKey: Any = Unit,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val hoverGroup = remember(hoverKey) { SpatialHoverEffectGroup.obtain() }
    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(
            enabled = enabled,
            onClick = onClick,
            onLongClick = onLongClick,
        )
    } else {
        Modifier.clickable(enabled = enabled, onClick = onClick)
    }
    Box(
        modifier = modifier
            .clip(shape)
            .then(
                if (selected && showSelectedCapsule) {
                    Modifier.background(SpatialPalette.HoverCapsuleBg)
                } else {
                    Modifier
                }
            )
            .spatialHoverEffectGroup(hoverGroup.behavior(SpatialHoverEffectGroup.Behavior.Trigger))
            .then(clickModifier),
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(shape)
                .spatialHoverEffectGroup(hoverGroup.behavior(SpatialHoverEffectGroup.Behavior.TriggerAndResponder))
                .spatialHoverEffect { ctx ->
                    animation(tween(durationMillis = 120)) {
                        alpha(if (ctx.isActive && enabled) 1f else 0f)
                    }
                }
                .background(SpatialPalette.HoverCapsuleBg)
        )
        content()
    }
}

@Composable
fun CrystalBarDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(horizontal = 3.dp)
            .width(1.dp)
            .height(18.dp)
            .background(SpatialPalette.DividerColor)
    )
}

/**
 * Eye-focus-only `中文 / EN` language toggle button matching native PICO OS 6.3 Cloud Crystal rules:
 * - Zero permanent button box or border at rest.
 * - Active language rendered in crisp PICO blue (`SpatialPalette.Accent`, `FontWeight.Bold`);
 *   inactive language and `/` divider rendered in muted ink (`SpatialPalette.TextMuted`).
 * - Reveals frosted-white Cloud Crystal capsule (`Color(0xEBFFFFFF)`, `RoundedCornerShape(18.dp)`)
 *   ONLY when eye-focused / hovered via compositor-level `SpatialHoverEffectGroup` + `spatialHoverEffect`.
 */
@Composable
fun CrystalLanguageToggleButton(
    language: AppLanguage,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 32.dp,
) {
    val shape = RoundedCornerShape(18.dp)
    val hoverGroup = remember { SpatialHoverEffectGroup.obtain() }
    val isEnglish = language == AppLanguage.ENGLISH
    val isChinese = language == AppLanguage.CHINESE

    Box(
        modifier = modifier
            .height(height)
            .width(IntrinsicSize.Max)
            .clip(shape)
            .spatialHoverEffectGroup(hoverGroup.behavior(SpatialHoverEffectGroup.Behavior.Trigger))
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(shape)
                .spatialHoverEffectGroup(hoverGroup.behavior(SpatialHoverEffectGroup.Behavior.TriggerAndResponder))
                .spatialHoverEffect { ctx ->
                    animation(tween(durationMillis = 120)) {
                        alpha(if (ctx.isActive) 1f else 0f)
                    }
                }
                .background(SpatialPalette.HoverCapsuleBg)
        )
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BasicText(
                text = "中文",
                style = TextStyle(
                    color = if (isChinese) SpatialPalette.Accent else SpatialPalette.TextMuted,
                    fontSize = 12.sp,
                    fontWeight = if (isChinese) FontWeight.Bold else FontWeight.Medium,
                ),
                maxLines = 1,
                softWrap = false,
            )
            BasicText(
                text = "/",
                style = TextStyle(
                    color = SpatialPalette.TextMuted,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Normal,
                ),
                maxLines = 1,
                softWrap = false,
            )
            BasicText(
                text = "EN",
                style = TextStyle(
                    color = if (isEnglish) SpatialPalette.Accent else SpatialPalette.TextMuted,
                    fontSize = 12.sp,
                    fontWeight = if (isEnglish) FontWeight.Bold else FontWeight.Medium,
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * Floating PICO OS 6.3 Cloud Crystal bottom control bar anchored strictly outside the bottom edge
 * of the main board (`BottomFront` + `TopCenter` + `24.dp` downward offset), matching gliff-space
 * and native PICO Settings 1:1.
 *
 * Container background stays completely transparent so Augment's native `enableMaterialBackground`
 * refracts cleanly; every button stays text-only until eye-focused.
 */
@Composable
fun HubControlAugment(
    isDemoMode: Boolean,
    connected: Boolean,
    hostLabel: String?,
    botStyleLabel: String,
    quotaDotColor: Color? = null,
    audioMuted: Boolean = false,
    onSelectDemo: () -> Unit,
    onSelectLiveSsh: () -> Unit,
    onHostClick: () -> Unit,
    onBotStyleClick: () -> Unit,
    onQuotaClick: () -> Unit = {},
    onToggleAudioMute: () -> Unit = {},
    contentAlpha: Float = 1f,
    language: AppLanguage = currentAppLanguage(),
    onToggleLanguage: () -> Unit = { AppLanguageController.toggle() },
) {
    Augment(
        anchor = NormalizedPoint3D.BottomFront,
        alignment = AugmentContentAlignment.TopCenter,
        offset = DpOffset3D(0.dp, 24.dp, 16.dp),
        cornerRadius = 32.dp,
        enableMaterialBackground = true,
        focusable = false,
        windowSizeBehaviors = WindowSizeBehaviors.Adaptive,
    ) {
        PicoTheme {
            Row(
                modifier = Modifier
                    .graphicsLayer { alpha = contentAlpha }
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                CrystalEyeButton(
                    label = tr(language, "Demo", "演示"),
                    active = isDemoMode,
                    leadingDotColor = if (isDemoMode) SpatialPalette.StatusRunning else null,
                    onClick = onSelectDemo,
                    hoverKey = "aug_demo",
                )
                CrystalEyeButton(
                    label = tr(language, "Live SSH", "实时 SSH"),
                    active = !isDemoMode,
                    leadingDotColor = if (!isDemoMode) {
                        if (connected) SpatialPalette.StatusRunning else SpatialPalette.StatusApproval
                    } else null,
                    onClick = onSelectLiveSsh,
                    hoverKey = "aug_ssh",
                )

                CrystalBarDivider()

                CrystalEyeButton(
                    label = hostLabel?.let { tr(language, "Host: $it", "主机：$it") }
                        ?: tr(language, "+ SSH Host", "+ SSH 主机"),
                    active = false,
                    onClick = onHostClick,
                    hoverKey = "aug_host",
                )
                CrystalEyeButton(
                    label = tr(language, "Bot: $botStyleLabel", "外观：$botStyleLabel"),
                    active = false,
                    onClick = onBotStyleClick,
                    hoverKey = "aug_bot",
                )
                CrystalEyeButton(
                    label = tr(language, "Quota", "额度"),
                    active = false,
                    leadingDotColor = quotaDotColor,
                    onClick = onQuotaClick,
                    hoverKey = "aug_quota",
                )
                CrystalEyeButton(
                    label = if (audioMuted) tr(language, "Muted", "静音") else tr(language, "3D Sound", "空间音效"),
                    active = !audioMuted,
                    contentColor = if (audioMuted) SpatialPalette.TextMuted else null,
                    onClick = onToggleAudioMute,
                    hoverKey = "aug_audio",
                )

                CrystalBarDivider()

                CrystalLanguageToggleButton(
                    language = language,
                    onToggle = onToggleLanguage,
                )
            }
        }
    }
}
