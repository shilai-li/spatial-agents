package com.spatialagents.app

import android.app.Application
import android.util.Log
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.foundation.dsl.ContainerProxy
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.Placement
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize
import com.pico.spatial.ui.foundation.dsl.launch
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.resize.CaptionBarType
import com.pico.spatial.ui.platform.resize.ContainerResizeRestriction
import com.pico.spatial.ui.platform.resize.ContainerResizeType
import com.pico.spatial.ui.platform.resize.VolumeBasePanelType
import com.spatialagents.app.backend.AgentBackendRegistry
import com.spatialagents.app.spatial.BotStyleController
import com.spatialagents.app.spatial.CoreSculptureController
import com.spatialagents.app.spatial.SpatialWindowSpacing
import com.spatialagents.app.ui.AccountQuotaScreen
import com.spatialagents.app.ui.AgentDetailScreen
import com.spatialagents.app.ui.AgentHubScreen
import com.spatialagents.app.ui.AgentPodScreen
import com.spatialagents.app.ui.AppLanguageController
import com.spatialagents.app.ui.SpatialAgentsTheme
import com.spatialagents.app.ui.TerminalDeckController
import com.spatialagents.app.ui.UiThemeController

data class DetailAnchorRequest(
    val containerId: String,
    val tag: String? = null,
)

object SpatialWindows {
    const val MAIN_HUB_ID = "agent_hub"
    const val AGENT_DETAIL_ID = "agent_detail"
    const val AGENT_POD_ID = "agent_pod"
    const val ACCOUNT_QUOTA_ID = "account_quota"
    const val TERMINAL_DECK_TAG = "terminal_deck"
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
                it.id != SpatialWindows.ACCOUNT_QUOTA_ID
        }
        ?: containers.firstOrNull { it.state.isFocused }
        ?: containers.firstOrNull()

fun spatialAgentsApp(scope: SpatialAppScope) = with(scope) {
    // 1. Main Planar WindowContainer: Agent Hub in Shared Space Mixed Reality.
    DefaultWindowContainer {
        val navigator = LocalSpatialNavigator.current
        val backend = AgentBackendRegistry.current()
        SpatialAgentsTheme {
            AgentHubScreen(
                backend = backend,
                onPopOutAgent = { agentId ->
                    TerminalDeckController.open(agentId)
                },
                onOpenQuota = {
                    navigator.openWindowContainer(
                        id = SpatialWindows.ACCOUNT_QUOTA_ID,
                        tag = "account_quota",
                    )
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
                else -> hubAnchor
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
                enableTaskStack = true,
                clearDeckOnDispose = true,
                onCloseWindow = {
                    TerminalDeckController.closeAll()
                    navigator.closeWindowContainer()
                },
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

    // 3b. Shared Space Planar WindowContainer: 3D Liquid Frosted-Glass Account Quota Capsules.
    WindowContainer(
        id = SpatialWindows.ACCOUNT_QUOTA_ID,
        form = Form.Planar,
        defaultSize = WindowContainerSize(width = 520.dp, height = 560.dp),
        resizeType = ContainerResizeType.Automatic,
        defaultResizeRestriction = ContainerResizeRestriction.NonUniformResizable,
        enableMaterialBackground = true,
        defaultCaptionBarType = CaptionBarType.Default,
        placement = {
            val anchor = findMainHubAnchor(containers)
            if (anchor != null) {
                Placement.left(anchor, SpatialWindowSpacing.SIDE_GAP_DP.dp)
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
}

class SpatialAgentsApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Initialize on-device theme preference, 3D bot style, abstract 3D sculptures, account quotas, HostProfileStore, and DemoAgentBackend.
        UiThemeController.init(this)
        AppLanguageController.init(this)
        BotStyleController.init(this)
        CoreSculptureController.init(this)
        AgentBackendRegistry.init(this)
        launch(::spatialAgentsApp)
    }
}
