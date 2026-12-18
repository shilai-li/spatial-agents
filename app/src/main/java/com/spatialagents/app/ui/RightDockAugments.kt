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
import androidx.compose.ui.unit.Dp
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class RightDockPanel {
    TERMINAL,
    QUOTA,
}

data class RightDockPlacement(
    val offsetXDp: Int,
    val offsetZDp: Int,
    /** Negative Y-axis yaw (degrees) angling the right panel inward toward the user. */
    val yawDegrees: Float,
)

data class RightDockState(
    val isQuotaOpen: Boolean = false,
    /** Open right-side panels ordered left-to-right from the Hub's right edge. */
    val panelOrder: List<RightDockPanel> = emptyList(),
)

/**
 * Pure state machine coordinating right-side Hub-attached Cloud Crystal `Augment` panels
 * (Live Terminal Task Stack & Account Quota) so they never overlap each other and always
 * move/rotate 1:1 with the main Hub window.
 */
class RightDockStore {
    private val _state = MutableStateFlow(RightDockState())
    val state: StateFlow<RightDockState> = _state.asStateFlow()

    fun onTerminalOpened() {
        _state.update { current ->
            val order = if (RightDockPanel.TERMINAL in current.panelOrder) {
                current.panelOrder
            } else {
                current.panelOrder + RightDockPanel.TERMINAL
            }
            current.copy(panelOrder = order)
        }
    }

    fun onTerminalClosed() {
        _state.update { current ->
            current.copy(panelOrder = current.panelOrder.filterNot { it == RightDockPanel.TERMINAL })
        }
    }

    fun openQuota() {
        _state.update { current ->
            val order = if (RightDockPanel.QUOTA in current.panelOrder) {
                current.panelOrder
            } else {
                current.panelOrder + RightDockPanel.QUOTA
            }
            current.copy(isQuotaOpen = true, panelOrder = order)
        }
    }

    fun toggleQuota() {
        if (_state.value.isQuotaOpen) closeQuota() else openQuota()
    }

    fun closeQuota() {
        _state.update { current ->
            current.copy(
                isQuotaOpen = false,
                panelOrder = current.panelOrder.filterNot { it == RightDockPanel.QUOTA },
            )
        }
    }

    fun computePlacement(
        panel: RightDockPanel,
        isTerminalOpen: Boolean,
        gapDp: Int = RIGHT_DOCK_GAP_DP,
        baseZDp: Int = RIGHT_DOCK_BASE_Z_DP,
        terminalWidthDp: Int = RIGHT_TERMINAL_WIDTH_DP,
        quotaWidthDp: Int = RIGHT_QUOTA_WIDTH_DP,
        innerYawDegrees: Float = RIGHT_INNER_YAW_DEG,
        outerYawDegrees: Float = RIGHT_OUTER_YAW_DEG,
    ): RightDockPlacement {
        val activeOrder = buildList {
            for (p in _state.value.panelOrder) {
                if (p == RightDockPanel.TERMINAL && isTerminalOpen) add(p)
                if (p == RightDockPanel.QUOTA && _state.value.isQuotaOpen) add(p)
            }
            if (isTerminalOpen && RightDockPanel.TERMINAL !in this) add(RightDockPanel.TERMINAL)
            if (_state.value.isQuotaOpen && RightDockPanel.QUOTA !in this) add(RightDockPanel.QUOTA)
        }
        var cursorX = gapDp.toDouble()
        var cursorZ = baseZDp.toDouble()
        for ((index, p) in activeOrder.withIndex()) {
            val yawDeg = if (index == 0) innerYawDegrees else outerYawDegrees
            if (p == panel) {
                return RightDockPlacement(
                    offsetXDp = cursorX.roundToInt(),
                    offsetZDp = cursorZ.roundToInt(),
                    yawDegrees = yawDeg,
                )
            }
            val panelWidth = when (p) {
                RightDockPanel.TERMINAL -> terminalWidthDp
                RightDockPanel.QUOTA -> quotaWidthDp
            }
            // Advance along the rotated panel's tangent so the next panel continues the curved arc seamlessly
            val inwardRad = kotlin.math.abs(yawDeg.toDouble()) * PI / 180.0
            val span = (panelWidth + gapDp).toDouble()
            cursorX += span * cos(inwardRad)
            cursorZ += span * sin(inwardRad)
        }
        return RightDockPlacement(
            offsetXDp = gapDp,
            offsetZDp = baseZDp,
            yawDegrees = innerYawDegrees,
        )
    }

