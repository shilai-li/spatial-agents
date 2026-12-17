package com.spatialagents.app.spatial

/**
 * Pure-Kotlin state machine governing eye-tracking gaze-to-open and auto-hide behavior for
 * the 3D Agent Pod's attached Inspector panel.
 *
 * - Gazing at the Inspect trigger for [gazeOpenDwellMs] (or clicking it) opens the Inspector.
 * - While the user is looking at the Inspector, nameplate, or typing in the prompt field (or
 *   has explicitly pinned the Inspector open), the auto-hide countdown stays reset.
 * - After looking away for [autoHideTimeoutMs], the Inspector automatically hides.
 */
data class PodInspectorGazeState(
    val isOpen: Boolean = false,
    val isPinnedOpen: Boolean = false,
    val isGazingInspect: Boolean = false,
    val isGazingNameplate: Boolean = false,
    val isGazingInspector: Boolean = false,
    val isPromptFocused: Boolean = false,
    val dwellElapsedMs: Long = 0L,
    val awayElapsedMs: Long = 0L,
    val gazeOpenDwellMs: Long = DEFAULT_GAZE_OPEN_DWELL_MS,
    val autoHideTimeoutMs: Long = DEFAULT_AUTO_HIDE_TIMEOUT_MS,
) {
    val isWatching: Boolean
        get() = isGazingInspect || isGazingNameplate || isGazingInspector || isPromptFocused

    val gazeOpenProgress: Float
        get() = if (isOpen || !isGazingInspect || gazeOpenDwellMs <= 0L) {
            0f
        } else {
            (dwellElapsedMs.toFloat() / gazeOpenDwellMs.toFloat()).coerceIn(0f, 1f)
        }

    val remainingAutoHideSeconds: Int?
        get() {
            if (!isOpen || isPinnedOpen || isWatching) return null
            val remainingMs = (autoHideTimeoutMs - awayElapsedMs).coerceAtLeast(0L)
            return ((remainingMs + 999L) / 1000L).toInt()
        }

    /** Remaining fraction (`1f` -> `0f`) of the auto-hide countdown for sleek progress bars. */
    val autoHideRemainingFraction: Float
        get() = ((autoHideTimeoutMs - awayElapsedMs).coerceAtLeast(0L).toFloat() /
            autoHideTimeoutMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)

    fun withGazeSignals(
        gazingInspect: Boolean = isGazingInspect,
        gazingNameplate: Boolean = isGazingNameplate,
        gazingInspector: Boolean = isGazingInspector,
        promptFocused: Boolean = isPromptFocused,
    ): PodInspectorGazeState {
        val watchingNow = gazingInspect || gazingNameplate || gazingInspector || promptFocused
        return copy(
            isGazingInspect = gazingInspect,
            isGazingNameplate = gazingNameplate,
            isGazingInspector = gazingInspector,
            isPromptFocused = promptFocused,
            dwellElapsedMs = if (gazingInspect) dwellElapsedMs else 0L,
            awayElapsedMs = if (watchingNow) 0L else awayElapsedMs,
        )
    }

    fun openManually(): PodInspectorGazeState = copy(
        isOpen = true,
        dwellElapsedMs = 0L,
        awayElapsedMs = 0L,
    )

    fun closeManually(): PodInspectorGazeState = copy(
        isOpen = false,
        isPinnedOpen = false,
        dwellElapsedMs = 0L,
        awayElapsedMs = 0L,
    )

    fun togglePinned(): PodInspectorGazeState = copy(
        isPinnedOpen = !isPinnedOpen,
        awayElapsedMs = 0L,
    )

    /**
     * Advances timers by [deltaMs] milliseconds (called periodically while active).
     */
    fun tick(deltaMs: Long): PodInspectorGazeState {
        if (deltaMs <= 0L) return this

        if (!isOpen) {
            if (!isGazingInspect) {
                return if (dwellElapsedMs == 0L) this else copy(dwellElapsedMs = 0L)
            }
            val nextDwell = dwellElapsedMs + deltaMs
            return if (nextDwell >= gazeOpenDwellMs) {
                copy(
                    isOpen = true,
                    dwellElapsedMs = 0L,
                    awayElapsedMs = 0L,
                )
            } else {
                copy(dwellElapsedMs = nextDwell)
            }
        }

        // Inspector is currently open
        if (isPinnedOpen || isWatching) {
            return if (awayElapsedMs == 0L) this else copy(awayElapsedMs = 0L)
        }

        val nextAway = awayElapsedMs + deltaMs
        return if (nextAway >= autoHideTimeoutMs) {
            copy(
                isOpen = false,
                dwellElapsedMs = 0L,
                awayElapsedMs = 0L,
            )
        } else {
            copy(awayElapsedMs = nextAway)
        }
    }

    companion object {
        const val DEFAULT_GAZE_OPEN_DWELL_MS = 450L
        const val DEFAULT_AUTO_HIDE_TIMEOUT_MS = 6_000L
    }
}
