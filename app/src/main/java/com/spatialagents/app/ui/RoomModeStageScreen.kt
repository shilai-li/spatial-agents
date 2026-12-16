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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Transform
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.plane.PlaneAnchor
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.sense.plane.PlaneTrackingManager
import com.pico.spatial.sense.world.WorldAnchor
import com.pico.spatial.sense.world.WorldTrackingManager
import com.pico.spatial.sense.world.WorldTrackingResult
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.spatialagents.app.backend.AgentBackend
import com.spatialagents.app.backend.AgentSession
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.spatial.AgentPod3D
import com.spatialagents.app.spatial.AgentPod3DHandle
import com.spatialagents.app.spatial.BotStyleCatalog
import com.spatialagents.app.spatial.BotStyleController
import com.spatialagents.app.spatial.DetectedSurfaceInfo
import com.spatialagents.app.spatial.PinSurfaceKind
import com.spatialagents.app.spatial.PinnedAgentAnchor
import com.spatialagents.app.spatial.PinnedAnchorStore
import com.spatialagents.app.spatial.SpatialAlertTracker
import com.spatialagents.app.spatial.SpatialAudioAlerts
import com.spatialagents.app.spatial.SpatialPermissionHelper
import com.spatialagents.app.spatial.SpatialPlacementHelper
import com.spatialagents.app.spatial.Vec3f
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

private const val ROOM_HUD_ATTACHMENT_ID = "room_mode_hud"

/**
 * Full Space MR Room Mode (`Stage` with `StageStyle.Mixed` live passthrough).
 *
 * Uses `PlaneTrackingManager` (`WALL`, `TABLE`, `SCREEN`) and `WorldTrackingManager` persistent
 * `WorldAnchor`s to pin 3D Agent Pods onto physical walls and desks, persisting `agentId <-> UUID`
 * in [PinnedAnchorStore] and re-attaching them automatically on re-entry.
 */
