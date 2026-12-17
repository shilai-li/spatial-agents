package com.spatialagents.app.backend

/**
 * Phases of the hands-free end-to-end multi-window Guided Demo Tour in Demo Mode.
 */
enum class DemoTourPhase {
    LAUNCH_AND_DELEGATE,
    TRIGGER_APPROVAL,
    OPEN_QUOTA_LOW,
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
 * Pure-Kotlin 7-step (~24 s) guided tour script showcasing Spatial Agents end-to-end across
 * every active PICO OS 6.3 WindowContainer (Hub, Account Quota, Terminal, and Desk Orbit).
 */
object GuidedDemoScript {
    val steps: List<DemoTourStep> = listOf(
        DemoTourStep(
            index = 1,
            total = 6,
            phase = DemoTourPhase.LAUNCH_AND_DELEGATE,
            caption = "1/6 · Spatial launch — Orchestrator wiring specialists",
            holdMs = 4_200L,
        ),
        DemoTourStep(
            index = 2,
            total = 6,
            phase = DemoTourPhase.TRIGGER_APPROVAL,
            caption = "2/6 · Builder needs approval — 3D bot swims closer",
            holdMs = 4_200L,
        ),
        DemoTourStep(
            index = 3,
            total = 6,
            phase = DemoTourPhase.OPEN_QUOTA_LOW,
            caption = "3/6 · Account Quota (right, 72 dp) — Claude 0% drains 3D capsule",
            holdMs = 4_200L,
        ),
        DemoTourStep(
            index = 4,
            total = 6,
            phase = DemoTourPhase.OPEN_TERMINAL,
            caption = "4/6 · Live Terminal chains 72 dp right of Quota",
            holdMs = 3_800L,
        ),
        DemoTourStep(
            index = 5,
            total = 6,
            phase = DemoTourPhase.APPROVE_CELEBRATE,
            caption = "5/6 · Approved — emerald celebration jump & shockwave",
            holdMs = 3_800L,
        ),
        DemoTourStep(
            index = 6,
            total = 6,
            phase = DemoTourPhase.OPEN_DESK_ORBIT,
            caption = "6/6 · Desk Orbit opens 128 dp below — grab to place on desk",
            holdMs = 3_600L,
        ),
        DemoTourStep(
            index = 7,
            total = 6,
            phase = DemoTourPhase.COMPLETE,
            caption = "Tour complete — drag the orbit, open Terminal, or try Room Mode",
            holdMs = 2_800L,
        ),
    )
}
