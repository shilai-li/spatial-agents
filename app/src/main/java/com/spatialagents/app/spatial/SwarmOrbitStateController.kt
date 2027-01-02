package com.spatialagents.app.spatial

import com.spatialagents.app.backend.AgentRuntimeOption
import com.spatialagents.app.backend.KanbanStageCounts
import com.spatialagents.app.backend.OrbitSlotAssignment
import com.spatialagents.app.backend.TeamOrbitHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

data class SlotRuntimeSwitchRequest(
    val seq: Long,
    val workspacePath: String,
    val slotIndex: Int,
    val newRuntime: AgentRuntimeOption,
    val fromRuntime: AgentRuntimeOption? = null,
)

/**
 * Snapshot of the active workspace's 4-bot 3D Orbit so the embedded Hub and the freestanding
 * Volumetric Desk Orbit (`swarm_orbit_desk`) stay in live sync.
 */
data class SwarmOrbitSnapshot(
    val workspacePath: String = "~/Projects/spatial-agents",
    val workspaceName: String = "spatial-agents",
    val slots: List<OrbitSlotAssignment?> = List(TeamOrbitHelper.ORBIT_CAPACITY) { null },
    val focusedSlotIndex: Int? = null,
    val isTeamRunning: Boolean = false,
    val kanbanCounts: KanbanStageCounts = KanbanStageCounts(),
)

object SwarmOrbitStateController {
    private val _snapshot = MutableStateFlow(SwarmOrbitSnapshot())
    val snapshot: StateFlow<SwarmOrbitSnapshot> = _snapshot.asStateFlow()

    private val switchSeq = AtomicLong(0L)
    private val _runtimeSwitchRequest = MutableStateFlow<SlotRuntimeSwitchRequest?>(null)
    val runtimeSwitchRequest: StateFlow<SlotRuntimeSwitchRequest?> = _runtimeSwitchRequest.asStateFlow()

    fun publish(
        workspacePath: String,
        workspaceName: String,
        slots: List<OrbitSlotAssignment?>,
        focusedSlotIndex: Int?,
        isTeamRunning: Boolean,
        kanbanCounts: KanbanStageCounts = KanbanStageCounts(),
    ) {
        _snapshot.value = SwarmOrbitSnapshot(
            workspacePath = workspacePath,
            workspaceName = workspaceName,
            slots = slots,
            focusedSlotIndex = focusedSlotIndex,
            isTeamRunning = isTeamRunning,
            kanbanCounts = kanbanCounts,
        )
    }

    /**
     * Switches a slot's CLI runtime immediately in the shared snapshot and emits a sync request
     * so both Desk Orbit and the main Hub stay in lockstep.
     */
    fun requestSlotRuntimeSwitch(slotIndex: Int, newRuntime: AgentRuntimeOption) {
        val cur = _snapshot.value
        if (slotIndex !in cur.slots.indices) return
        val updatedSlots = cur.slots.mapIndexed { idx, slot ->
            if (idx == slotIndex && slot != null) {
                slot.copy(runtime = newRuntime, provider = null, model = null)
            } else {
                slot
            }
        }
        _snapshot.value = cur.copy(slots = updatedSlots)
        _runtimeSwitchRequest.value = SlotRuntimeSwitchRequest(
            seq = switchSeq.incrementAndGet(),
            workspacePath = cur.workspacePath,
            slotIndex = slotIndex,
            newRuntime = newRuntime,
            fromRuntime = null,
        )
    }

    /**
     * Atomically migrates every occupied orbit slot currently using [fromRuntime] onto [toRuntime]
     * and emits a single synchronized switch request so Hub and Desk stay in lockstep.
     */
    fun requestRuntimeMigration(
        fromRuntime: AgentRuntimeOption,
        toRuntime: AgentRuntimeOption,
    ): Int {
        if (fromRuntime == toRuntime) return 0
        val cur = _snapshot.value
        var migrated = 0
        val updatedSlots = cur.slots.map { slot ->
            if (slot != null && slot.runtime == fromRuntime) {
                migrated++
                slot.copy(runtime = toRuntime, provider = null, model = null)
            } else {
                slot
            }
        }
        _snapshot.value = cur.copy(slots = updatedSlots)
        _runtimeSwitchRequest.value = SlotRuntimeSwitchRequest(
            seq = switchSeq.incrementAndGet(),
            workspacePath = cur.workspacePath,
            slotIndex = -1,
            newRuntime = toRuntime,
            fromRuntime = fromRuntime,
        )
        return migrated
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
