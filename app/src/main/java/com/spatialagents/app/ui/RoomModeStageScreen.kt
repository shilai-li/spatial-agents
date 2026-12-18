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
import androidx.compose.runtime.mutableFloatStateOf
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
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material
import com.spatialagents.app.backend.AgentBackend
import com.spatialagents.app.backend.AgentSession
import com.spatialagents.app.backend.AgentStatus
import com.spatialagents.app.spatial.AbstractSculptureCatalog
import com.spatialagents.app.spatial.AgentPod3D
import com.spatialagents.app.spatial.AgentPod3DHandle
import com.spatialagents.app.spatial.BotStyleCatalog
import com.spatialagents.app.spatial.BotStyleController
import com.spatialagents.app.spatial.CoreSculptureController
import com.spatialagents.app.spatial.DetectedSurfaceInfo
import com.spatialagents.app.spatial.NeuralChoreographyController
import com.spatialagents.app.spatial.PinSurfaceKind
import com.spatialagents.app.spatial.PinnedAgentAnchor
import com.spatialagents.app.spatial.PinnedAnchorStore
import com.spatialagents.app.spatial.SpatialAlertTracker
import com.spatialagents.app.spatial.SpatialAudioAlerts
import com.spatialagents.app.spatial.SpatialPermissionHelper
import com.spatialagents.app.spatial.SpatialPlacementHelper
import com.spatialagents.app.spatial.SwarmOrbit3DScene
import com.spatialagents.app.spatial.SwarmOrbitStateController
import com.spatialagents.app.spatial.Vec3f
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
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
    val lang = currentAppLanguage()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val agents by backend.agents.collectAsState()
    val selectedBotStyle by BotStyleController.style.collectAsState()
    val selectedCoreStyle by CoreSculptureController.coreStyle.collectAsState()
    val showThoughtShards by CoreSculptureController.showThoughtShards.collectAsState()
    val showRoleHalos by CoreSculptureController.showRoleHalos.collectAsState()
    val showRippleBase by CoreSculptureController.showRippleBase.collectAsState()
    val celebrationSeq by NeuralChoreographyController.celebrationSeq.collectAsState()
    val pulseEvent by NeuralChoreographyController.pulseEvent.collectAsState()
    val orbitSnapshot by SwarmOrbitStateController.snapshot.collectAsState()
    val hasPermission by SpatialPermissionHelper.granted.collectAsState()

    val agentsById = remember(agents) { agents.associateBy { it.id } }
    val activeCore = remember(selectedCoreStyle, orbitSnapshot.workspacePath) {
        AbstractSculptureCatalog.resolveConcreteSculpture(selectedCoreStyle, orbitSnapshot.workspacePath)
    }

    var sceneContent by remember { mutableStateOf<SpatialViewContent?>(null) }
    var statusBanner by remember {
        mutableStateOf(tr(AppLanguageController.language.value, "Initializing MR Room Mode…", "正在初始化 MR 房间模式…"))
    }
    var detectedSurfaces by remember { mutableStateOf<List<DetectedSurfaceInfo>>(emptyList()) }
    var selectedSurfaceUuid by remember { mutableStateOf<String?>(null) }
    var pinnedRecords by remember { mutableStateOf(anchorStore.loadAll()) }
    var audioMuted by remember { mutableStateOf(false) }

    // Map of agentId -> live 3D pod handle currently spawned in the Stage.
    val spawnedPods = remember { mutableStateMapOf<String, AgentPod3DHandle>() }
    // Optional desk-pinned full 3D Swarm Orbit Sculpture in the Stage
    var deskOrbitScene by remember { mutableStateOf<SwarmOrbit3DScene?>(null) }
    var orbitAngle by remember { mutableFloatStateOf(0.45f) }
    var lifeClockSec by remember { mutableFloatStateOf(0f) }
    val alertTracker = remember { SpatialAlertTracker(alertOnInitialState = false) }

    // Animate living bots & any desk-pinned 3D Swarm Orbit at ~30 FPS
    LaunchedEffect(Unit) {
        while (true) {
            delay(33L)
            orbitAngle = (orbitAngle + 0.014f) % (PI.toFloat() * 2f)
            lifeClockSec += 0.033f
        }
    }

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
        AgentPod3D.attachStudioLights(handle.root)
        SpatialAudioAlerts.attachSpatialAudio(handle.root)
        content.addEntity(handle.root)
        spawnedPods[agentId] = handle
        // Seed initial status in tracker so only subsequent transitions auto-chime.
        alertTracker.onAgentStatus(agentId, status)
    }

    fun spawnOrMoveDeskOrbit(transform: Transform) {
        val content = sceneContent ?: return
        val existing = deskOrbitScene
        if (existing != null) {
            existing.root.components.set(
                TransformComponent(transform.position, EulerAngles(0f, 0f, 0f), Vector3(1.45f, 1.45f, 1.45f))
            )
            return
        }
        val created = SwarmOrbit3DScene.create(
            context = context,
            tabletopMode = true,
            scale = 1.45f,
            attachLights = true,
        )
        created.root.components.set(
            TransformComponent(transform.position, EulerAngles(0f, 0f, 0f), Vector3(1.45f, 1.45f, 1.45f))
        )
        content.addEntity(created.root)
        deskOrbitScene = created
    }

    fun removeDeskOrbitEntity() {
        val scene = deskOrbitScene ?: return
        deskOrbitScene = null
        sceneContent?.removeEntity(scene.root)
        scene.root.destroy(true)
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
            statusBanner = tr(
                AppLanguageController.language.value,
                "SPATIAL_DATA permission required for wall/desk detection. Requesting…",
                "需要 SPATIAL_DATA 权限以识别墙面/桌面，正在申请…",
            )
            SpatialPermissionHelper.requestPermission(context)
        }
    }

    // Start PlaneTrackingManager + restore saved WorldAnchors whenever permission & scene are ready.
    LaunchedEffect(hasPermission, sceneContent) {
        val curLang = AppLanguageController.language.value
        if (!hasPermission) {
            statusBanner = tr(
                curLang,
                "Spatial data permission denied — tap 'Grant Permission' or pin in fallback space.",
                "未授予空间数据权限 — 点击“授予权限”或在备用空间锚定。",
            )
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
                tr(
                    curLang,
                    "Scanning room for walls, desks, and screens… (fallback pinning available)",
                    "正在扫描房间墙面、桌面与屏幕…（可使用备用空间锚定）",
                )
            } else {
                tr(
                    curLang,
                    "Detected ${mapped.size} room surface(s) ready for pinning",
                    "已检测到 ${mapped.size} 个房间平面，可供锚定",
                )
            }
        }.onFailure { err ->
            statusBanner = tr(
                curLang,
                "Plane tracking unavailable: ${err.message ?: "fallback mode active"}",
                "平面追踪不可用：${err.message ?: "已启用备用模式"}",
            )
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
                                if (match.agentId == SwarmOrbitStateController.ROOM_DESK_ORBIT_ANCHOR_ID) {
                                    spawnOrMoveDeskOrbit(anchor.transform)
                                } else {
                                    val agentStatus = agents.firstOrNull { it.id == match.agentId }?.status
                                        ?: AgentStatus.IDLE
                                    spawnOrMovePod(match.agentId, agentStatus, anchor.transform)
                                }
                                restoredCount++
                            }
                            if (restoredCount > 0) {
                                statusBanner = tr(
                                    curLang,
                                    "Restored $restoredCount pinned agent(s) from room anchors",
                                    "已从房间空间锚点恢复 $restoredCount 个代理",
                                )
                            }
                        }
                        is WorldTrackingResult.Error -> {
                            statusBanner = tr(
                                curLang,
                                "Anchor restore note: ${res.errorMessage}",
                                "锚点恢复提示：${res.errorMessage}",
                            )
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
                            statusBanner = tr(
                                AppLanguageController.language.value,
                                "Pinned ${agent.name} to $surfaceLabel (anchor saved)",
                                "已将 ${agent.name} 锚定至 $surfaceLabel（锚点已保存）",
                            )
                            return@launch
                        }
                    }
                    is WorldTrackingResult.Error -> {
                        statusBanner = tr(
                            AppLanguageController.language.value,
                            "WorldAnchor failed (${created.errorMessage}); placed in local room space",
                            "空间锚点创建失败（${created.errorMessage}）；已放置在本地空间",
                        )
                    }
                    null -> {
                        statusBanner = tr(
                            AppLanguageController.language.value,
                            "WorldTracking unavailable; placed ${agent.name} in local room space",
                            "空间追踪不可用；已将 ${agent.name} 放置在本地空间",
                        )
                    }
                }
            } else {
                statusBanner = tr(
                    AppLanguageController.language.value,
                    "No SPATIAL_DATA permission; placed ${agent.name} in local room space",
                    "未授予 SPATIAL_DATA 权限；已将 ${agent.name} 放置在本地空间",
                )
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
            statusBanner = tr(
                AppLanguageController.language.value,
                "Unpinned agent $agentId",
                "已取消锚定代理 $agentId",
            )
        }
    }

    fun pinOrbitToDesk() {
        coroutineScope.launch {
            // Prefer a detected physical TABLE surface; otherwise use selected surface or desk-height space.
            val tableSurface = detectedSurfaces.firstOrNull {
                it.uuid == selectedSurfaceUuid && it.surfaceKind == PinSurfaceKind.TABLE
            } ?: detectedSurfaces.firstOrNull { it.surfaceKind == PinSurfaceKind.TABLE }
                ?: detectedSurfaces.firstOrNull { it.uuid == selectedSurfaceUuid }

            val pos = if (tableSurface != null) {
                Vector3(tableSurface.center.x, tableSurface.center.y + 0.015f, tableSurface.center.z)
            } else {
                Vector3(0f, 0.82f, -0.88f)
            }
            val rot = EulerAngles(0f, 0f, 0f)
            val surfaceLabel = tableSurface?.surfaceKind?.displayLabel ?: "Desk Surface"

            if (hasPermission) {
                val created = runCatching {
                    WorldTrackingManager.createAnchor(pos, rot, "swarm_orbit_desk")
                }.getOrNull()
                if (created is WorldTrackingResult.Success && created.data != null) {
                    val anchor = created.data!!
                    val record = PinnedAgentAnchor(
                        agentId = SwarmOrbitStateController.ROOM_DESK_ORBIT_ANCHOR_ID,
                        anchorUuid = anchor.anchorUUID.toString(),
                        surfaceLabel = surfaceLabel,
                    )
                    pinnedRecords = anchorStore.pin(record)
                    spawnOrMoveDeskOrbit(anchor.transform)
                    statusBanner = tr(
                        AppLanguageController.language.value,
                        "Pinned 3D Swarm Orbit onto $surfaceLabel (anchor saved)",
                        "已将 3D 蜂群轨道锚定至 $surfaceLabel（锚点已保存）",
                    )
                    return@launch
                }
            }

            spawnOrMoveDeskOrbit(Transform(pos, rot, Vector3(1f, 1f, 1f)))
            pinnedRecords = anchorStore.pin(
                PinnedAgentAnchor(
                    agentId = SwarmOrbitStateController.ROOM_DESK_ORBIT_ANCHOR_ID,
                    anchorUuid = "local-desk-orbit",
                    surfaceLabel = "$surfaceLabel (session)",
                )
            )
            statusBanner = tr(
                AppLanguageController.language.value,
                "Placed 3D Swarm Orbit on $surfaceLabel",
                "已将 3D 蜂群轨道放置于 $surfaceLabel",
            )
        }
    }

    fun unpinDeskOrbit() {
        coroutineScope.launch {
            val (removed, remaining) = anchorStore.unpinAgent(SwarmOrbitStateController.ROOM_DESK_ORBIT_ANCHOR_ID)
            pinnedRecords = remaining
            removeDeskOrbitEntity()
            removed?.anchorUuid?.let { rawUuid ->
                runCatching { UUID.fromString(rawUuid) }.getOrNull()?.let { uuid ->
                    runCatching { WorldTrackingManager.removeAnchor(uuid) }
                }
            }
            statusBanner = tr(
                AppLanguageController.language.value,
                "Unpinned 3D Swarm Orbit from desk",
                "已取消桌面 3D 蜂群轨道锚定",
            )
        }
    }

    fun clearAllPins() {
        coroutineScope.launch {
            val old = anchorStore.clearAll()
            pinnedRecords = emptyList()
            removeDeskOrbitEntity()
            for (record in old) {
                removePodEntity(record.agentId)
                runCatching { UUID.fromString(record.anchorUuid) }.getOrNull()?.let { uuid ->
                    runCatching { WorldTrackingManager.removeAnchor(uuid) }
                }
            }
            for (id in spawnedPods.keys.toList()) {
                removePodEntity(id)
            }
            statusBanner = tr(
                AppLanguageController.language.value,
                "Cleared all room pins",
                "已清除所有房间锚点",
            )
        }
    }

    val isDeskOrbitPinned = pinnedRecords.any {
        it.agentId == SwarmOrbitStateController.ROOM_DESK_ORBIT_ANCHOR_ID
    } || deskOrbitScene != null

    Box(modifier = Modifier.fillMaxSize()) {
        val currentAngle = orbitAngle
        val currentClock = lifeClockSec
        SpatialView(
            modifier = Modifier.fillMaxSize(),
            update = { _, _ ->
                for ((idx, agent) in agents.withIndex()) {
                    spawnedPods[agent.id]?.let { handle ->
                        handle.updateStatus(agent.status)
                        handle.animateLife(
                            timeSec = currentClock,
                            status = agent.status,
                            phaseOffset = idx * 1.15f,
                        )
                    }
                }
                deskOrbitScene?.update(
                    context = context,
                    orbitAngleRad = currentAngle,
                    clockSec = currentClock,
                    slots = orbitSnapshot.slots,
                    agentsById = agentsById,
                    focusedSlotIndex = orbitSnapshot.focusedSlotIndex,
                    selectedBotStyle = selectedBotStyle,
                    activeCore = activeCore,
                    isTeamRunning = orbitSnapshot.isTeamRunning,
                    isDragHovering = false,
                    showThoughtShards = showThoughtShards,
                    showRoleHalos = showRoleHalos,
                    showRippleBase = showRippleBase,
                    celebrationSeq = celebrationSeq,
                    pulseEvent = pulseEvent,
                )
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
                        isDeskOrbitPinned = isDeskOrbitPinned,
                        statusBanner = statusBanner,
                        detectedSurfaces = detectedSurfaces,
                        selectedSurfaceUuid = selectedSurfaceUuid,
                        agents = agents,
                        pinnedRecords = pinnedRecords,
                        onSelectSurface = { selectedSurfaceUuid = it },
                        onToggleAudioMute = { audioMuted = !audioMuted },
                        onPinOrbitToDesk = ::pinOrbitToDesk,
                        onUnpinDeskOrbit = ::unpinDeskOrbit,
                        onRequestPermission = { SpatialPermissionHelper.requestPermission(context) },
                        onPinAgent = ::pinAgent,
                        onUnpinAgent = ::unpinAgent,
                        onPingAgent = { agent ->
                            val handle = spawnedPods[agent.id]
                            if (handle != null) {
                                SpatialAudioAlerts.pingEntityForStatus(handle.root, agent.status)
                                statusBanner = tr(
                                    lang,
                                    "Pinged ${agent.name} via 3D Spatial Audio",
                                    "已通过 3D 空间音频呼叫 ${agent.name}",
                                )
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
    isDeskOrbitPinned: Boolean,
    statusBanner: String,
    detectedSurfaces: List<DetectedSurfaceInfo>,
    selectedSurfaceUuid: String?,
    agents: List<AgentSession>,
    pinnedRecords: List<PinnedAgentAnchor>,
    onSelectSurface: (String) -> Unit,
    onToggleAudioMute: () -> Unit,
    onPinOrbitToDesk: () -> Unit,
    onUnpinDeskOrbit: () -> Unit,
    onRequestPermission: () -> Unit,
    onPinAgent: (AgentSession) -> Unit,
    onUnpinAgent: (String) -> Unit,
    onPingAgent: (AgentSession) -> Unit,
    onClearAllPins: () -> Unit,
    onInspectAgent: (String) -> Unit,
    onExitRoomMode: () -> Unit,
) {
    val lang = currentAppLanguage()
    val pinnedByAgent = remember(pinnedRecords) { pinnedRecords.associateBy { it.agentId } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(26.dp))
            .backgroundMaterial(enable = true, style = Material.Regular)
            .background(SpatialPalette.WindowOverlayBg)
            .border(0.75.dp, SpatialPalette.CardBorder, RoundedCornerShape(26.dp))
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
                    text = tr(lang, "Full Space Room Mode (Mixed VST)", "全空间房间模式 (Mixed VST)"),
                    color = SpatialPalette.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "$statusBanner · " + tr(
                        lang,
                        "${pinnedRecords.size} / 1024 WorldAnchors",
                        "${pinnedRecords.size} / 1024 空间锚点",
                    ),
                    color = SpatialPalette.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CrystalEyeButton(
                    label = if (isDeskOrbitPinned) {
                        tr(lang, "Unpin Desk Orbit", "取消桌面轨道")
                    } else {
                        tr(lang, "✦ Pin Orbit to Desk", "✦ 锚定轨道至桌面")
                    },
                    active = isDeskOrbitPinned,
                    contentColor = if (isDeskOrbitPinned) SpatialPalette.StatusApproval else SpatialPalette.Accent,
                    onClick = if (isDeskOrbitPinned) onUnpinDeskOrbit else onPinOrbitToDesk,
                    hoverKey = "mr_pin_desk_orbit",
                )
                CrystalBarDivider()
                CrystalEyeButton(
                    label = if (audioMuted) {
                        tr(lang, "Audio: OFF", "音频：关")
                    } else {
                        tr(lang, "3D Audio: ON", "3D 音频：开")
                    },
                    active = !audioMuted,
                    contentColor = if (audioMuted) SpatialPalette.TextMuted else SpatialPalette.Accent,
                    onClick = onToggleAudioMute,
                    hoverKey = "mr_audio",
                )
                if (pinnedRecords.isNotEmpty()) {
                    CrystalBarDivider()
                    CrystalEyeButton(
                        label = tr(lang, "Clear Pins (${pinnedRecords.size})", "清除锚点 (${pinnedRecords.size})"),
                        contentColor = SpatialPalette.StatusError,
                        onClick = onClearAllPins,
                        hoverKey = "mr_clear_all",
                    )
                }
                CrystalBarDivider()
                CrystalEyeButton(
                    label = tr(lang, "Exit Room Mode", "退出房间模式"),
                    onClick = onExitRoomMode,
                    hoverKey = "mr_exit",
                )
                CrystalBarDivider()
                CrystalLanguageToggleButton(
                    language = lang,
                    onToggle = { AppLanguageController.toggle() },
                )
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
                    text = tr(
                        lang,
                        "Grant SPATIAL_DATA to detect real walls/desks and persist WorldAnchors.",
                        "请授予 SPATIAL_DATA 权限以识别真实墙面/桌面并持久化空间锚点。",
                    ),
                    color = SpatialPalette.StatusApproval,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(10.dp))
                CrystalEyeButton(
                    label = tr(lang, "Grant Permission", "授予权限"),
                    contentColor = SpatialPalette.Accent,
                    onClick = onRequestPermission,
                    hoverKey = "mr_grant_perm",
                )
            }
        }

        // Target surface selector row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = tr(lang, "Target Surface:", "目标平面："),
                color = SpatialPalette.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (detectedSurfaces.isEmpty()) {
                Text(
                    text = tr(
                        lang,
                        "No WALL/TABLE/SCREEN planes detected yet (will pin in front space)",
                        "尚未检测到墙面/桌面/屏幕平面（将锚定在前方空间）",
                    ),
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
                    val localizedSurface = when (surface.surfaceKind) {
                        PinSurfaceKind.WALL -> tr(lang, "Wall", "墙面")
                        PinSurfaceKind.TABLE -> tr(lang, "Desk", "桌面")
                        PinSurfaceKind.SCREEN -> tr(lang, "Screen", "屏幕")
                        PinSurfaceKind.FALLBACK -> tr(lang, "Room Space", "房间空间")
                    }
                    CrystalEyeButton(
                        label = "$localizedSurface ($dims)",
                        active = selected,
                        fontSize = 11.sp,
                        height = 30.dp,
                        onClick = { onSelectSurface(surface.uuid) },
                        hoverKey = "mr_surf_${surface.uuid}",
                    )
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
                                tr(
                                    lang,
                                    "Pinned to ${pin.surfaceLabel} • ${agent.currentTask}",
                                    "已锚定至 ${pin.surfaceLabel} • ${agent.currentTask}",
                                )
                            } else {
                                agent.currentTask
                            },
                            color = if (pin != null) SpatialPalette.Accent else SpatialPalette.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (pin != null) {
                            CrystalEyeButton(
                                label = tr(lang, "Ping 3D", "3D 呼叫"),
                                contentColor = SpatialPalette.Accent,
                                onClick = { onPingAgent(agent) },
                                hoverKey = "mr_ping_${agent.id}",
                            )
                            CrystalEyeButton(
                                label = tr(lang, "Unpin", "取消锚定"),
                                contentColor = SpatialPalette.StatusError,
                                onClick = { onUnpinAgent(agent.id) },
                                hoverKey = "mr_unpin_${agent.id}",
                            )
                        } else {
                            CrystalEyeButton(
                                label = tr(lang, "Pin to Wall/Desk", "锚定至墙面/桌面"),
                                contentColor = SpatialPalette.StatusRunning,
                                onClick = { onPinAgent(agent) },
                                hoverKey = "mr_pin_${agent.id}",
                            )
                        }
                        CrystalBarDivider()
                        CrystalEyeButton(
                            label = tr(lang, "Terminal", "终端"),
                            onClick = { onInspectAgent(agent.id) },
                            hoverKey = "mr_detail_${agent.id}",
                        )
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
