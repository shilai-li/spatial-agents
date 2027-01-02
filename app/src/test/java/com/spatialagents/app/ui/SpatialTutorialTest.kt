package com.spatialagents.app.ui

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpatialTutorialTest {

    @Test
    fun catalogDefinesFiveBilingualStepsWithDistinctTargets() {
        val steps = SpatialTutorialCatalog.steps
        assertEquals(5, steps.size)
        assertEquals(TutorialTargetId.entries.toSet(), steps.map { it.id }.toSet())
        for (step in steps) {
            assertTrue("EN title non-blank for ${step.id}", step.title(AppLanguage.ENGLISH).isNotBlank())
            assertTrue("ZH title non-blank for ${step.id}", step.title(AppLanguage.CHINESE).isNotBlank())
            assertTrue("EN body non-blank for ${step.id}", step.body(AppLanguage.ENGLISH).isNotBlank())
            assertTrue("ZH body non-blank for ${step.id}", step.body(AppLanguage.CHINESE).isNotBlank())
            assertTrue("EN and ZH titles differ for ${step.id}", step.title(AppLanguage.ENGLISH) != step.title(AppLanguage.CHINESE))
        }
    }

    @Test
    fun layoutKeepsCalloutWithinHubBoundsAndPointsArrowAtTarget() {
        val w = 1240f
        val h = 740f
        val cardW = 360f
        val cardH = 188f
        val margin = 20f
        val gap = 28f

        val rects = mapOf(
            TutorialTargetId.WORKSPACES to Rect(20f, 80f, 248f, 640f),
            TutorialTargetId.ORBIT_STAGE to Rect(262f, 80f, 910f, 640f),
            TutorialTargetId.ROLE_ORBIT to Rect(924f, 80f, 1220f, 640f),
            TutorialTargetId.MISSION_BAR to Rect(20f, 654f, 1220f, 718f),
        )

        for (target in TutorialTargetId.entries) {
            val placement = SpatialTutorialLayout.computePlacement(
                targetId = target,
                targetRect = rects[target],
                containerWidthPx = w,
                containerHeightPx = h,
                cardWidthPx = cardW,
                cardHeightPx = cardH,
                marginPx = margin,
                gapPx = gap,
            )
            assertTrue("cardLeft in bounds for $target", placement.cardLeftPx >= margin - 0.5f)
            assertTrue("cardRight in bounds for $target", placement.cardLeftPx + cardW <= w - margin + 0.5f)
            assertTrue("cardTop in bounds for $target", placement.cardTopPx >= margin - 0.5f)
            assertTrue("cardBottom in bounds for $target", placement.cardTopPx + cardH <= h - margin + 0.5f)

            if (target == TutorialTargetId.BOTTOM_AUGMENT) {
                assertNull(placement.highlightRect)
                assertTrue("Bottom augment arrow points downward", placement.arrowEnd.y > placement.arrowStart.y)
            } else {
                assertNotNull(placement.highlightRect)
            }
        }
    }
}
