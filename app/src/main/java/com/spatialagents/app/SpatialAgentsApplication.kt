package com.spatialagents.app

import android.app.Application
import android.util.Log
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import androidx.core.os.bundleOf
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.ContainerProxy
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
import com.spatialagents.app.backend.AccountQuotaController
import com.spatialagents.app.backend.AgentBackendRegistry
import com.spatialagents.app.spatial.BotStyleController
import com.spatialagents.app.spatial.CoreSculptureController
import com.spatialagents.app.spatial.PinnedAnchorStore
import com.spatialagents.app.spatial.SpatialWindowSpacing
import com.spatialagents.app.ui.AccountQuotaScreen
import com.spatialagents.app.ui.AgentDetailScreen
import com.spatialagents.app.ui.AgentHubScreen
import com.spatialagents.app.ui.AgentPodScreen
import com.spatialagents.app.ui.AppLanguageController
import com.spatialagents.app.ui.RoomModeStageScreen
import com.spatialagents.app.ui.SpatialAgentsTheme
import com.spatialagents.app.ui.SwarmOrbitDeskScreen
import com.spatialagents.app.ui.UiThemeController
import kotlinx.coroutines.launch

data class DetailAnchorRequest(
    val containerId: String,
    val tag: String? = null,
)

object SpatialWindows {
    const val MAIN_HUB_ID = "agent_hub"
    const val AGENT_DETAIL_ID = "agent_detail"
    const val AGENT_POD_ID = "agent_pod"
    const val SWARM_ORBIT_DESK_ID = "swarm_orbit_desk"
    const val ACCOUNT_QUOTA_ID = "account_quota"
    const val ROOM_MODE_STAGE_ID = "room_mode_stage"
    const val EXTRA_AGENT_ID = "agent_id"

    @Volatile
    private var pendingDetailAnchor: DetailAnchorRequest? = null

    fun setNextDetailAnchor(containerId: String, tag: String? = null) {
        pendingDetailAnchor = DetailAnchorRequest(containerId, tag)
    }

    fun consumeDetailAnchor(): DetailAnchorRequest? {
        val req = pendingDetailAnchor
        pendingDetailAnchor = null
        return req
    }
}

private fun findMainHubAnchor(containers: List<ContainerProxy>): ContainerProxy? =
    containers.firstOrNull { it.id == SpatialWindows.MAIN_HUB_ID }
        ?: containers.firstOrNull {
            it.id != SpatialWindows.AGENT_DETAIL_ID &&
                it.id != SpatialWindows.AGENT_POD_ID &&
                it.id != SpatialWindows.SWARM_ORBIT_DESK_ID &&
                it.id != SpatialWindows.ACCOUNT_QUOTA_ID
        }
        ?: containers.firstOrNull { it.state.isFocused }
        ?: containers.firstOrNull()

