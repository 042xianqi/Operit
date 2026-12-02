package com.ai.assistance.operit.ui.features.conversation.workspace.editor.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorEdgeBounceStateTest {
    @Test fun pullsFollowTheFingerAtBothBoundaries() {
        val top = EditorEdgeBounceState(36f)
        val bottom = EditorEdgeBounceState(36f)
        assertTrue(top.pull(-12f) > 0f)
        assertTrue(bottom.pull(12f) < 0f)
        assertEquals(top.displacementPx, -bottom.displacementPx, 0.001f)
    }

    @Test fun longPullsStayBoundedAndCanReverseWithoutStoredExcess() {
        val state = EditorEdgeBounceState(36f)
        repeat(100) { state.pull(-1000f) }
        assertTrue(state.displacementPx in 0f..36f)
        val stretched = state.displacementPx
        state.pull(36f)
        assertTrue(state.displacementPx < stretched)
        state.pull(36f * 7f)
        assertEquals(0f, state.displacementPx, 0.001f)
    }

    @Test fun reverseDragReturnsToTheBoundaryBeforeScrollingTheDocument() {
        for (direction in listOf(-1f, 1f)) {
            val state = EditorEdgeBounceState(36f)
            state.pull(30f * direction)
            val stretched = kotlin.math.abs(state.displacementPx)
            assertEquals(0f, state.consumeReverseScroll(-10f * direction), 0f)
            assertTrue(kotlin.math.abs(state.displacementPx) < stretched)
            assertEquals(-5f * direction, state.consumeReverseScroll(-25f * direction), 0f)
            assertEquals(0f, state.displacementPx, 0f)
            assertEquals(8f * direction, state.consumeReverseScroll(8f * direction), 0f)
        }
    }

    @Test fun resetRemovesPreviousGestureAndZeroPullDoesNotMove() {
        val state = EditorEdgeBounceState(36f)
        state.pull(-100f)
        state.reset()
        assertEquals(0f, state.displacementPx, 0f)
        assertEquals(0f, state.pull(0f), 0f)
        assertTrue(state.pull(1f) < 0f)
    }

    @Test fun returnEndsExactlyAtZeroAndDoesNotOvershoot() {
        for (start in listOf(-36f, 36f)) {
            assertEquals(start, editorEdgeBounceReturnDisplacement(start, 0f), 0f)
            assertEquals(start / 8f, editorEdgeBounceReturnDisplacement(start, 0.5f), 0f)
            assertEquals(0f, editorEdgeBounceReturnDisplacement(start, 1f), 0f)
            assertEquals(0f, editorEdgeBounceReturnDisplacement(start, 2f), 0f)
            assertEquals(start, editorEdgeBounceReturnDisplacement(start, -1f), 0f)
        }
    }
}