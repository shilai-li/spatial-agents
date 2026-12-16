package com.spatialagents.app.spatial

import com.spatialagents.app.backend.AgentStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BotLifeAndSculptureTest {

    @Test
    fun eyeSaccadesMoveAcrossFaceWithinSafeBounds() {
        val samples = (0..120).map { step ->
            AgentPodLifeAnimator.evaluate(
                timeSec = step * 0.1f,
                status = AgentStatus.RUNNING,
                phaseOffset = 0.4f,
            )
        }
        val minX = samples.minOf { it.eyeLookX }
        val maxX = samples.maxOf { it.eyeLookX }
        val minY = samples.minOf { it.eyeLookY }
        val maxY = samples.maxOf { it.eyeLookY }

        assertTrue("Eyes should look left & right dynamically", maxX - minX > 0.004f)
        assertTrue("Eyes should glance vertically", maxY - minY > 0.0015f)
        assertTrue("Eye horizontal excursion stays on face", abs(minX) < 0.009f && abs(maxX) < 0.009f)
        assertTrue("Forward Z lift stays positive and bounded", samples.all { it.eyeForwardLiftZ in 0.0001f..0.003f })
    }

    @Test
    fun periodicBlinkSquashesEyeVerticallyAndReopens() {
        val samples = (0..200).map { step ->
            AgentPodLifeAnimator.evaluate(
                timeSec = step * 0.03f,
                status = AgentStatus.IDLE,
                phaseOffset = 0f,
            )
        }
        val minBlink = samples.minOf { it.eyeBlinkScale }
        val maxBlink = samples.maxOf { it.eyeBlinkScale }

        assertTrue("Bot must blink shut cleanly (min=$minBlink)", minBlink < 0.35f)
        assertTrue("Bot must reopen eyes smoothly (max=$maxBlink)", maxBlink > 0.90f)
    }

    @Test
    fun needsApprovalProducesWiderAttentiveEyesAndLivelierBounce() {
        val approvalSamples = (0..80).map {
            AgentPodLifeAnimator.evaluate(it * 0.05f, AgentStatus.NEEDS_APPROVAL, 0f)
        }
        val idleSamples = (0..80).map {
            AgentPodLifeAnimator.evaluate(it * 0.05f, AgentStatus.IDLE, 0f)
        }
        assertTrue(
            "Approval pose should have wider peak eyes than idle",
            approvalSamples.maxOf { it.eyeBlinkScale } > idleSamples.maxOf { it.eyeBlinkScale }
        )
        assertTrue(
            "Approval pose should bounce higher than idle",
            approvalSamples.maxOf { abs(it.bobY) } > idleSamples.maxOf { abs(it.bobY) }
        )
    }

    @Test
    fun abstractSculptureResolutionMapsWorkspacesDeterministically() {
        assertEquals(
            CoreSculptureOption.TORUS_KNOT,
            AbstractSculptureCatalog.resolveConcreteSculpture(
                CoreSculptureOption.AUTO_WORKSPACE,
                "~/Projects/spatial-agents",
            ),
        )
        assertEquals(
            CoreSculptureOption.CRYSTAL_PRISM,
            AbstractSculptureCatalog.resolveConcreteSculpture(
                CoreSculptureOption.AUTO_WORKSPACE,
                "~/Projects/herdr-core",
            ),
        )
        assertEquals(
            CoreSculptureOption.MONOLITHS,
            AbstractSculptureCatalog.resolveConcreteSculpture(
                CoreSculptureOption.MONOLITHS,
                "~/Projects/spatial-agents",
            ),
        )
        val customA = AbstractSculptureCatalog.resolveConcreteSculpture(
            CoreSculptureOption.AUTO_WORKSPACE,
            "~/Projects/alpha-service",
        )
        assertTrue(customA in CoreSculptureOption.CONCRETE_SCULPTURES)
    }

    @Test
    fun dragOutDetachesOrbitToDeskWhenPulledFarOrOutsideBounds() {
        assertTrue(
            "Small jitter inside stage should not detach",
            !SwarmOrbitStateController.shouldDetachOrbitToDesk(18f, 22f, outsideStageBounds = false),
        )
        assertTrue(
            "Pulling outside stage bounds should detach immediately",
            SwarmOrbitStateController.shouldDetachOrbitToDesk(10f, 10f, outsideStageBounds = true),
        )
        assertTrue(
            "Dragging >= 88px downward should detach onto desk",
            SwarmOrbitStateController.shouldDetachOrbitToDesk(12f, 95f, outsideStageBounds = false),
        )
    }
}
