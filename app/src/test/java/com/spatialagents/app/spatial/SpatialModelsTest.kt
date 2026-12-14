package com.spatialagents.app.spatial

import com.spatialagents.app.backend.AgentStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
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
    fun classifiesSupportedPinSurfacesAndRejectsFloorCeiling() {
        assertEquals(PinSurfaceKind.WALL, SpatialPlacementHelper.classifySurface("WALL", "VERTICAL"))
        assertEquals(PinSurfaceKind.TABLE, SpatialPlacementHelper.classifySurface("TABLE", "HORIZONTAL_UPWARD"))
        assertEquals(PinSurfaceKind.SCREEN, SpatialPlacementHelper.classifySurface("SCREEN", "VERTICAL"))
        assertEquals(PinSurfaceKind.WALL, SpatialPlacementHelper.classifySurface("UNKNOWN", "VERTICAL"))
        assertEquals(PinSurfaceKind.TABLE, SpatialPlacementHelper.classifySurface("UNKNOWN", "HORIZONTAL_UPWARD"))

        assertNull(SpatialPlacementHelper.classifySurface("FLOOR", "HORIZONTAL_UPWARD"))
        assertNull(SpatialPlacementHelper.classifySurface("CEILING", "HORIZONTAL_DOWNWARD"))
    }

    @Test
    fun computesWallAndDeskPinOffsetsWithoutClipping() {
        val wall = DetectedSurfaceInfo(
            uuid = "wall-1",
            surfaceKind = PinSurfaceKind.WALL,
            isHorizontal = false,
            widthMeters = 3.0f,
            heightMeters = 2.4f,
            center = Vec3f(0f, 1.5f, -2.0f),
        )
        val wallPos = SpatialPlacementHelper.computePinPosition(wall)
        assertEquals(0f, wallPos.x, 1e-4f)
        assertEquals(1.5f, wallPos.y, 1e-4f)
        assertEquals(-2.0f + SpatialPlacementHelper.WALL_SURFACE_OFFSET_METERS, wallPos.z, 1e-4f)

        val desk = DetectedSurfaceInfo(
            uuid = "desk-1",
            surfaceKind = PinSurfaceKind.TABLE,
            isHorizontal = true,
            widthMeters = 1.4f,
            heightMeters = 0.7f,
            center = Vec3f(0.2f, 0.75f, -1.2f),
        )
        val deskPos = SpatialPlacementHelper.computePinPosition(desk)
        assertEquals(0.2f, deskPos.x, 1e-4f)
        assertEquals(0.75f + SpatialPlacementHelper.DESK_SURFACE_OFFSET_METERS, deskPos.y, 1e-4f)
        assertEquals(-1.2f, deskPos.z, 1e-4f)
    }

    @Test
    fun fallbackPositionsStaggerAcrossMultiplePins() {
        val p0 = SpatialPlacementHelper.computeFallbackPosition(0)
        val p1 = SpatialPlacementHelper.computeFallbackPosition(1)
        val p2 = SpatialPlacementHelper.computeFallbackPosition(2)
        assertNotEquals(p0.x, p1.x)
        assertNotEquals(p1.x, p2.x)
    }
}
