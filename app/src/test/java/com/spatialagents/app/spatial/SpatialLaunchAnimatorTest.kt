package com.spatialagents.app.spatial

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialLaunchAnimatorTest {

    @Test
    fun frameZeroShowsVisible2DPanelsWithZeroBlankWindowWhile3DBlooms() {
        val f0 = SpatialLaunchAnimator.evaluate(0f)
        assertFalse(f0.isComplete)
        assertTrue("Header must start visibly >= 0.25f (was ${f0.headerAlpha})", f0.headerAlpha >= 0.25f)
        assertTrue("Sidebar must start visibly >= 0.25f (was ${f0.sidebarAlpha})", f0.sidebarAlpha >= 0.25f)
        assertTrue("Right col must start visibly >= 0.25f (was ${f0.rightColAlpha})", f0.rightColAlpha >= 0.25f)
        assertTrue("Bottom row must start visibly >= 0.25f (was ${f0.bottomAlpha})", f0.bottomAlpha >= 0.25f)
        assertTrue("Augment must start visibly >= 0.25f (was ${f0.augmentAlpha})", f0.augmentAlpha >= 0.25f)
        assertEquals(8f, f0.sidebarOffsetDp, 0.0001f)
        assertEquals(1f, f0.windowGlassAlpha, 0f)
        assertEquals(0.12f, f0.orchestratorScale, 0.0001f)
        assertEquals(0.20f, f0.rippleScale, 0.0001f)
    }

    @Test
    fun twoDPanelsSettleBy400msWhileNeuralWiresAndSubagentsBloom() {
        val f = SpatialLaunchAnimator.evaluate(0.40f)
        assertFalse(f.isComplete)
        assertEquals(1f, f.headerAlpha, 0.0001f)
        assertEquals(1f, f.sidebarAlpha, 0.0001f)
        assertEquals(0f, f.sidebarOffsetDp, 0.0001f)
        assertEquals(1f, f.rightColAlpha, 0.0001f)
        assertEquals(0f, f.rightColOffsetDp, 0.0001f)
        assertEquals(1f, f.bottomAlpha, 0.0001f)
        assertEquals(0f, f.bottomOffsetDp, 0.0001f)
        assertEquals(1f, f.augmentAlpha, 0.0001f)
        assertTrue("Slot 0 wire should already be growing at 0.40s", SpatialLaunchAnimator.slotWireCap(0.40f, 0) > 0.5f)
    }

    @Test
    fun orchestratorAndSlotBotsHaveElasticOvershootAboveOne() {
        val orchSamples = (0..45).map { i ->
            SpatialLaunchAnimator.evaluate(i * 0.01f).orchestratorScale
        }
        val orchPeak = orchSamples.max()
        assertTrue("Orchestrator spring must overshoot > 1.0f (was $orchPeak)", orchPeak > 1.04f)
        assertEquals(1.0f, SpatialLaunchAnimator.evaluate(0.45f).orchestratorScale, 0.0001f)

        val slot0Samples = (35..65).map { i ->
            SpatialLaunchAnimator.slotBotSpringScale(i * 0.01f, slotIndex = 0)
        }
        val slot0Peak = slot0Samples.max()
        assertTrue("Slot bot spring must overshoot > 1.0f (was $slot0Peak)", slot0Peak > 1.04f)
        assertEquals(1.0f, SpatialLaunchAnimator.slotBotSpringScale(0.68f, slotIndex = 0), 0.0001f)
    }

    @Test
    fun staggeredSlotWiresAndBotsRevealInOrder() {
        val tWire = 0.44f
        val w0 = SpatialLaunchAnimator.slotWireCap(tWire, 0)
        val w1 = SpatialLaunchAnimator.slotWireCap(tWire, 1)
        val w2 = SpatialLaunchAnimator.slotWireCap(tWire, 2)
        val w3 = SpatialLaunchAnimator.slotWireCap(tWire, 3)
        assertTrue("Expected w0 ($w0) > w1 ($w1) > w2 ($w2) >= w3 ($w3)", w0 > w1 && w1 > w2 && w2 >= w3)
        assertEquals(0f, w3, 0.0001f)

        val tBot = 0.56f
        val b0 = SpatialLaunchAnimator.slotBotSpringScale(tBot, 0)
        val b1 = SpatialLaunchAnimator.slotBotSpringScale(tBot, 1)
        val b2 = SpatialLaunchAnimator.slotBotSpringScale(tBot, 2)
        val b3 = SpatialLaunchAnimator.slotBotSpringScale(tBot, 3)
        assertTrue("Slot 0 ($b0) should be ahead of Slot 2 ($b2)", b0 > b2)
        assertTrue("Slot 1 ($b1) should be ahead of Slot 3 ($b3)", b1 > b3)
        assertEquals(0.01f, b3, 0.0001f)
    }

    @Test
    fun steadyStateAtOrAfterLaunchDurationIsExact() {
        for (t in listOf(SpatialLaunchAnimator.LAUNCH_DURATION_SEC, 2.5f, 10f)) {
            val f = SpatialLaunchAnimator.evaluate(t)
            assertTrue(f.isComplete)
            assertEquals(1f, f.rippleScale, 0f)
            assertEquals(1f, f.orchestratorScale, 0f)
            assertEquals(0f, f.orchestratorRiseY, 0f)
            assertEquals(1f, f.windowExpandX, 0f)
            assertEquals(1f, f.windowExpandY, 0f)
            assertEquals(1f, f.windowGlassAlpha, 0f)
            assertEquals(1f, f.wakeShockwaveProgress, 0f)
            assertEquals(1f, f.headerAlpha, 0f)
            assertEquals(1f, f.sidebarAlpha, 0f)
            assertEquals(0f, f.sidebarOffsetDp, 0f)
            assertEquals(1f, f.rightColAlpha, 0f)
            assertEquals(0f, f.rightColOffsetDp, 0f)
            assertEquals(1f, f.bottomAlpha, 0f)
            assertEquals(0f, f.bottomOffsetDp, 0f)
            assertEquals(1f, f.augmentAlpha, 0f)
            assertEquals(0f, f.brandCurtainAlpha, 0f)

            for (slot in 0..3) {
                assertEquals(1f, SpatialLaunchAnimator.slotWireCap(t, slot), 0f)
                assertEquals(1f, SpatialLaunchAnimator.slotBotSpringScale(t, slot), 0f)
            }
        }
    }
}
