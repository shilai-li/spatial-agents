package com.spatialagents.app.spatial

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PinnedAnchorStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun pinPersistReloadUnpinAndClearAll() {
        val file = File(tempFolder.root, "pinned_anchors.json")
        val store = PinnedAnchorStore(file)

        assertTrue(store.loadAll().isEmpty())

        val rec1 = PinnedAgentAnchor(
            agentId = "agent-refactor",
            anchorUuid = "11111111-1111-1111-1111-111111111111",
            surfaceLabel = "Wall",
            pinnedAtMs = 1_700_000_000_000L,
        )
        val rec2 = PinnedAgentAnchor(
            agentId = "agent-deploy",
            anchorUuid = "22222222-2222-2222-2222-222222222222",
            surfaceLabel = "Desk / Table",
            pinnedAtMs = 1_700_000_001_000L,
        )

        store.pin(rec1)
        store.pin(rec2)

        // Reload from a fresh store instance backed by the same file
        val reloaded = PinnedAnchorStore(file)
        assertEquals(2, reloaded.loadAll().size)
        assertEquals(rec1.anchorUuid, reloaded.findByAgent("agent-refactor")?.anchorUuid)
        assertEquals("agent-deploy", reloaded.findByUuid(rec2.anchorUuid)?.agentId)

        // Re-pinning the same agent replaces its previous anchor UUID cleanly
        val rec1Updated = rec1.copy(anchorUuid = "33333333-3333-3333-3333-333333333333")
        reloaded.pin(rec1Updated)
        assertEquals(2, reloaded.loadAll().size)
        assertEquals(rec1Updated.anchorUuid, reloaded.findByAgent("agent-refactor")?.anchorUuid)
        assertNull(reloaded.findByUuid(rec1.anchorUuid))

        // Unpin single agent
        val (removed, remaining) = reloaded.unpinAgent("agent-refactor")
        assertNotNull(removed)
        assertEquals(1, remaining.size)
        assertNull(reloaded.findByAgent("agent-refactor"))

        // Clear all
        val cleared = reloaded.clearAll()
        assertEquals(1, cleared.size)
        assertTrue(reloaded.loadAll().isEmpty())
    }
}
