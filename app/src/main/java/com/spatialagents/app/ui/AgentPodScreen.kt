package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material
import com.spatialagents.app.backend.AgentBackend
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.spatial.AgentPod3D
import com.spatialagents.app.spatial.AgentPod3DHandle
import com.spatialagents.app.spatial.BotStyleCatalog
import com.spatialagents.app.spatial.BotStyleController
import com.spatialagents.app.spatial.PodInspectorGazeState
import com.spatialagents.app.spatial.SpatialAlertTracker
import com.spatialagents.app.spatial.SpatialAudioAlerts
import kotlinx.coroutines.delay

private const val POD_NAMEPLATE_ATTACHMENT_ID = "agent_pod_nameplate"
private const val POD_INSPECTOR_ATTACHMENT_ID = "agent_pod_inspector"
private const val GAZE_TICK_MS = 100L

/**
 * Shared Space 3D Volumetric WindowContainer (`agent_pod`) showing the Blender `.glb` 3D
 * Cute Dot [AgentPod3D] with live status-colored glow, directional 3D Spatial Audio alerts,
 * and two attached child panels that move together with the bot:
 *
 * 1. Compact floating nameplate above the bot (`agent_pod_nameplate`)
 * 2. Follow-along Inspector window beside the bot (`agent_pod_inspector`):
 *    - Opens automatically when eye-tracking focuses on the **Inspect** trigger (or on tap/pinch)
 *    - Moves with the 3D bot wherever you drag/place it in Shared Space
 *    - Auto-hides when you look away for a few seconds (paused while watching, typing, or pinned)
 */
