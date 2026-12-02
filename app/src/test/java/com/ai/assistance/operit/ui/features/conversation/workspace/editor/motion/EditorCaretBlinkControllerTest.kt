package com.ai.assistance.operit.ui.features.conversation.workspace.editor.motion

import org.junit.Assert.*
import org.junit.Test

class EditorCaretBlinkControllerTest {
    @Test fun anIdleCaretUsesTheSameHalfSecondPeriodWithoutRestartingOnRefresh() {
        val clock = Clock()
        var paints = 0
        val blink = EditorCaretBlinkController(clock::schedule, clock::cancel) { paints++ }
        blink.update(true)
        assertTrue(blink.visible)
        clock.advanceTo(499)
        assertTrue(blink.visible)
        repeat(20) { blink.update(true) }
        assertEquals(1, clock.pending.size)
        clock.advanceTo(500)
        assertFalse(blink.visible)
        clock.advanceTo(999)
        assertFalse(blink.visible)
        clock.advanceTo(1000)
        assertTrue(blink.visible)
        assertEquals(3, paints)
    }

    @Test fun actualInputShowsTheCaretImmediatelyAndBeginsANewPeriod() {
        val clock = Clock()
        val blink = EditorCaretBlinkController(clock::schedule, clock::cancel) {}
        blink.update(true)
        clock.advanceTo(600)
        assertFalse(blink.visible)
        blink.update(true, restart = true)
        assertTrue(blink.visible)
        clock.advanceTo(1099)
        assertTrue(blink.visible)
        clock.advanceTo(1100)
        assertFalse(blink.visible)
        assertEquals(1, clock.pending.size)
    }

    @Test fun focusLossSelectionsAndReleaseRemovePendingTicks() {
        val clock = Clock()
        val blink = EditorCaretBlinkController(clock::schedule, clock::cancel) {}
        blink.update(true)
        blink.update(false)
        assertFalse(blink.visible)
        assertTrue(clock.pending.isEmpty())
        clock.advanceTo(1000)
        assertFalse(blink.visible)
        blink.update(true)
        assertTrue(blink.visible)
        blink.dispose()
        blink.update(true, restart = true)
        assertFalse(blink.visible)
        assertTrue(clock.pending.isEmpty())
    }

    private class Clock {
        var now = 0L
        val pending = linkedMapOf<Runnable, Long>()
        fun schedule(tick: Runnable, delay: Long) { pending[tick] = now + delay }
        fun cancel(tick: Runnable) { pending.remove(tick) }
        fun advanceTo(time: Long) {
            require(time >= now)
            while (true) {
                val event = pending.minByOrNull { it.value } ?: break
                if (event.value > time) break
                now = event.value
                pending.remove(event.key)
                event.key.run()
            }
            now = time
        }
    }
}