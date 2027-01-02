package com.spatialagents.app.spatial

import com.spatialagents.app.backend.AgentStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialModelsTest {

    @Test
    fun distinctPodColorsForAllAgentStates() {
        val colors = AgentStatus.entries.map { SpatialPodStyle.ringColorFor(it) }
        assertEquals(AgentStatus.entries.size, colors.toSet().size)
        assertTrue(
            SpatialPodStyle.pulseScaleFor(AgentStatus.NEEDS_APPROVAL) >
                SpatialPodStyle.pulseScaleFor(AgentStatus.IDLE)
        )
    }

    @Test
    fun windowSpacingRespectsMinimumPicoSeparation() {
        assertTrue(SpatialWindowSpacing.SIDE_GAP_DP >= SpatialWindowSpacing.MIN_PICO_WINDOW_GAP_DP)
        assertTrue(SpatialWindowSpacing.BOTTOM_GAP_DP > SpatialWindowSpacing.SIDE_GAP_DP)
    }
}
