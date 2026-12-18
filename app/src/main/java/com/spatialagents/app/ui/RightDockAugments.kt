package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.geometry.DpOffset3D
import com.pico.spatial.ui.foundation.geometry.NormalizedPoint3D
import com.pico.spatial.ui.foundation.geometry.Rotation3D
import com.pico.spatial.ui.foundation.geometry.RotationAxis3D
import com.pico.spatial.ui.foundation.window.Augment
import com.pico.spatial.ui.foundation.window.AugmentContentAlignment
import com.pico.spatial.ui.foundation.window.WindowSizeBehaviors
import com.spatialagents.app.backend.SwitchableAgentBackend

data class RightDockPlacement(
    val offsetXDp: Int = RIGHT_DOCK_GAP_DP,
    val offsetZDp: Int = RIGHT_DOCK_BASE_Z_DP,
    /** Negative Y-axis yaw (degrees) angling the right panel inward toward the user. */
    val yawDegrees: Float = RIGHT_INNER_YAW_DEG,
) {
    companion object {
        const val RIGHT_DOCK_GAP_DP = 24
        const val RIGHT_DOCK_BASE_Z_DP = 8
        const val RIGHT_INNER_YAW_DEG = -16f
        const val RIGHT_TERMINAL_WIDTH_DP = 720
        const val RIGHT_TERMINAL_HEIGHT_DP = 660
    }
}

/**
 * Right-attached Cloud Crystal `Augment` anchored to the Hub window's right edge
 * (`NormalizedPoint3D.RightFront` + `AugmentContentAlignment.CenterLeft`) and angled inward
 * toward the user (`-16°` around `NormalizedPoint3D.Left`) to form a curved panoramic cockpit arc.
 *
 * Because it is a compositor-level `Augment` of the main Hub window, it moves and rotates 1:1
 * whenever the user repositions the Hub in 3D space.
 */
@Composable
fun HubRightDockAugments(
    backend: SwitchableAgentBackend,
    contentAlpha: Float = 1f,
) {
    val deckState by TerminalDeckController.state.collectAsState()
    if (deckState.isEmpty) return

    val placement = RightDockPlacement()
    Augment(
        anchor = NormalizedPoint3D.RightFront,
        alignment = AugmentContentAlignment.CenterLeft,
        offset = DpOffset3D(placement.offsetXDp.dp, 0.dp, placement.offsetZDp.dp),
        rotation3D = Rotation3D(
            degree = placement.yawDegrees,
            axis = RotationAxis3D.Y,
            pivot = NormalizedPoint3D.Left,
        ),
        cornerRadius = 32.dp,
        enableMaterialBackground = true,
        focusable = true,
        windowSizeBehaviors = WindowSizeBehaviors.Adaptive,
    ) {
        PicoTheme {
            Box(
                modifier = Modifier
                    .width(RightDockPlacement.RIGHT_TERMINAL_WIDTH_DP.dp)
                    .height(RightDockPlacement.RIGHT_TERMINAL_HEIGHT_DP.dp)
                    .background(Color.Transparent)
                    .graphicsLayer { alpha = contentAlpha },
            ) {
                AgentDetailScreen(
                    backend = backend,
                    agentId = deckState.activeAgentId.orEmpty(),
                    enableTaskStack = true,
                    clearDeckOnDispose = false,
                    onCloseWindow = { TerminalDeckController.closeAll() },
                )
            }
        }
    }
}