    companion object {
        const val RIGHT_DOCK_GAP_DP = 24
        const val RIGHT_DOCK_BASE_Z_DP = 8
        const val RIGHT_INNER_YAW_DEG = -16f
        const val RIGHT_OUTER_YAW_DEG = -28f
        const val RIGHT_TERMINAL_WIDTH_DP = 720
        const val RIGHT_TERMINAL_HEIGHT_DP = 660
        const val RIGHT_QUOTA_WIDTH_DP = 500
        const val RIGHT_QUOTA_HEIGHT_DP = 576
    }
}

object RightDockController {
    private val store = RightDockStore()
    val state: StateFlow<RightDockState> get() = store.state

    fun onTerminalOpened() = store.onTerminalOpened()
    fun onTerminalClosed() = store.onTerminalClosed()
    fun openQuota() = store.openQuota()
    fun toggleQuota() = store.toggleQuota()
    fun closeQuota() = store.closeQuota()
    fun computePlacement(panel: RightDockPanel, isTerminalOpen: Boolean): RightDockPlacement =
        store.computePlacement(panel = panel, isTerminalOpen = isTerminalOpen)
}

/**
 * Right-attached Cloud Crystal `Augment`s anchored to the Hub window's right edge
 * (`NormalizedPoint3D.RightFront` + `AugmentContentAlignment.CenterLeft`) and angled inward
 * toward the user around `NormalizedPoint3D.Left` to form a curved panoramic cockpit arc.
 *
 * Because these panels are compositor-level `Augment`s of the main Hub window, they follow
 * the main window's position and orientation 1:1 whenever the user drags or moves the Hub
 * in 3D space — matching the left-attached [DemoShowcaseAugment] and bottom [HubControlAugment].
 */
@Composable
fun HubRightDockAugments(
    backend: SwitchableAgentBackend,
    contentAlpha: Float = 1f,
) {
    val deckState by TerminalDeckController.state.collectAsState()
    val dockState by RightDockController.state.collectAsState()
    val isTerminalOpen = !deckState.isEmpty

    if (isTerminalOpen) {
        val placement = RightDockController.computePlacement(
            panel = RightDockPanel.TERMINAL,
            isTerminalOpen = true,
        )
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
                        .width(RightDockStore.RIGHT_TERMINAL_WIDTH_DP.dp)
                        .height(RightDockStore.RIGHT_TERMINAL_HEIGHT_DP.dp)
                        .background(Color.Transparent)
                        .graphicsLayer { alpha = contentAlpha },
                ) {
                    AgentDetailScreen(
                        backend = backend,
                        agentId = deckState.activeAgentId.orEmpty(),
                        enableTaskStack = true,
                        clearDeckOnDispose = false,
                        onCloseWindow = {
                            TerminalDeckController.closeAll()
                            RightDockController.onTerminalClosed()
                        },
                    )
                }
            }
        }
    }

    if (dockState.isQuotaOpen) {
        val placement = RightDockController.computePlacement(
            panel = RightDockPanel.QUOTA,
            isTerminalOpen = isTerminalOpen,
        )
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
            focusable = false,
            windowSizeBehaviors = WindowSizeBehaviors.Adaptive,
        ) {
            PicoTheme {
                Box(
                    modifier = Modifier
                        .width(RightDockStore.RIGHT_QUOTA_WIDTH_DP.dp)
                        .height(RightDockStore.RIGHT_QUOTA_HEIGHT_DP.dp)
                        .background(Color.Transparent)
                        .graphicsLayer { alpha = contentAlpha },
                ) {
                    AccountQuotaScreen(
                        backend = backend,
                        onCloseWindow = { RightDockController.closeQuota() },
                    )
                }
            }
        }
    }
}
