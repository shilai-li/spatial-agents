package com.spatialagents.app.spatial

import com.spatialagents.app.ui.InspectorTerminalTab
import com.spatialagents.app.ui.TerminalDeckStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialExperienceUpgradeTest {

    @Test
    fun botEntityHitHelperResolvesOrchestratorAndSlots() {
        assertEquals(-1, BotEntityHitHelper.resolveSlotFromEntityName(BotEntityHitHelper.ORCHESTRATOR_ENTITY_NAME))
        for (idx in 0..3) {
            val name = BotEntityHitHelper.entityNameForSlot(idx)
            assertEquals(idx, BotEntityHitHelper.resolveSlotFromEntityName(name))
        }
        assertNull(BotEntityHitHelper.resolveSlotFromEntityName("orbit_bot_slot_9"))
        assertNull(BotEntityHitHelper.resolveSlotFromEntityName("ripple_base_dish"))
        assertNull(BotEntityHitHelper.resolveSlotFromEntityName(null))
    }

    @Test
    fun alertCuePaletteDefinesAllSpatialSoundAssets() {
        val cues = AlertCue.entries
        assertEquals(6, cues.size)
        for (cue in cues) {
            assertTrue(cue.assetPath.startsWith("audio/"))
            assertTrue(cue.assetPath.endsWith(".wav"))
            assertTrue(cue.defaultVolume in 0.1f..1.0f)
        }
    }

    @Test
    fun terminalDeckStorePropagatesAndConsumesPreferredTab() {
        val store = TerminalDeckStore()
        store.open("agent-1", preferredTab = InspectorTerminalTab.CHANGES_DIFF)
        assertEquals("agent-1", store.state.value.activeAgentId)
        assertEquals(InspectorTerminalTab.CHANGES_DIFF, store.state.value.preferredTab)

        store.consumePreferredTab()
        assertNull(store.state.value.preferredTab)
    }
}