fun spatialAgentsApp(scope: SpatialAppScope) = with(scope) {
    val anchorStore = PinnedAnchorStore(scope.context.applicationContext)

    // 1. Main Planar WindowContainer: Agent Hub in Shared Space.
    DefaultWindowContainer {
        val navigator = LocalSpatialNavigator.current
        val backend = AgentBackendRegistry.current()
        val coroutineScope = rememberCoroutineScope()
        SpatialAgentsTheme {
            AgentHubScreen(
                backend = backend,
                onPopOutAgent = { agentId ->
                    SpatialWindows.setNextDetailAnchor(SpatialWindows.MAIN_HUB_ID)
                    navigator.openWindowContainer(
                        id = SpatialWindows.AGENT_DETAIL_ID,
                        tag = agentId,
                        bundle = bundleOf(SpatialWindows.EXTRA_AGENT_ID to agentId),
                    )
                },
                onOpenDeskOrbit = {
                    navigator.openWindowContainer(
                        id = SpatialWindows.SWARM_ORBIT_DESK_ID,
                        tag = "desk_orbit",
                    )
                },
                onOpenAccountQuota = {
                    navigator.openWindowContainer(
                        id = SpatialWindows.ACCOUNT_QUOTA_ID,
                        tag = "account_quota",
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
            val req = SpatialWindows.consumeDetailAnchor()
            val hubAnchor = findMainHubAnchor(containers)
            val anchor = when {
                req != null && req.containerId != SpatialWindows.MAIN_HUB_ID -> {
                    containers.firstOrNull {
                        it.id == req.containerId && (req.tag == null || it.tag == req.tag)
                    } ?: hubAnchor
                }
                else -> containers.lastOrNull { it.id == SpatialWindows.ACCOUNT_QUOTA_ID } ?: hubAnchor
            }
            Log.i(
                "SpatialPlacement",
                "Terminal(right) anchor=${anchor?.id}(tag=${anchor?.tag}) all=${containers.map { "${it.id}:${it.tag}" }}",
            )
            if (anchor != null) {
                Placement.right(anchor, SpatialWindowSpacing.SIDE_GAP_DP.dp)
            } else {
                Placement.none()
            }
        },
    ) {
        val navigator = LocalSpatialNavigator.current
        val backend = AgentBackendRegistry.current()
        val agentId = bundle?.getString(SpatialWindows.EXTRA_AGENT_ID).orEmpty()
        SpatialAgentsTheme {
            AgentDetailScreen(
                backend = backend,
                agentId = agentId,
                onCloseWindow = { navigator.closeWindowContainer() },
            )
        }
    }

    // 3. Shared Space 3D Volumetric WindowContainer: Swappable 3D Agent Status Pod
    //    plus attached follow-along gaze-activated Inspector panel.
    //    Opens cleanly on the LEFT side of the main board with the 3D bot positioned near the
    //    container's right edge (right beside the board) and its Inspector expanding leftward.
    WindowContainer(
        id = SpatialWindows.AGENT_POD_ID,
        form = Form.Volumetric,
        defaultSize = WindowContainerSize(
            width = 1.24f,
            height = 0.72f,
            depth = 0.48f,
            unit = LengthUnit.Meters,
        ),
        resizeType = ContainerResizeType.Automatic,
        defaultResizeRestriction = ContainerResizeRestriction.UniformResizable,
        enableMaterialBackground = false,
        defaultVolumeBasePanelType = VolumeBasePanelType.None,
        defaultCaptionBarType = CaptionBarType.Default,
        placement = {
            val existingPods = containers.filter { it.id == SpatialWindows.AGENT_POD_ID }
            val anchor = existingPods.lastOrNull() ?: findMainHubAnchor(containers)
            Log.i(
                "SpatialPlacement",
                "Pod3D(left) anchor=${anchor?.id}(tag=${anchor?.tag}) all=${containers.map { "${it.id}:${it.tag}" }}",
            )
            if (anchor != null) {
                Placement.left(anchor, SpatialWindowSpacing.SIDE_GAP_DP.dp)
            } else {
                Placement.none()
            }
        },
    ) {
        val navigator = LocalSpatialNavigator.current
        val backend = AgentBackendRegistry.current()
        val agentId = bundle?.getString(SpatialWindows.EXTRA_AGENT_ID).orEmpty()
        SpatialAgentsTheme {
            AgentPodScreen(
                backend = backend,
                agentId = agentId,
                onClosePod = { navigator.closeWindowContainer() },
            )
        }
    }

    // 3b. Shared Space Freestanding 3D Desk Orbit Volumetric Sculpture.
    //     Detaches the entire living 4-bot orbit + abstract workspace core + Cloud Crystal ripple
    //     pedestal into a horizontal tabletop Volumetric container with native PICO OS 6.3 bottom
    //     base panel & drag handle so users can grab and rest it right on their physical desk surface!
    WindowContainer(
        id = SpatialWindows.SWARM_ORBIT_DESK_ID,
        form = Form.Volumetric,
        defaultSize = WindowContainerSize(
            width = 0.72f,
            height = 0.48f,
            depth = 0.72f,
            unit = LengthUnit.Meters,
        ),
        resizeType = ContainerResizeType.Automatic,
        defaultResizeRestriction = ContainerResizeRestriction.UniformResizable,
        enableMaterialBackground = false,
        defaultVolumeBasePanelType = VolumeBasePanelType.Default,
        defaultCaptionBarType = CaptionBarType.Default,
        placement = {
            val anchor = findMainHubAnchor(containers)
            if (anchor != null) {
                Placement.bottom(anchor, SpatialWindowSpacing.BOTTOM_GAP_DP.dp)
            } else {
                Placement.none()
            }
        },
    ) {
        val navigator = LocalSpatialNavigator.current
        val backend = AgentBackendRegistry.current()
        SpatialAgentsTheme {
            SwarmOrbitDeskScreen(
                backend = backend,
                onOpenAgentDetail = { agentId ->
                    SpatialWindows.setNextDetailAnchor(SpatialWindows.MAIN_HUB_ID)
                    navigator.openWindowContainer(
                        id = SpatialWindows.AGENT_DETAIL_ID,
                        tag = agentId,
                        bundle = bundleOf(SpatialWindows.EXTRA_AGENT_ID to agentId),
                    )
                },
                onDockBack = { navigator.closeWindowContainer() },
            )
        }
    }

    // 3c. Dedicated compact Account Quota Planar WindowContainer (520×576 dp, opens on the RIGHT
    //     side of the main Hub with 72dp gap — or chains cleanly to the right of an open Terminal!).
    WindowContainer(
        id = SpatialWindows.ACCOUNT_QUOTA_ID,
        form = Form.Planar,
        defaultSize = WindowContainerSize(width = 520.dp, height = 576.dp),
        resizeType = ContainerResizeType.Automatic,
        defaultResizeRestriction = ContainerResizeRestriction.NonUniformResizable,
        enableMaterialBackground = true,
        defaultCaptionBarType = CaptionBarType.Default,
        placement = {
            val anchor = containers.lastOrNull { it.id == SpatialWindows.AGENT_DETAIL_ID }
                ?: findMainHubAnchor(containers)
            Log.i(
                "SpatialPlacement",
                "AccountQuota(right) anchor=${anchor?.id}(tag=${anchor?.tag}) all=${containers.map { "${it.id}:${it.tag}" }}",
            )
            if (anchor != null) {
                Placement.right(anchor, SpatialWindowSpacing.SIDE_GAP_DP.dp)
            } else {
                Placement.none()
            }
        },
    ) {
        val navigator = LocalSpatialNavigator.current
        val backend = AgentBackendRegistry.current()
        SpatialAgentsTheme {
            AccountQuotaScreen(
                backend = backend,
                onCloseWindow = { navigator.closeWindowContainer() },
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
        SpatialAgentsTheme {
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
        // Initialize on-device theme preference, 3D bot style, abstract 3D sculptures, account quotas, HostProfileStore, and DemoAgentBackend.
        UiThemeController.init(this)
        AppLanguageController.init(this)
        BotStyleController.init(this)
        CoreSculptureController.init(this)
        AccountQuotaController.init(this)
        AgentBackendRegistry.init(this)
        launch(::spatialAgentsApp)
    }
}
