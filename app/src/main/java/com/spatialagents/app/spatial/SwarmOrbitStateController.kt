package com.spatialagents.app.spatial

import com.spatialagents.app.backend.OrbitSlotAssignment
import com.spatialagents.app.backend.TeamOrbitHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Snapshot of the active workspace's 4-bot 3D Orbit so the embedded Hub, the freestanding
 * Volumetric Desk Orbit (`swarm_orbit_desk`), and Full Space MR Room Mode stay in live sync.
 */
data class SwarmOrbitSnapshot(
    val workspacePath: String = "~/Projects/spatial-agents",
    val workspaceName: String = "spatial-agents",
    val slots: List<OrbitSlotAssignment?> = List(TeamOrbitHelper.ORBIT_CAPACITY) { null },
    val focusedSlotIndex: Int? = null,
    val isTeamRunning: Boolean = false,
)

object SwarmOrbitStateController {
    const val ROOM_DESK_ORBIT_ANCHOR_ID = "__swarm_orbit_desk__"

    private val _snapshot = MutableStateFlow(SwarmOrbitSnapshot())
    val snapshot: StateFlow<SwarmOrbitSnapshot> = _snapshot.asStateFlow()

    fun publish(
        workspacePath: String,
        workspaceName: String,
        slots: List<OrbitSlotAssignment?>,
        focusedSlotIndex: Int?,
        isTeamRunning: Boolean,
    ) {
        _snapshot.value = SwarmOrbitSnapshot(
            workspacePath = workspacePath,
            workspaceName = workspaceName,
            slots = slots,
            focusedSlotIndex = focusedSlotIndex,
            isTeamRunning = isTeamRunning,
        )
    }

    /**
     * Pure-Kotlin helper deciding if a drag starting inside the 3D Orbit Stage has pulled far
     * enough outward (or outside the stage bounds) to detach the orbit onto the user's desktop.
     */
    fun shouldDetachOrbitToDesk(
        dragDeltaX: Float,
        dragDeltaY: Float,
        outsideStageBounds: Boolean,
        thresholdPx: Float = 88f,
    ): Boolean {
        val distSq = dragDeltaX * dragDeltaX + dragDeltaY * dragDeltaY
        return outsideStageBounds || distSq >= thresholdPx * thresholdPx
    }
}
