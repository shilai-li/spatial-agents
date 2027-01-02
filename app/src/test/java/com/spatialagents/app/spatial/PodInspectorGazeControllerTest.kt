package com.spatialagents.app.spatial

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PodInspectorGazeControllerTest {

    @Test
    fun gazeDwellOnInspectOpensInspectorAndResetsProgress() {
        var state = PodInspectorGazeState(
            gazeOpenDwellMs = 450L,
            autoHideTimeoutMs = 6_000L,
        )
        assertFalse(state.isOpen)

        state = state.withGazeSignals(gazingInspect = true)
        state = state.tick(200L)
        assertFalse(state.isOpen)
        assertTrue(state.gazeOpenProgress > 0.4f)

        state = state.tick(300L)
        assertTrue(state.isOpen)
        assertEquals(0f, state.gazeOpenProgress, 1e-4f)
    }

    @Test
    fun briefGlanceAwayCancelsGazeOpenDwell() {
        var state = PodInspectorGazeState(gazeOpenDwellMs = 450L)
        state = state.withGazeSignals(gazingInspect = true).tick(300L)
        assertFalse(state.isOpen)

        state = state.withGazeSignals(gazingInspect = false).tick(300L)
        assertFalse(state.isOpen)
        assertEquals(0L, state.dwellElapsedMs)
    }

    @Test
    fun autoHidesAfterLookingAwayAndResetsWhenWatchingOrTyping() {
        var state = PodInspectorGazeState(autoHideTimeoutMs = 6_000L).openManually()
        assertTrue(state.isOpen)

        // Look away for 3 seconds -> still open, countdown shows 3s
        state = state.tick(3_000L)
        assertTrue(state.isOpen)
        assertEquals(3, state.remainingAutoHideSeconds)

        // Look at inspector -> countdown pauses & resets
        state = state.withGazeSignals(gazingInspector = true).tick(5_000L)
        assertTrue(state.isOpen)
        assertNull(state.remainingAutoHideSeconds)

        // Look away, then focus prompt input -> stays open
        state = state.withGazeSignals(gazingInspector = false, promptFocused = true).tick(10_000L)
        assertTrue(state.isOpen)
        assertNull(state.remainingAutoHideSeconds)

        // Release prompt focus and look away for full 6s -> auto-hides
        state = state.withGazeSignals(promptFocused = false).tick(6_000L)
        assertFalse(state.isOpen)
    }

    @Test
    fun pinnedInspectorDoesNotAutoHideWhenLookingAway() {
        var state = PodInspectorGazeState(autoHideTimeoutMs = 6_000L)
            .openManually()
            .togglePinned()

        state = state.tick(30_000L)
        assertTrue(state.isOpen)
        assertNull(state.remainingAutoHideSeconds)

        // Unpin and look away -> auto-hides after timeout
        state = state.togglePinned().tick(6_000L)
        assertFalse(state.isOpen)
    }
}
