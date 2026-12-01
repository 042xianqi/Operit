package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorScrollIndicatorTest {
    @Test
    fun newlyOpenedAndResetDocumentsStayHidden() {
        val indicator = EditorScrollIndicator()
        assertEquals(0f, indicator.alphaAt(10_000L), 0f)
        indicator.onScroll(10_000L)
        indicator.reset()
        assertEquals(0f, indicator.alphaAt(10_001L), 0f)
        assertEquals(0f, indicator.alphaAt(20_000L), 0f)
    }

    @Test
    fun staysOpaqueForTwoIdleSecondsThenFadesGradually() {
        val indicator = EditorScrollIndicator()
        indicator.onScroll(1_000L)
        assertEquals(1f, indicator.alphaAt(1_000L), 0f)
        assertEquals(1f, indicator.alphaAt(2_999L), 0f)
        assertEquals(1f, indicator.alphaAt(3_000L), 0f)
        assertEquals(0.5f, indicator.alphaAt(3_150L), 0.001f)
        assertEquals(0f, indicator.alphaAt(3_300L), 0f)
        assertEquals(0f, indicator.alphaAt(10_000L), 0f)
    }

    @Test
    fun scrollingDuringFlingOrFadeRestartsTheIdlePeriod() {
        val indicator = EditorScrollIndicator()
        indicator.onScroll(1_000L)
        indicator.onScroll(2_900L)
        assertEquals(1f, indicator.alphaAt(4_899L), 0f)
        assertEquals(0.5f, indicator.alphaAt(5_050L), 0.001f)
        indicator.onScroll(5_050L)
        assertEquals(1f, indicator.alphaAt(5_050L), 0f)
        assertEquals(1f, indicator.alphaAt(7_050L), 0f)
        assertEquals(0f, indicator.alphaAt(7_350L), 0f)
    }

    @Test
    fun aDocumentThatFitsTheViewportDoesNotDrawAThumb() {
        assertNull(editorScrollThumb(800f, 700f, 0f, 1f))
        assertNull(editorScrollThumb(800f, 800f, 0f, 1f))
        assertNull(editorScrollThumb(0f, 1_000f, 0f, 1f))
    }

    @Test
    fun longerDocumentsHaveProportionallyShorterThumbs() {
        val short = requireNotNull(editorScrollThumb(800f, 1_600f, 0f, 1f))
        val long = requireNotNull(editorScrollThumb(800f, 3_200f, 0f, 1f))
        assertEquals(short.height / 2f, long.height, 0.001f)
        assertTrue(long.height < short.height)
        val smallerViewport = requireNotNull(editorScrollThumb(400f, 3_200f, 0f, 1f))
        assertTrue(smallerViewport.height < long.height)
    }

    @Test
    fun wrappingAndLargerLineHeightReduceTheVisibleDocumentFraction() {
        val source = (1..100).joinToString("\n") { "a".repeat(100) }
        val wide = EditorVisualLayout(source, 120, 0)
        val wrapped = EditorVisualLayout(source, 25, 0)
        val unwrappedThumb = requireNotNull(editorScrollThumb(800f, wide.rows.size * 20f, 0f, 1f))
        val wrappedThumb = requireNotNull(editorScrollThumb(800f, wrapped.rows.size * 20f, 0f, 1f))
        assertTrue(wrappedThumb.height < unwrappedThumb.height)
        val largerFontThumb = requireNotNull(editorScrollThumb(800f, wrapped.rows.size * 30f, 0f, 1f))
        assertTrue(largerFontThumb.height < wrappedThumb.height)
    }

    @Test
    fun thumbReachesBothTrackEndsWithoutOvershooting() {
        val top = requireNotNull(editorScrollThumb(800f, 3_200f, -100f, 1f))
        val middle = requireNotNull(editorScrollThumb(800f, 3_200f, 1_200f, 1f))
        val bottom = requireNotNull(editorScrollThumb(800f, 3_200f, 3_000f, 1f))
        assertEquals(4f, top.top, 0.001f)
        assertEquals((top.top + bottom.top) / 2f, middle.top, 0.001f)
        assertEquals(796f, bottom.top + bottom.height, 0.001f)
        val huge = requireNotNull(editorScrollThumb(800f, 1_000_000f, 0f, 2f))
        assertEquals(24f, huge.height, 0.001f)
    }
}
