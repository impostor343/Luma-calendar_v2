package io.github.impostor343.luma.domain

/**
 * Freestyle clock. START begins it (or resumes it), PAUSE freezes it, STOP ends it and records it.
 * Paused time does not count.
 */
data class FreestyleClock(
    /** Wall-clock time of the first START of this session. 0 means no session. */
    val sessionStartMs: Long = 0L,
    /** Running time collected before the current run. */
    val accumulatedMs: Long = 0L,
    /** Wall-clock time the current run began. 0 means paused or stopped. */
    val runningSinceMs: Long = 0L
) {
    val isActive: Boolean get() = sessionStartMs != 0L
    val isRunning: Boolean get() = runningSinceMs != 0L

    /** Active time so far, without paused gaps. */
    fun elapsedMs(nowMs: Long): Long =
        accumulatedMs + if (isRunning) (nowMs - runningSinceMs).coerceAtLeast(0L) else 0L
}
