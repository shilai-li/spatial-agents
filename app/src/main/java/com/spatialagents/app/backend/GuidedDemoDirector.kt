package com.spatialagents.app.backend

/**
 * Phases of the hands-free end-to-end multi-window Guided Demo Tour in Demo Mode.
 */
enum class DemoTourPhase {
    LAUNCH_AND_DELEGATE,
    TRIGGER_APPROVAL,
    OPEN_TERMINAL,
    APPROVE_CELEBRATE,
    OPEN_DESK_ORBIT,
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
 * Pure-Kotlin 6-step (~20 s) guided tour script showcasing Spatial Agents end-to-end across
 * the Hub, Right-Attached Terminal Stack, and Desk Orbit.
 */
object GuidedDemoScript {
    val steps: List<DemoTourStep> = listOf(
        DemoTourStep(
            index = 1,
            total = 5,
            phase = DemoTourPhase.LAUNCH_AND_DELEGATE,
            caption = "1/5 · Spatial launch — Orchestrator wiring specialists",
            holdMs = 4_200L,
        ),
        DemoTourStep(
            index = 2,
            total = 5,
            phase = DemoTourPhase.TRIGGER_APPROVAL,
            caption = "2/5 · Builder needs approval — 3D bot swims closer",
            holdMs = 4_200L,
        ),
        DemoTourStep(
            index = 3,
            total = 5,
            phase = DemoTourPhase.OPEN_TERMINAL,
            caption = "3/5 · Live Terminal Stack opens angled right of Hub",
            holdMs = 3_800L,
        ),
        DemoTourStep(
            index = 4,
            total = 5,
            phase = DemoTourPhase.APPROVE_CELEBRATE,
            caption = "4/5 · Approved — emerald celebration jump & shockwave",
            holdMs = 3_800L,
        ),
        DemoTourStep(
            index = 5,
            total = 5,
            phase = DemoTourPhase.OPEN_DESK_ORBIT,
            caption = "5/5 · Desk Orbit opens 128 dp below — grab to place on desk",
            holdMs = 3_600L,
        ),
        DemoTourStep(
            index = 6,
            total = 5,
            phase = DemoTourPhase.COMPLETE,
            caption = "Tour complete — drag the orbit, open Terminal, or try Room Mode",
            holdMs = 2_800L,
        ),
    )
}