@Composable
fun RoomModeStageScreen(
    backend: AgentBackend,
    anchorStore: PinnedAnchorStore,
    onOpenAgentDetail: (String) -> Unit,
    onExitRoomMode: () -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val agents by backend.agents.collectAsState()
    val selectedBotStyle by BotStyleController.style.collectAsState()
    val hasPermission by SpatialPermissionHelper.granted.collectAsState()

    var sceneContent by remember { mutableStateOf<SpatialViewContent?>(null) }
    var statusBanner by remember { mutableStateOf("Initializing MR Room Mode…") }
    var detectedSurfaces by remember { mutableStateOf<List<DetectedSurfaceInfo>>(emptyList()) }
    var selectedSurfaceUuid by remember { mutableStateOf<String?>(null) }
    var pinnedRecords by remember { mutableStateOf(anchorStore.loadAll()) }
    var audioMuted by remember { mutableStateOf(false) }

    // Map of agentId -> live 3D pod handle currently spawned in the Stage.
    val spawnedPods = remember { mutableStateMapOf<String, AgentPod3DHandle>() }
    val alertTracker = remember { SpatialAlertTracker(alertOnInitialState = false) }

    LaunchedEffect(audioMuted) {
        alertTracker.muted = audioMuted
    }

    fun spawnOrMovePod(agentId: String, status: AgentStatus, transform: Transform) {
        val content = sceneContent ?: return
        val existing = spawnedPods[agentId]
        if (existing != null) {
            existing.root.components.set(TransformComponent(transform))
            existing.updateStatus(status)
            return
        }
        val matchedAgent = agents.firstOrNull { it.id == agentId }
        val assetPath = BotStyleCatalog.resolveAssetPath(
            selectedStyle = selectedBotStyle,
            agentId = agentId,
            agentName = matchedAgent?.name,
            agentRole = matchedAgent?.role,
        )
        val handle = AgentPod3D.createPod(
            context = context,
            initialStatus = status,
            scale = 1.0f,
            assetPath = assetPath,
        )
        handle.root.components.set(TransformComponent(transform))
        SpatialAudioAlerts.attachSpatialAudio(handle.root)
        content.addEntity(handle.root)
        spawnedPods[agentId] = handle
        // Seed initial status in tracker so only subsequent transitions auto-chime.
        alertTracker.onAgentStatus(agentId, status)
    }

    fun removePodEntity(agentId: String) {
        val handle = spawnedPods.remove(agentId) ?: return
        alertTracker.forget(agentId)
        handle.root.stopAllAudio()
        sceneContent?.removeEntity(handle.root)
        handle.root.destroy(true)
    }

    // Request SPATIAL_DATA permission on entry if not yet granted.
    LaunchedEffect(Unit) {
        val grantedNow = SpatialPermissionHelper.refresh(context)
        if (!grantedNow) {
            statusBanner = "SPATIAL_DATA permission required for wall/desk detection. Requesting…"
            SpatialPermissionHelper.requestPermission(context)
        }
    }

    // Start PlaneTrackingManager + restore saved WorldAnchors whenever permission & scene are ready.
    LaunchedEffect(hasPermission, sceneContent) {
        if (!hasPermission) {
            statusBanner = "Spatial data permission denied — tap 'Grant Permission' or pin in fallback space."
            return@LaunchedEffect
        }
        val content = sceneContent ?: return@LaunchedEffect

        // 1. Start plane tracking and load existing planes.
        runCatching {
            PlaneTrackingManager.start()
            val initialPlanes = PlaneTrackingManager.loadAllAnchors()
            val mapped = initialPlanes.mapNotNull { it.toDetectedSurfaceOrNull() }
            detectedSurfaces = mapped
            if (selectedSurfaceUuid == null && mapped.isNotEmpty()) {
                selectedSurfaceUuid = mapped.first().uuid
            }
            statusBanner = if (mapped.isEmpty()) {
                "Scanning room for walls, desks, and screens… (fallback pinning available)"
            } else {
                "Detected ${mapped.size} room surface(s) ready for pinning"
            }
        }.onFailure { err ->
            statusBanner = "Plane tracking unavailable: ${err.message ?: "fallback mode active"}"
        }

        // 2. Restore previously persisted WorldAnchors.
        val saved = anchorStore.loadAll()
        pinnedRecords = saved
        if (saved.isNotEmpty()) {
            val uuids = saved.mapNotNull { runCatching { UUID.fromString(it.anchorUuid) }.getOrNull() }
            if (uuids.isNotEmpty()) {
                runCatching {
                    when (val res = WorldTrackingManager.loadAnchor(uuids.toTypedArray())) {
                        is WorldTrackingResult.Success -> {
                            val anchors = res.data ?: emptyArray()
                            var restoredCount = 0
                            for (anchor in anchors) {
                                val match = saved.firstOrNull {
                                    it.anchorUuid.equals(anchor.anchorUUID.toString(), ignoreCase = true)
                                } ?: continue
                                val agentStatus = agents.firstOrNull { it.id == match.agentId }?.status
                                    ?: AgentStatus.IDLE
                                spawnOrMovePod(match.agentId, agentStatus, anchor.transform)
                                restoredCount++
                            }
                            if (restoredCount > 0) {
                                statusBanner = "Restored $restoredCount pinned agent(s) from room anchors"
                            }
                        }
                        is WorldTrackingResult.Error -> {
                            statusBanner = "Anchor restore note: ${res.errorMessage}"
                        }
                    }
                }
            }
        }

        // 3. Collect live plane updates while in Room Mode.
        runCatching {
            PlaneTrackingManager.anchorUpdates().collect { update ->
                val plane = update.anchor
                val id = plane.anchorUUID.toString()
                when (update.event) {
                    AnchorUpdate.Event.REMOVED -> {
                        detectedSurfaces = detectedSurfaces.filterNot { it.uuid == id }
                    }
                    else -> {
                        val info = plane.toDetectedSurfaceOrNull()
                        if (info != null) {
                            detectedSurfaces = detectedSurfaces.filterNot { it.uuid == id } + info
                            if (selectedSurfaceUuid == null) {
                                selectedSurfaceUuid = info.uuid
                            }
                        }
                    }
                }
            }
        }
    }

    // Stop plane tracking cleanly when leaving the Stage.
    DisposableEffect(Unit) {
        onDispose {
            runCatching { PlaneTrackingManager.stop() }
        }
    }

    // Reactively update spawned 3D pods and fire directional 3D Spatial Audio alerts on
    // transitions into NEEDS_APPROVAL or ERROR.
    LaunchedEffect(agents) {
        for (agent in agents) {
            val handle = spawnedPods[agent.id] ?: continue
            handle.updateStatus(agent.status)
            val cue = alertTracker.onAgentStatus(agent.id, agent.status)
            if (cue != null) {
                SpatialAudioAlerts.playAlertOnEntity(handle.root, cue)
            }
        }
    }

    fun pinAgent(agent: AgentSession) {
        coroutineScope.launch {
            val targetSurface = detectedSurfaces.firstOrNull { it.uuid == selectedSurfaceUuid }
                ?: detectedSurfaces.firstOrNull()

            val targetVec = if (targetSurface != null) {
                SpatialPlacementHelper.computePinPosition(targetSurface)
            } else {
                SpatialPlacementHelper.computeFallbackPosition(pinnedRecords.size)
            }
            val pos = Vector3(targetVec.x, targetVec.y, targetVec.z)
            val rot = EulerAngles(0f, targetSurface?.yawDegrees ?: 0f, 0f)
            val surfaceLabel = targetSurface?.surfaceKind?.displayLabel ?: PinSurfaceKind.FALLBACK.displayLabel

            if (hasPermission) {
                val created = runCatching {
                    WorldTrackingManager.createAnchor(pos, rot, "agent_${agent.id}")
                }.getOrNull()

                when (created) {
                    is WorldTrackingResult.Success -> {
                        val anchor = created.data
                        if (anchor != null) {
                            val record = PinnedAgentAnchor(
                                agentId = agent.id,
                                anchorUuid = anchor.anchorUUID.toString(),
                                surfaceLabel = surfaceLabel,
                            )
                            pinnedRecords = anchorStore.pin(record)
                            spawnOrMovePod(agent.id, agent.status, anchor.transform)
                            statusBanner = "Pinned ${agent.name} to $surfaceLabel (anchor saved)"
                            return@launch
                        }
                    }
                    is WorldTrackingResult.Error -> {
                        statusBanner = "WorldAnchor failed (${created.errorMessage}); placed in local room space"
                    }
                    null -> {
                        statusBanner = "WorldTracking unavailable; placed ${agent.name} in local room space"
                    }
                }
            } else {
                statusBanner = "No SPATIAL_DATA permission; placed ${agent.name} in local room space"
            }

            // Graceful fallback placement in Stage space (works even without permission or scanned planes).
            val fallbackTransform = Transform(pos, rot, Vector3(1f, 1f, 1f))
            spawnOrMovePod(agent.id, agent.status, fallbackTransform)
            val localRecord = PinnedAgentAnchor(
                agentId = agent.id,
                anchorUuid = "local-${agent.id}",
                surfaceLabel = "$surfaceLabel (session)",
            )
            pinnedRecords = anchorStore.pin(localRecord)
        }
    }

    fun unpinAgent(agentId: String) {
        coroutineScope.launch {
            val (removed, remaining) = anchorStore.unpinAgent(agentId)
            pinnedRecords = remaining
            removePodEntity(agentId)
            removed?.anchorUuid?.let { rawUuid ->
                runCatching { UUID.fromString(rawUuid) }.getOrNull()?.let { uuid ->
                    runCatching { WorldTrackingManager.removeAnchor(uuid) }
                }
            }
            statusBanner = "Unpinned agent $agentId"
        }
    }

    fun clearAllPins() {
        coroutineScope.launch {
            val old = anchorStore.clearAll()
            pinnedRecords = emptyList()
            for (record in old) {
                removePodEntity(record.agentId)
                runCatching { UUID.fromString(record.anchorUuid) }.getOrNull()?.let { uuid ->
                    runCatching { WorldTrackingManager.removeAnchor(uuid) }
                }
            }
            for (id in spawnedPods.keys.toList()) {
                removePodEntity(id)
            }
            statusBanner = "Cleared all room pins"
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SpatialView(
            modifier = Modifier.fillMaxSize(),
            update = { _, _ ->
                for (agent in agents) {
                    spawnedPods[agent.id]?.updateStatus(agent.status)
                }
            },
            attachments = {
                AttachmentPanel(
                    id = ROOM_HUD_ATTACHMENT_ID,
                    size = IntSize(1560, 960),
                    alignment = AttachmentPanelComponent.Alignment.CENTER,
                ) {
                    RoomModeHudPanel(
                        hasPermission = hasPermission,
                        audioMuted = audioMuted,
                        statusBanner = statusBanner,
                        detectedSurfaces = detectedSurfaces,
                        selectedSurfaceUuid = selectedSurfaceUuid,
                        agents = agents,
                        pinnedRecords = pinnedRecords,
                        onSelectSurface = { selectedSurfaceUuid = it },
                        onToggleAudioMute = { audioMuted = !audioMuted },
                        onRequestPermission = { SpatialPermissionHelper.requestPermission(context) },
                        onPinAgent = ::pinAgent,
                        onUnpinAgent = ::unpinAgent,
                        onPingAgent = { agent ->
                            val handle = spawnedPods[agent.id]
                            if (handle != null) {
                                SpatialAudioAlerts.pingEntityForStatus(handle.root, agent.status)
                                statusBanner = "Pinged ${agent.name} via 3D Spatial Audio"
                            }
                        },
                        onClearAllPins = ::clearAllPins,
                        onInspectAgent = onOpenAgentDetail,
                        onExitRoomMode = {
                            runCatching { PlaneTrackingManager.stop() }
                            onExitRoomMode()
                        },
                    )
                }
            },
        ) { content, attachments ->
            sceneContent = content
            attachments.entity(ROOM_HUD_ATTACHMENT_ID)?.let { hudEntity ->
                hudEntity.components.set(
                    TransformComponent(
                        Vector3(0f, 1.35f, -1.35f),
                        EulerAngles(0f, 0f, 0f),
                        Vector3(1f, 1f, 1f),
                    )
                )
                content.addEntity(hudEntity)
            }
        }
    }
}

@Composable
private fun RoomModeHudPanel(
    hasPermission: Boolean,
    audioMuted: Boolean,
    statusBanner: String,
    detectedSurfaces: List<DetectedSurfaceInfo>,
    selectedSurfaceUuid: String?,
    agents: List<AgentSession>,
    pinnedRecords: List<PinnedAgentAnchor>,
    onSelectSurface: (String) -> Unit,
    onToggleAudioMute: () -> Unit,
    onRequestPermission: () -> Unit,
    onPinAgent: (AgentSession) -> Unit,
    onUnpinAgent: (String) -> Unit,
    onPingAgent: (AgentSession) -> Unit,
    onClearAllPins: () -> Unit,
    onInspectAgent: (String) -> Unit,
    onExitRoomMode: () -> Unit,
) {
    val pinnedByAgent = remember(pinnedRecords) { pinnedRecords.associateBy { it.agentId } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(22.dp))
            .background(SpatialPalette.PanelBg)
            .border(1.dp, SpatialPalette.CardBorder, RoundedCornerShape(22.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "MR Room Mode — Wall & Desk Pinning",
                    color = SpatialPalette.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = statusBanner,
                    color = SpatialPalette.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val themeMode by UiThemeController.mode.collectAsState()
                Button(
                    onClick = { UiThemeController.toggle() },
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SpatialPalette.SecondaryButtonBg,
                        contentColor = SpatialPalette.TextPrimary,
                    ),
                ) {
                    Text(if (themeMode == UiThemeMode.DAY) "☀ Day" else "☾ Night", fontSize = 12.sp)
                }
                Button(
                    onClick = onToggleAudioMute,
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SpatialPalette.SecondaryButtonBg,
                        contentColor = if (audioMuted) SpatialPalette.TextMuted else SpatialPalette.Accent,
                    ),
                ) {
                    Text(if (audioMuted) "Audio: OFF" else "3D Audio: ON", fontSize = 12.sp)
                }
                if (pinnedRecords.isNotEmpty()) {
                    Button(
                        onClick = onClearAllPins,
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.RejectButtonBg,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text("Clear All (${pinnedRecords.size})", fontSize = 12.sp)
                    }
                }
                Button(
                    onClick = onExitRoomMode,
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SpatialPalette.SecondaryButtonBg,
                        contentColor = SpatialPalette.TextPrimary,
                    ),
                ) {
                    Text("Exit to Shared Space", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Permission callout if denied
        if (!hasPermission) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SpatialPalette.StatusApproval.copy(alpha = 0.14f))
                    .border(
                        1.dp,
                        SpatialPalette.StatusApproval.copy(alpha = 0.55f),
                        RoundedCornerShape(12.dp),
                    )
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Grant SPATIAL_DATA to detect real walls/desks and persist WorldAnchors.",
                    color = SpatialPalette.StatusApproval,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Button(
                    onClick = onRequestPermission,
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SpatialPalette.PrimaryButtonBg,
                        contentColor = Color.White,
                    ),
                ) {
                    Text("Grant Permission", fontSize = 12.sp)
                }
            }
        }

        // Target surface selector row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Target Surface:",
                color = SpatialPalette.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (detectedSurfaces.isEmpty()) {
                Text(
                    text = "No WALL/TABLE/SCREEN planes detected yet (will pin in front space)",
                    color = SpatialPalette.TextMuted,
                    fontSize = 12.sp,
                )
            } else {
                for (surface in detectedSurfaces.take(4)) {
                    val selected = surface.uuid == selectedSurfaceUuid
                    val dims = String.format(
                        Locale.US,
                        "%.1f×%.1fm",
                        surface.widthMeters,
                        surface.heightMeters,
                    )
                    Button(
                        onClick = { onSelectSurface(surface.uuid) },
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selected) {
                                SpatialPalette.Accent.copy(alpha = 0.25f)
                            } else {
                                SpatialPalette.CardBg
                            },
                            contentColor = if (selected) {
                                SpatialPalette.Accent
                            } else {
                                SpatialPalette.TextSecondary
                            },
                        ),
                    ) {
                        Text("${surface.surfaceKind.displayLabel} ($dims)", fontSize = 11.sp)
                    }
                }
            }
        }

        HorizontalDivider(color = SpatialPalette.CardBorder)

        // Agent Pin List
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 4.dp),
        ) {
            items(agents, key = { it.id }) { agent ->
                val pin = pinnedByAgent[agent.id]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SpatialPalette.CardBg)
                        .border(1.dp, SpatialPalette.CardBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = agent.name,
                                color = SpatialPalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            StatusBadge(status = agent.status)
                        }
                        Text(
                            text = if (pin != null) {
                                "Pinned to ${pin.surfaceLabel} • ${agent.currentTask}"
                            } else {
                                agent.currentTask
                            },
                            color = if (pin != null) SpatialPalette.Accent else SpatialPalette.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (pin != null) {
                            Button(
                                onClick = { onPingAgent(agent) },
                                size = ButtonDefaults.Small,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SpatialPalette.PrimaryButtonBg,
                                    contentColor = Color.White,
                                ),
                            ) {
                                Text("Ping 3D", fontSize = 12.sp)
                            }
                            Button(
                                onClick = { onUnpinAgent(agent.id) },
                                size = ButtonDefaults.Small,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SpatialPalette.RejectButtonBg,
                                    contentColor = Color.White,
                                ),
                            ) {
                                Text("Unpin", fontSize = 12.sp)
                            }
                        } else {
                            Button(
                                onClick = { onPinAgent(agent) },
                                size = ButtonDefaults.Small,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SpatialPalette.ApproveButtonBg,
                                    contentColor = Color.White,
                                ),
                            ) {
                                Text("Pin to Wall/Desk", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Button(
                            onClick = { onInspectAgent(agent.id) },
                            size = ButtonDefaults.Small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SpatialPalette.SecondaryButtonBg,
                                contentColor = SpatialPalette.TextPrimary,
                            ),
                        ) {
                            Text("Detail", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

private fun PlaneAnchor.toDetectedSurfaceOrNull(): DetectedSurfaceInfo? {
    val kind = SpatialPlacementHelper.classifySurface(
        semanticLabelName = semantics.name,
        orientationName = planeOrientation.name,
    ) ?: return null
    val isHoriz = planeOrientation == PlaneOrientation.HORIZONTAL_UPWARD ||
        planeOrientation == PlaneOrientation.HORIZONTAL_DOWNWARD
    val pos = transform.position
    return DetectedSurfaceInfo(
        uuid = anchorUUID.toString(),
        surfaceKind = kind,
        isHorizontal = isHoriz,
        widthMeters = boundingBoxSize.x,
        heightMeters = boundingBoxSize.y,
        center = Vec3f(pos.x, pos.y, pos.z),
        yawDegrees = transform.rotation.yaw,
    )
}
