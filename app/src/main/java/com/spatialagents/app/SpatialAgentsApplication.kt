package com.spatialagents.app

import android.app.Application
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import androidx.core.os.bundleOf
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.Immersion
import com.pico.spatial.ui.foundation.dsl.Placement
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.Stage
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize
import com.pico.spatial.ui.foundation.dsl.launch
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.containers.StageStyle
import com.pico.spatial.ui.platform.resize.CaptionBarType
import com.pico.spatial.ui.platform.resize.ContainerResizeRestriction
import com.pico.spatial.ui.platform.resize.ContainerResizeType
import com.pico.spatial.ui.platform.resize.VolumeBasePanelType
import com.spatialagents.app.backend.AgentBackendRegistry
import com.spatialagents.app.spatial.PinnedAnchorStore
import com.spatialagents.app.ui.AgentDetailScreen
import com.spatialagents.app.ui.AgentHubScreen
import com.spatialagents.app.ui.AgentPodScreen
import com.spatialagents.app.ui.RoomModeStageScreen
import kotlinx.coroutines.launch

object SpatialWindows {
    const val MAIN_HUB_ID = "agent_hub"
    const val AGENT_DETAIL_ID = "agent_detail"
    const val AGENT_POD_ID = "agent_pod"
    const val ROOM_MODE_STAGE_ID = "room_mode_stage"
    const val EXTRA_AGENT_ID = "agent_id"
}

fun spatialAgentsApp(scope: SpatialAppScope) = with(scope) {
    val anchorStore = PinnedAnchorStore(scope.context.applicationContext)

    // 1. Main Planar WindowContainer: Agent Hub in Shared Space.
    DefaultWindowContainer {
        val navigator = LocalSpatialNavigator.current
        val backend = AgentBackendRegistry.current()
        val coroutineScope = rememberCoroutineScope()
        PicoTheme {
            AgentHubScreen(
                backend = backend,
                onPopOutAgent = { agentId ->
                    navigator.openWindowContainer(
                        id = SpatialWindows.AGENT_DETAIL_ID,
                        tag = agentId,
                        bundle = bundleOf(SpatialWindows.EXTRA_AGENT_ID to agentId),
                    )
                },
                onOpenPod = { agentId ->
                    navigator.openWindowContainer(
                        id = SpatialWindows.AGENT_POD_ID,
                        tag = agentId,
                        bundle = bundleOf(SpatialWindows.EXTRA_AGENT_ID to agentId),
                    )
                },
                onEnterRoomMode = {
                    coroutineScope.launch {
                        navigator.openStage(
                            id = SpatialWindows.ROOM_MODE_STAGE_ID,
                            style = StageStyle.Mixed,
                        )
                    }
                },
            )
        }
    }

    // 2. Pop-out Planar WindowContainer: Live Agent Detail, Approvals & Prompt Input.
    WindowContainer(
        id = SpatialWindows.AGENT_DETAIL_ID,
        form = Form.Planar,
        defaultSize = WindowContainerSize(width = 760.dp, height = 660.dp),
        resizeType = ContainerResizeType.Automatic,
        defaultResizeRestriction = ContainerResizeRestriction.NonUniformResizable,
        enableMaterialBackground = true,
        defaultCaptionBarType = CaptionBarType.Default,
        placement = {
            val anchor = containers.firstOrNull { it.id == SpatialWindows.MAIN_HUB_ID }
                ?: containers.firstOrNull()
            if (anchor != null) {
                Placement.right(anchor, 28.dp)
            } else {
                Placement.none()
            }
        },
    ) {
        val navigator = LocalSpatialNavigator.current
        val backend = AgentBackendRegistry.current()
        val agentId = bundle?.getString(SpatialWindows.EXTRA_AGENT_ID).orEmpty()
        PicoTheme {
            AgentDetailScreen(
                backend = backend,
                agentId = agentId,
                onCloseWindow = { navigator.closeWindowContainer() },
            )
        }
    }

    // 3. Shared Space 3D Volumetric WindowContainer: Swappable 3D Agent Status Pod.
    WindowContainer(
        id = SpatialWindows.AGENT_POD_ID,
        form = Form.Volumetric,
        defaultSize = WindowContainerSize(
            width = 0.48f,
            height = 0.48f,
            depth = 0.44f,
            unit = LengthUnit.Meters,
        ),
        resizeType = ContainerResizeType.Automatic,
        defaultResizeRestriction = ContainerResizeRestriction.UniformResizable,
        enableMaterialBackground = false,
        defaultVolumeBasePanelType = VolumeBasePanelType.None,
        defaultCaptionBarType = CaptionBarType.Default,
        placement = {
            val anchor = containers.firstOrNull { it.id == SpatialWindows.MAIN_HUB_ID }
                ?: containers.firstOrNull()
            if (anchor != null) {
                Placement.left(anchor, 24.dp)
            } else {
                Placement.none()
            }
        },
    ) {
        val navigator = LocalSpatialNavigator.current
        val backend = AgentBackendRegistry.current()
        val agentId = bundle?.getString(SpatialWindows.EXTRA_AGENT_ID).orEmpty()
        PicoTheme {
            AgentPodScreen(
                backend = backend,
                agentId = agentId,
                onOpenDetail = { id ->
                    navigator.openWindowContainer(
                        id = SpatialWindows.AGENT_DETAIL_ID,
                        tag = id,
                        bundle = bundleOf(SpatialWindows.EXTRA_AGENT_ID to id),
                    )
                },
                onClosePod = { navigator.closeWindowContainer() },
            )
        }
    }

    // 4. Full Space MR Room Mode Stage (Mixed VST Passthrough + Wall/Desk WorldAnchors).
    Stage(
        id = SpatialWindows.ROOM_MODE_STAGE_ID,
    ) {
        val navigator = LocalSpatialNavigator.current
        val backend = AgentBackendRegistry.current()
        val coroutineScope = rememberCoroutineScope()
        PicoTheme {
            RoomModeStageScreen(
                backend = backend,
                anchorStore = anchorStore,
                onOpenAgentDetail = { id ->
                    navigator.openWindowContainer(
                        id = SpatialWindows.AGENT_DETAIL_ID,
                        tag = id,
                        bundle = bundleOf(SpatialWindows.EXTRA_AGENT_ID to id),
                    )
                },
                onExitRoomMode = {
                    coroutineScope.launch {
                        navigator.closeStage()
                    }
                },
            )
        }
    }
}

class SpatialAgentsApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Initialize on-device HostProfileStore + default offline DemoAgentBackend.
        AgentBackendRegistry.init(this)
        launch(::spatialAgentsApp)
    }
}
