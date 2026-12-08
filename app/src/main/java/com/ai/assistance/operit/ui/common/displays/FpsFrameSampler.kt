package com.ai.assistance.operit.ui.common.displays

internal class FpsFrameSampler {
    private var windowStartNanos = Long.MIN_VALUE
    private var frameCount = 0

    fun recordFrame(frameTimeNanos: Long): Int? {
        if (windowStartNanos == Long.MIN_VALUE) {
            windowStartNanos = frameTimeNanos
            return null
        }

        frameCount++
        val elapsedNanos = frameTimeNanos - windowStartNanos
        if (elapsedNanos < NANOS_PER_SECOND) return null

        val fps = (frameCount * NANOS_PER_SECOND / elapsedNanos).toInt()
        frameCount = 0
        windowStartNanos = frameTimeNanos
        return fps
    }

    private companion object {
        const val NANOS_PER_SECOND = 1_000_000_000L
    }
}