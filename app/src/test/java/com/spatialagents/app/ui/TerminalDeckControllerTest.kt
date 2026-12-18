package com.spatialagents.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalDeckControllerTest {

    @Test
    fun openDeduplicatesAndPlacesNewestAtFront() {
        val deck = TerminalDeckStore()

        deck.open("agent-a")
        deck.open("agent-b")
        deck.open("agent-c")

        assertEquals(listOf("agent-c", "agent-b", "agent-a"), deck.state.value.openAgentIds)
        assertEquals("agent-c", deck.state.value.activeAgentId)
        assertFalse(deck.state.value.isStackViewOpen)

        // Re-opening an existing agent focuses it without creating duplicates or reshuffling
        deck.toggleStackView()
        assertTrue(deck.state.value.isStackViewOpen)

        deck.open("agent-a")
        assertEquals(listOf("agent-c", "agent-b", "agent-a"), deck.state.value.openAgentIds)
        assertEquals("agent-a", deck.state.value.activeAgentId)
        assertFalse(deck.state.value.isStackViewOpen)
    }

    @Test
    fun selectSwitchesActiveCardAndExitsStackView() {
        val deck = TerminalDeckStore()
        deck.open("agent-1")
        deck.open("agent-2")
        deck.toggleStackView()
        assertTrue(deck.state.value.isStackViewOpen)

        deck.select("agent-1")
        assertEquals("agent-1", deck.state.value.activeAgentId)
        assertFalse(deck.state.value.isStackViewOpen)
        assertEquals(listOf("agent-2", "agent-1"), deck.state.value.openAgentIds)
    }

    @Test
    fun dismissMovesFocusToNeighborAndSignalsWhenEmpty() {
        val deck = TerminalDeckStore()
        deck.open("agent-1")
        deck.open("agent-2")
        deck.open("agent-3") // stack: [3, 2, 1], active: 3

        // Dismiss non-active card keeps active unchanged
        assertFalse(deck.dismiss("agent-1"))
        assertEquals(listOf("agent-3", "agent-2"), deck.state.value.openAgentIds)
        assertEquals("agent-3", deck.state.value.activeAgentId)

        // Dismiss active card moves focus to neighbor
        assertFalse(deck.dismiss("agent-3"))
        assertEquals(listOf("agent-2"), deck.state.value.openAgentIds)
        assertEquals("agent-2", deck.state.value.activeAgentId)

        // Dismiss last card empties deck and returns true
        assertTrue(deck.dismiss("agent-2"))
        assertTrue(deck.state.value.isEmpty)
        assertNull(deck.state.value.activeAgentId)
        assertFalse(deck.state.value.isStackViewOpen)
    }

    @Test
    fun closeAllClearsEveryStackedTerminal() {
        val deck = TerminalDeckStore()
        deck.open("a")
        deck.open("b")
        deck.toggleStackView()

        deck.closeAll()
        assertTrue(deck.state.value.isEmpty)
        assertNull(deck.state.value.activeAgentId)
        assertFalse(deck.state.value.isStackViewOpen)
    }

    @Test
    fun pruneMissingDropsClosedAgentsAndSignalsWhenDeckEmpties() {
        val deck = TerminalDeckStore()
        deck.open("a")
        deck.open("b")
        deck.open("c") // active: c

        assertFalse(deck.pruneMissing(setOf("a", "b")))
        assertEquals(listOf("b", "a"), deck.state.value.openAgentIds)
        assertEquals("b", deck.state.value.activeAgentId)

        assertTrue(deck.pruneMissing(setOf("other")))
        assertTrue(deck.state.value.isEmpty)
        assertNull(deck.state.value.activeAgentId)
    }

    @Test
    fun blankAgentIdIsIgnored() {
        val deck = TerminalDeckStore()
        deck.open("   ")
        assertTrue(deck.state.value.isEmpty)
        deck.toggleStackView()
        assertFalse(deck.state.value.isStackViewOpen)
    }

    @Test
    fun rightDockChainsTerminalAndQuotaAlongCurvedArc() {
        val dock = RightDockStore()
        val gap = RightDockStore.RIGHT_DOCK_GAP_DP
        val baseZ = RightDockStore.RIGHT_DOCK_BASE_Z_DP

        // Single Terminal sits at 24dp right of Hub angled -16° inward toward the user
        dock.onTerminalOpened()
        val t1 = dock.computePlacement(RightDockPanel.TERMINAL, isTerminalOpen = true)
        assertEquals(gap, t1.offsetXDp)
        assertEquals(baseZ, t1.offsetZDp)
        assertEquals(RightDockStore.RIGHT_INNER_YAW_DEG, t1.yawDegrees, 0.001f)

        // Opening Quota second continues along the curved arc (+X cos, +Z sin) and angles further inward (-28°)
        dock.openQuota()
        val q2 = dock.computePlacement(RightDockPanel.QUOTA, isTerminalOpen = true)
        assertTrue(q2.offsetXDp > gap + 680)
        assertTrue(q2.offsetZDp > baseZ + 180)
        assertEquals(RightDockStore.RIGHT_OUTER_YAW_DEG, q2.yawDegrees, 0.001f)

        // Closing Terminal slides Quota smoothly back to 24dp / -16° right of Hub
        dock.onTerminalClosed()
        val q1 = dock.computePlacement(RightDockPanel.QUOTA, isTerminalOpen = false)
        assertEquals(gap, q1.offsetXDp)
        assertEquals(baseZ, q1.offsetZDp)
        assertEquals(RightDockStore.RIGHT_INNER_YAW_DEG, q1.yawDegrees, 0.001f)

        // Re-opening Terminal places it on the outer arc past Quota
        dock.onTerminalOpened()
        val t2 = dock.computePlacement(RightDockPanel.TERMINAL, isTerminalOpen = true)
        assertTrue(t2.offsetXDp > gap + 480)
        assertTrue(t2.offsetZDp > baseZ + 120)
        assertEquals(RightDockStore.RIGHT_OUTER_YAW_DEG, t2.yawDegrees, 0.001f)
    }
}
