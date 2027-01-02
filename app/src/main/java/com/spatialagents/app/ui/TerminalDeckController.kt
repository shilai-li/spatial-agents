package com.spatialagents.app.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class InspectorTerminalTab {
    LIVE_TERMINAL,
    CHANGES_DIFF,
    TIMELINE,
    FULL_HISTORY,
}

/**
 * State for the single reused right-side Terminal window's iOS-style Task Stack.
 */
data class TerminalDeckState(
    /** Open terminal agent IDs, newest opened first (front of the stack). */
    val openAgentIds: List<String> = emptyList(),
    /** Currently focused terminal agent ID. */
    val activeAgentId: String? = null,
    /** Whether the iOS-style fanned card stack overview is currently open. */
    val isStackViewOpen: Boolean = false,
    /** Preferred inspector tab requested by caller (e.g. voice "Show diff" -> CHANGES_DIFF). */
    val preferredTab: InspectorTerminalTab? = null,
) {
    val count: Int get() = openAgentIds.size
    val isEmpty: Boolean get() = openAgentIds.isEmpty()
}

/**
 * Pure state machine managing stacked agent terminals inside a single right-side
 * `WindowContainer` (`tag = SpatialWindows.TERMINAL_DECK_TAG`), preventing multiple
 * terminal windows from piling up on top of each other in 3D space.
 */
class TerminalDeckStore {
    private val _state = MutableStateFlow(TerminalDeckState())
    val state: StateFlow<TerminalDeckState> = _state.asStateFlow()

    /**
     * Opens [agentId] in the terminal deck and focuses it, closing Stack View.
     * Newly opened agents are added at the front of the stack (index 0); already-open
     * agents stay in place so switcher pills do not jump unexpectedly.
     */
    fun open(agentId: String, preferredTab: InspectorTerminalTab? = null) {
        val cleanId = agentId.trim()
        if (cleanId.isEmpty()) return
        _state.update { current ->
            val updatedIds = if (cleanId in current.openAgentIds) {
                current.openAgentIds
            } else {
                listOf(cleanId) + current.openAgentIds
            }
            current.copy(
                openAgentIds = updatedIds,
                activeAgentId = cleanId,
                isStackViewOpen = false,
                preferredTab = preferredTab,
            )
        }
    }

    fun consumePreferredTab() {
        _state.update { if (it.preferredTab != null) it.copy(preferredTab = null) else it }
    }

    /**
     * Focuses [agentId] from the switcher strip or iOS Stack View and exits Stack View.
     */
    fun select(agentId: String) {
        val cleanId = agentId.trim()
        if (cleanId.isEmpty()) return
        _state.update { current ->
            val updatedIds = if (cleanId in current.openAgentIds) {
                current.openAgentIds
            } else {
                listOf(cleanId) + current.openAgentIds
            }
            current.copy(
                openAgentIds = updatedIds,
                activeAgentId = cleanId,
                isStackViewOpen = false,
            )
        }
    }

    /**
     * Toggles the iOS-style fanned Task Stack view.
     */
    fun toggleStackView() {
        _state.update { current ->
            if (current.openAgentIds.isEmpty()) {
                current.copy(isStackViewOpen = false)
            } else {
                current.copy(isStackViewOpen = !current.isStackViewOpen)
            }
        }
    }

    fun setStackViewOpen(open: Boolean) {
        _state.update { current ->
            current.copy(isStackViewOpen = open && current.openAgentIds.isNotEmpty())
        }
    }

    /**
     * Dismisses a single terminal card from the deck.
     *
     * @return `true` if the deck is now empty (caller should close the Terminal window).
     */
    fun dismiss(agentId: String): Boolean {
        var nowEmpty = false
        _state.update { current ->
            val idx = current.openAgentIds.indexOf(agentId)
            if (idx < 0) {
                nowEmpty = current.openAgentIds.isEmpty()
                return@update current
            }
            val remaining = current.openAgentIds.toMutableList().apply { removeAt(idx) }
            if (remaining.isEmpty()) {
                nowEmpty = true
                TerminalDeckState()
            } else {
                val nextActive = if (current.activeAgentId == agentId) {
                    remaining[idx.coerceAtMost(remaining.lastIndex)]
                } else {
                    current.activeAgentId
                }
                nowEmpty = false
                current.copy(
                    openAgentIds = remaining,
                    activeAgentId = nextActive,
                )
            }
        }
        return nowEmpty
    }

    /**
     * Removes any agent IDs that are no longer live in the backend.
     *
     * @return `true` if all previously open terminals disappeared (deck became empty).
     */
    fun pruneMissing(liveAgentIds: Set<String>): Boolean {
        var becameEmpty = false
        _state.update { current ->
            if (current.openAgentIds.isEmpty()) return@update current
            val filtered = current.openAgentIds.filter { it in liveAgentIds }
            if (filtered.size == current.openAgentIds.size) {
                return@update current
            }
            if (filtered.isEmpty()) {
                becameEmpty = true
                TerminalDeckState()
            } else {
                val nextActive = if (current.activeAgentId in filtered) {
                    current.activeAgentId
                } else {
                    filtered.first()
                }
                current.copy(
                    openAgentIds = filtered,
                    activeAgentId = nextActive,
                )
            }
        }
        return becameEmpty
    }

    /**
     * Closes every stacked terminal and resets the deck.
     */
    fun closeAll() {
        _state.value = TerminalDeckState()
    }
}

/**
 * Process-wide singleton terminal deck shared between Hub / Desk Orbit / Room Mode launchers
 * and the single right-side [AgentDetailScreen] window container.
 */
object TerminalDeckController {
    private val store = TerminalDeckStore()

    val state: StateFlow<TerminalDeckState> get() = store.state

    fun open(agentId: String, preferredTab: InspectorTerminalTab? = null) =
        store.open(agentId, preferredTab)

    fun consumePreferredTab() = store.consumePreferredTab()

    fun select(agentId: String) = store.select(agentId)

    fun toggleStackView() = store.toggleStackView()

    fun setStackViewOpen(open: Boolean) = store.setStackViewOpen(open)

    fun dismiss(agentId: String): Boolean = store.dismiss(agentId)

    fun pruneMissing(liveAgentIds: Set<String>): Boolean = store.pruneMissing(liveAgentIds)

    fun closeAll() = store.closeAll()
}
