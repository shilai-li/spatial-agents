package com.spatialagents.app.backend

/**
 * Phases of the hands-free end-to-end multi-window Guided Demo Tour in Demo Mode.
 */
enum class DemoTourPhase {
    LAUNCH_AND_DELEGATE,
    TRIGGER_APPROVAL,
    OPEN_TERMINAL,
    APPROVE_CELEBRATE,
    COMPLETE,
}

data class DemoTourStep(
    val index: Int,
    val total: Int,
    val phase: DemoTourPhase,
    val caption: String,
    val holdMs: Long,
)

data class DemoTourState(
    val isRunning: Boolean = false,
    val activeStep: DemoTourStep? = null,
)

/**
 * Pure-Kotlin 5-step guided tour script showcasing Spatial Agents end-to-end across
 * the 3D Agent Graph Hub and Right-Attached Diff/Terminal Inspector Wing.
 */
object GuidedDemoScript {
    val steps: List<DemoTourStep> = listOf(
        DemoTourStep(
            index = 1,
            total = 4,
            phase = DemoTourPhase.LAUNCH_AND_DELEGATE,
            caption = "1/4 · Spatial launch — Orchestrator wiring specialists",
            holdMs = 4_200L,
        ),
        DemoTourStep(
            index = 2,
            total = 4,
            phase = DemoTourPhase.TRIGGER_APPROVAL,
            caption = "2/4 · Review gate — card elevates to +40dp with beacon",
            holdMs = 4_200L,
        ),
        DemoTourStep(
            index = 3,
            total = 4,
            phase = DemoTourPhase.OPEN_TERMINAL,
            caption = "3/4 · Curved Diff & Terminal Wing opens right of Hub",
            holdMs = 3_800L,
        ),
        DemoTourStep(
            index = 4,
            total = 4,
            phase = DemoTourPhase.APPROVE_CELEBRATE,
            caption = "4/4 · Approved — emerald celebration & clean delivery",
            holdMs = 3_800L,
        ),
        DemoTourStep(
            index = 5,
            total = 4,
            phase = DemoTourPhase.COMPLETE,
            caption = "Tour complete — drag any card, tap a 3D bot, or inspect Diff",
            holdMs = 2_800L,
        ),
    )
}
