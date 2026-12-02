package com.ai.assistance.operit.ui.features.conversation.workspace.editor.overview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorDiagnosticOverviewTest {
    @Test fun sourceLinesMapToTrackEndpointsAndMiddle() {
        val markers = editorDiagnosticOverviewMarkers(listOf(1, 51, 101), 101, 200f, 100f, 1f)
        assertEquals(listOf(4f, 49f, 94f), markers.map { it.top })
        for (marker in markers) {
            assertEquals(185f, marker.left, 0f)
            assertEquals(191f, marker.right, 0f)
            assertEquals(2f, marker.bottom - marker.top, 0f)
        }
    }

    @Test fun denseErrorsMergeAtTheSamePixelAndRejectInvalidSourceLines() {
        val markers = editorDiagnosticOverviewMarkers(listOf(0, 1, 1, 2, 3, 1000, 1001), 1000, 200f, 100f, 1f)
        assertEquals(2, markers.size)
        assertEquals(listOf(4f, 94f), markers.map { it.top })
    }

    @Test fun dimensionsScaleWithDensityAndFitTinyViewports() {
        val normal = editorDiagnosticOverviewMarkers(listOf(1), 1, 400f, 200f, 2f).single()
        assertEquals(12f, normal.right - normal.left, 0f)
        assertEquals(4f, normal.bottom - normal.top, 0f)
        val tiny = editorDiagnosticOverviewMarkers(listOf(1, 2), 2, 1f, 1f, 2f)
        for (marker in tiny) {
            assertTrue(marker.left >= 0f && marker.right <= 1f)
            assertTrue(marker.top >= 0f && marker.bottom <= 1f)
            assertTrue(marker.right > marker.left && marker.bottom > marker.top)
        }
    }

    @Test fun emptyDocumentsAndInvalidViewportDoNotCreateGeometry() {
        assertTrue(editorDiagnosticOverviewMarkers(listOf(1), 0, 100f, 100f, 1f).isEmpty())
        assertTrue(editorDiagnosticOverviewMarkers(emptyList(), 1, 100f, 100f, 1f).isEmpty())
        assertTrue(editorDiagnosticOverviewMarkers(listOf(1), 1, 0f, 100f, 1f).isEmpty())
        assertTrue(editorDiagnosticOverviewMarkers(listOf(1), 1, 100f, Float.NaN, 1f).isEmpty())
        assertTrue(editorDiagnosticOverviewMarkers(listOf(1), 1, 100f, 100f, 0f).isEmpty())
    }
}