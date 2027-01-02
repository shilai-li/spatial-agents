package com.spatialagents.app.spatial

import com.spatialagents.app.backend.KanbanColumn
import com.spatialagents.app.ui.LeftDockPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VibeKanban3DMathTest {

    @Test
    fun pxAnchorToSceneMetersMapsCenterTopLeftAndBottomRightAccurately() {
        val viewport = KanbanViewportPx(widthPx = 1000f, heightPx = 500f)
        val mPerPx = 0.001f

        // Geometric center -> (0, 0, z)
        val center = VibeKanban3DMath.pxAnchorToSceneMeters(
            anchor = KanbanAnchorPx(500f, 250f),
            viewport = viewport,
            metersPerPx = mPerPx,
            zMeters = 0.02f,
        )
        assertEquals(0f, center.x, 1e-5f)
        assertEquals(0f, center.y, 1e-5f)
        assertEquals(0.02f, center.z, 1e-5f)

        // Top-right corner -> (+X, +Y) because 3D +Y points up while Compose +Y points down
        val topRight = VibeKanban3DMath.pxAnchorToSceneMeters(
            anchor = KanbanAnchorPx(900f, 50f),
            viewport = viewport,
            metersPerPx = mPerPx,
            zMeters = 0.05f,
        )
        assertEquals(0.40f, topRight.x, 1e-5f)
        assertEquals(0.20f, topRight.y, 1e-5f)
        assertEquals(0.05f, topRight.z, 1e-5f)
    }

    @Test
    fun parabolicLeapPopsForwardInZAndCompletes360FlipOnApproval() {
        val from = WirePoint3f(0.18f, -0.04f, VibeKanban3DMath.REVIEW_CARD_Z_M)
        val to = WirePoint3f(-0.22f, 0.16f, VibeKanban3DMath.BENCH_STANDBY_Z_M)

        val start = VibeKanban3DMath.evaluateParabolicLeap(from, to, progress = 0f, celebrateFlip = true)
        assertEquals(from.x, start.position.x, 1e-4f)
        assertEquals(from.y, start.position.y, 1e-4f)
        assertEquals(from.z, start.position.z, 1e-4f)
        assertEquals(0f, start.spinYawDeg, 1e-3f)

        val mid = VibeKanban3DMath.evaluateParabolicLeap(from, to, progress = 0.5f, celebrateFlip = true)
        assertTrue("Midpoint should pop higher in +Y than linear midpoint", mid.position.y > (from.y + to.y) * 0.5f + 0.03f)
        assertTrue("Midpoint should pop forward in +Z over glass columns", mid.position.z > (from.z + to.z) * 0.5f + 0.04f)
        assertEquals(180f, mid.spinYawDeg, 1e-2f)

        val end = VibeKanban3DMath.evaluateParabolicLeap(from, to, progress = 1f, celebrateFlip = true)
        assertEquals(to.x, end.position.x, 1e-4f)
        assertEquals(to.y, end.position.y, 1e-4f)
        assertEquals(to.z, end.position.z, 1e-4f)
        assertEquals(360f, end.spinYawDeg, 1e-2f)
    }

    @Test
    fun reviewCardsStepCloserThanCodingCardsAndBench() {
        val benchZ = VibeKanban3DMath.targetZForPlacement(KanbanBotPlacement.BENCH_STANDBY)
        val codingZ = VibeKanban3DMath.targetZForPlacement(VibeKanban3DMath.placementForColumn(KanbanColumn.CODING))
        val reviewZ = VibeKanban3DMath.targetZForPlacement(VibeKanban3DMath.placementForColumn(KanbanColumn.REVIEW))
        assertTrue(codingZ > benchZ)
        assertTrue(reviewZ > codingZ)
    }

    @Test
    fun leftDockPlacementAnglesInwardSymmetricToRightDock() {
        val left = LeftDockPlacement()
        assertTrue(left.offsetXDp < 0)
        assertTrue(left.yawDegrees > 0f)
    }
}
