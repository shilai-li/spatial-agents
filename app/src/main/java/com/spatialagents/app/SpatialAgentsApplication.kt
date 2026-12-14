package com.spatialagents.app

import android.app.Application
import androidx.compose.ui.unit.dp
import androidx.core.os.bundleOf
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.Placement
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize
import com.pico.spatial.ui.foundation.dsl.launch
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator
import com.pico.spatial.ui.platform.resize.CaptionBarType
import com.pico.spatial.ui.platform.resize.ContainerResizeRestriction
import com.pico.spatial.ui.platform.resize.ContainerResizeType
import com.spatialagents.app.backend.AgentBackendRegistry
import com.spatialagents.app.ui.AgentDetailScreen
import com.spatialagents.app.ui.AgentHubScreen

object SpatialWindows {
    const val MAIN_HUB_ID = "agent_hub"
    const val AGENT_DETAIL_ID = "agent_detail"
    const val EXTRA_AGENT_ID = "agent_id"
}

fun spatialAgentsApp(scope: SpatialAppScope) = with(scope) {
    // 1. Main Planar WindowContainer: Agent Hub in Shared Space.
    DefaultWindowContainer {
        val navigator = LocalSpatialNavigator.current
        val backend = AgentBackendRegistry.current()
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
}

class SpatialAgentsApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Initialize the default offline DemoAgentBackend before launching spatial windows.
        AgentBackendRegistry.current()
        launch(::spatialAgentsApp)
    }
}