@Composable
fun AgentPodScreen(
    backend: AgentBackend,
    agentId: String,
    onClosePod: () -> Unit,
) {
    val lang = currentAppLanguage()
    val context = LocalContext.current
    val agents by backend.agents.collectAsState()
    val selectedBotStyle by BotStyleController.style.collectAsState()
    val agent = remember(agents, agentId) {
        agents.firstOrNull { it.id == agentId } ?: agents.firstOrNull()
    }
    val resolvedId = agent?.id ?: agentId
    val status = agent?.status ?: AgentStatus.IDLE
    val desiredAssetPath = remember(selectedBotStyle, resolvedId, agent?.name, agent?.role) {
        BotStyleCatalog.resolveAssetPath(
            selectedStyle = selectedBotStyle,
            agentId = resolvedId,
            agentName = agent?.name,
            agentRole = agent?.role,
        )
    }

    var podAnchorRoot by remember { mutableStateOf<Entity?>(null) }
    var podHandle by remember { mutableStateOf<AgentPod3DHandle?>(null) }
    var loadedAssetPath by remember { mutableStateOf<String?>(null) }
    var inspectorEntity by remember { mutableStateOf<Entity?>(null) }
    var audioMuted by remember { mutableStateOf(false) }
    var lifeClockSec by remember { mutableFloatStateOf(0f) }

    // Bring the popped-out 3D Volumetric bot to life (~30 FPS eye saccades, blinking & breathing)
    LaunchedEffect(resolvedId) {
        while (true) {
            delay(33L)
            lifeClockSec += 0.033f
        }
    }

    // Eye-tracking / pointer hover signals for gaze-to-open and auto-hide
    val inspectInteraction = remember { MutableInteractionSource() }
    val inspectHoveredByInteraction by inspectInteraction.collectIsHoveredAsState()
    var inspectHoveredByPointer by remember { mutableStateOf(false) }
    var nameplateHovered by remember { mutableStateOf(false) }
    var inspectorHovered by remember { mutableStateOf(false) }
    var promptFocused by remember { mutableStateOf(false) }

    var gazeState by remember { mutableStateOf(PodInspectorGazeState()) }

    val alertTracker = remember(resolvedId) {
        SpatialAlertTracker(alertOnInitialState = true)
    }

    LaunchedEffect(audioMuted) {
        alertTracker.muted = audioMuted
    }

    // Feed live eye-tracking / pointer hover signals into the gaze state machine
    LaunchedEffect(
        inspectHoveredByInteraction,
        inspectHoveredByPointer,
        nameplateHovered,
        inspectorHovered,
        promptFocused,
    ) {
        gazeState = gazeState.withGazeSignals(
            gazingInspect = inspectHoveredByInteraction || inspectHoveredByPointer,
            gazingNameplate = nameplateHovered,
            gazingInspector = inspectorHovered,
            promptFocused = promptFocused,
        )
    }

    // Periodic timer driving gaze-to-open dwell (450ms) and auto-hide countdown (6s)
    LaunchedEffect(gazeState.isOpen, gazeState.isGazingInspect, gazeState.isWatching, gazeState.isPinnedOpen) {
        val needsTick = (!gazeState.isOpen && gazeState.isGazingInspect) ||
            (gazeState.isOpen && !gazeState.isWatching && !gazeState.isPinnedOpen)
        if (!needsTick) return@LaunchedEffect
        while (true) {
            delay(GAZE_TICK_MS)
            gazeState = gazeState.tick(GAZE_TICK_MS)
        }
    }

    // Toggle the attached 3D Inspector entity visibility cleanly (so hidden panel doesn't block rays)
    LaunchedEffect(inspectorEntity, gazeState.isOpen) {
        inspectorEntity?.enabled = gazeState.isOpen
    }

    // Play a directional 3D spatial alert from the pod when it enters NEEDS_APPROVAL or ERROR.
    LaunchedEffect(podAnchorRoot, resolvedId, status) {
        val anchor = podAnchorRoot ?: return@LaunchedEffect
        val cue = alertTracker.onAgentStatus(resolvedId, status)
        if (cue != null) {
            SpatialAudioAlerts.playAlertOnEntity(anchor, cue)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val currentLifeSec = lifeClockSec
        SpatialView(
            modifier = Modifier.fillMaxSize(),
            update = { _, _ ->
                val anchor = podAnchorRoot
                if (anchor != null && loadedAssetPath != desiredAssetPath) {
                    podHandle?.root?.let { old ->
                        old.removeFromParent()
                        old.destroy(true)
                    }
                    val fresh = AgentPod3D.createPod(
                        context = context,
                        initialStatus = status,
                        scale = 1.0f,
                        assetPath = desiredAssetPath,
                    )
                    anchor.addChild(fresh.root)
                    podHandle = fresh
                    loadedAssetPath = desiredAssetPath
                }
                podHandle?.updateStatus(status)
                podHandle?.animateLife(
                    timeSec = currentLifeSec,
                    status = status,
                    phaseOffset = (resolvedId.hashCode() and 0xFF) * 0.05f,
                )
                inspectorEntity?.enabled = gazeState.isOpen
            },
            attachments = {
                // 1. Floating Nameplate directly above the Cute Dot (1:1 system typography scale)
                AttachmentPanel(
                    id = POD_NAMEPLATE_ATTACHMENT_ID,
                    size = IntSize(840, 260),
                    alignment = AttachmentPanelComponent.Alignment.CENTER,
                ) {
                    val accent = SpatialPalette.colorFor(status)
                    val nameplateInteraction = remember { MutableInteractionSource() }
                    val isNameplateHovered by nameplateInteraction.collectIsHoveredAsState()
                    LaunchedEffect(isNameplateHovered) {
                        nameplateHovered = isNameplateHovered
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(22.dp))
                            .backgroundMaterial(enable = true, style = Material.Regular)
                            .background(SpatialPalette.WindowOverlayBg)
                            .border(1.2.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(22.dp))
                            .hoverable(nameplateInteraction)
                            .trackPointerHover { nameplateHovered = it }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = agent?.name ?: agentId.ifBlank { tr(lang, "Agent Pod", "代理舱") },
                                color = SpatialPalette.TextPrimary,
                                style = PicoTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            StatusBadge(status = status)
                        }

                        Text(
                            text = agent?.currentTask ?: tr(lang, "Waiting for status…", "等待状态更新…"),
                            color = SpatialPalette.TextSecondary,
                            style = PicoTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val inspectLabel = when {
                                gazeState.isOpen -> tr(lang, "Hide Inspector", "隐藏终端")
                                gazeState.isGazingInspect -> tr(lang, "Opening…", "正在打开…")
                                else -> tr(lang, "Inspect", "查看详情")
                            }
                            CrystalEyeButton(
                                label = inspectLabel,
                                active = gazeState.isOpen || gazeState.isGazingInspect,
                                onClick = {
                                    gazeState = if (gazeState.isOpen) {
                                        gazeState.closeManually()
                                    } else {
                                        gazeState.openManually()
                                    }
                                },
                                modifier = Modifier.trackPointerHover { inspectHoveredByPointer = it },
                                interactionSource = inspectInteraction,
                                fontSize = 14.sp,
                                height = 38.dp,
                                hoverKey = "pod_inspect_$resolvedId",
                            )
                            CrystalBarDivider()
                            CrystalEyeButton(
                                label = if (audioMuted) tr(lang, "Muted", "已静音") else tr(lang, "Audio On", "音频开"),
                                active = !audioMuted,
                                contentColor = if (audioMuted) SpatialPalette.TextMuted else SpatialPalette.Accent,
                                onClick = { audioMuted = !audioMuted },
                                fontSize = 14.sp,
                                height = 38.dp,
                                hoverKey = "pod_audio_$resolvedId",
                            )
                            CrystalBarDivider()
                            CrystalEyeButton(
                                label = tr(lang, "Close", "关闭"),
                                contentColor = SpatialPalette.TextSecondary,
                                onClick = onClosePod,
                                fontSize = 14.sp,
                                height = 38.dp,
                                hoverKey = "pod_close_$resolvedId",
                            )
                        }
                    }
                }

                // 2. Follow-along Inspector Window attached to the Cute Dot's right side
                AttachmentPanel(
                    id = POD_INSPECTOR_ATTACHMENT_ID,
                    size = IntSize(1280, 960),
                    alignment = AttachmentPanelComponent.Alignment.CENTER,
                ) {
                    val inspectorInteraction = remember { MutableInteractionSource() }
                    val isInspectorHovered by inspectorInteraction.collectIsHoveredAsState()
                    LaunchedEffect(isInspectorHovered) {
                        inspectorHovered = isInspectorHovered
                    }

                    val hintText = when {
                        gazeState.isPinnedOpen -> tr(lang, "Pinned open", "已固定显示")
                        gazeState.remainingAutoHideSeconds != null -> tr(
                            lang,
                            "Auto-hide ${gazeState.remainingAutoHideSeconds}s",
                            "${gazeState.remainingAutoHideSeconds}秒后自动隐藏",
                        )
                        gazeState.isWatching -> tr(lang, "Gaze active", "眼动聚焦中")
                        else -> null
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(24.dp))
                            .backgroundMaterial(enable = true, style = Material.Thick)
                            .border(
                                1.2.dp,
                                SpatialPalette.CardBorder,
                                RoundedCornerShape(24.dp),
                            )
                            .hoverable(inspectorInteraction)
                            .trackPointerHover { inspectorHovered = it },
                    ) {
                        AgentDetailScreen(
                            backend = backend,
                            agentId = resolvedId,
                            onCloseWindow = { gazeState = gazeState.closeManually() },
                            modifier = Modifier.fillMaxSize(),
                            headerStatusHint = hintText,
                            isPinnedOpen = gazeState.isPinnedOpen,
                            onTogglePinOpen = { gazeState = gazeState.togglePinned() },
                            onPromptFocusChanged = { promptFocused = it },
                            useWindowGlass = true,
                        )
                        if (gazeState.isOpen && !gazeState.isWatching && !gazeState.isPinnedOpen) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 22.dp, vertical = 2.dp)
                                    .height(2.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(SpatialPalette.DividerColor),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(gazeState.autoHideRemainingFraction)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(SpatialPalette.Accent.copy(alpha = 0.85f)),
                                )
                            }
                        }
                    }
                }
            },
        ) { content, attachments ->
            // Position the 3D bot near the right side of the Volumetric container so when the pod
            // opens on the LEFT of the main board (`Placement.left`), the bot appears right beside
            // the board's left edge, and its follow-along Inspector expands safely to the LEFT.
            val anchor = Entity().apply {
                setName("agent_pod_anchor")
                components.set(
                    TransformComponent(
                        Vector3(0.34f, 0f, 0f),
                        EulerAngles(0f, 0f, 0f),
                        Vector3(1f, 1f, 1f),
                    )
                )
            }
            AgentPod3D.attachStudioLights(anchor)
            SpatialAudioAlerts.attachSpatialAudio(anchor)
            content.addEntity(anchor)
            podAnchorRoot = anchor

            val handle = AgentPod3D.createPod(
                context = context,
                initialStatus = status,
                scale = 1.0f,
                assetPath = desiredAssetPath,
            )
            anchor.addChild(handle.root)
            podHandle = handle
            loadedAssetPath = desiredAssetPath

            // Attach floating nameplate directly above the bot at native 1:1 system scale
            attachments.entity(POD_NAMEPLATE_ATTACHMENT_ID)?.let { panelEntity ->
                panelEntity.components.set(
                    TransformComponent(
                        Vector3(0f, 0.195f, 0f),
                        EulerAngles(0f, 0f, 0f),
                        Vector3(1.0f, 1.0f, 1.0f),
                    )
                )
                anchor.addChild(panelEntity)
            }

            // Attach Inspector window to the LEFT of the bot so it follows the bot everywhere
            // without overlapping the main board on the right!
            attachments.entity(POD_INSPECTOR_ATTACHMENT_ID)?.let { panelEntity ->
                panelEntity.components.set(
                    TransformComponent(
                        Vector3(-0.54f, 0.02f, 0.02f),
                        EulerAngles(0f, 8f, 0f),
                        Vector3(1.12f, 1.12f, 1.12f),
                    )
                )
                panelEntity.enabled = gazeState.isOpen
                anchor.addChild(panelEntity)
                inspectorEntity = panelEntity
            }
        }
    }
}

private fun Modifier.trackPointerHover(onHoverChanged: (Boolean) -> Unit): Modifier =
    pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                when (event.type) {
                    PointerEventType.Enter, PointerEventType.Move -> onHoverChanged(true)
                    PointerEventType.Exit -> onHoverChanged(false)
                    else -> Unit
                }
            }
        }
    }
