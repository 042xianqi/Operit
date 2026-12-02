package com.ai.assistance.operit.ui.features.conversation.workspace.editor.folding

import com.ai.assistance.operit.ui.features.conversation.workspace.editor.EditorLineIndex
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.EditorTextSnapshot
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.EditorVisualLayout
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.editorNextSymbolOffset
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class EditorFoldingTest {
    @Test fun scansOnlyAsciiPairsWithAtLeastOneWholeInteriorLine() {
        for ((open, close) in listOf('(' to ')', '[' to ']', '{' to '}')) {
            val text = "prefix$open\n  content\n${close}suffix"
            val region = scanEditorFoldRegions(text).single()
            assertEquals(text.indexOf(open), region.openOffset)
            assertEquals(text.indexOf(close), region.closeOffset)
            assertEquals(0, region.startLine)
            assertEquals(2, region.endLine)
            assertEquals(text.indexOf('\n') + 1, region.hiddenStart)
            assertEquals(text.lastIndexOf('\n') + 1, region.hiddenEnd)
            assertEquals(1, region.hiddenLineCount)
        }
        assertTrue(scanEditorFoldRegions("()\n[\n]\n（\n内容\n）\n＜\nx\n＞").isEmpty())
        assertEquals(1, scanEditorFoldRegions("{\n\n}").single().hiddenLineCount)
    }

    @Test fun retainsNestedPairsAndRejectsCrossedOrIncompletePairs() {
        val nested = "{\n [\n  (\n   value\n  )\n ]\n}"
        val regions = scanEditorFoldRegions(nested)
        assertEquals(listOf('{', '[', '('), regions.map { nested[it.openOffset] })
        assertEquals(listOf(6, 5, 4), regions.map { it.endLine })
        for (text in listOf("(\n[\n)\n]", "{\nvalue", "}\nvalue\n)")) {
            assertTrue(scanEditorFoldRegions(text).isEmpty())
        }
    }

    @Test fun lexicalExclusionsKeepQuotedAndCommentedBracketsOutOfTheStack() {
        val text = "{\n\"} ] (\"\n/* { [ ) */\nvalue\n}"
        val quoted = text.indexOf('"')..text.lastIndexOf('"')
        val comment = text.indexOf("/*") until text.indexOf("*/") + 2
        val region = scanEditorFoldRegions(text, { it in quoted || it in comment }).single()
        assertEquals(0, region.openOffset)
        assertEquals(text.lastIndex, region.closeOffset)
        assertEquals(3, region.hiddenLineCount)
    }

    @Test fun scansUseUtf16OffsetsAndObserveCancellation() {
        val text = "😀{\n👨‍👩‍👧‍👦\n}尾"
        assertEquals(2, scanEditorFoldRegions(text).single().openOffset)
        assertEquals(text.indexOf('}'), scanEditorFoldRegions(text).single().closeOffset)
        var checkpoints = 0
        try {
            scanEditorFoldRegions("{\n" + "x".repeat(20_000) + "\n}", checkCancelled = {
                checkpoints++
                if (checkpoints == 3) throw CancellationException("修订已变化")
            })
            fail("长扫描必须在完成前响应取消")
        } catch (_: CancellationException) {
            assertEquals(3, checkpoints)
        }
    }

    @Test fun projectionKeepsBoundaryRowsSuffixesOriginalNumbersAndSourceText() {
        val text = "head {\n  one\n  two\n} else suffix\ntail\n"
        val region = scanEditorFoldRegions(text).single()
        val layout = EditorVisualLayout(text, Int.MAX_VALUE, 1, collapsedRegions = listOf(region))
        assertEquals(listOf("head {", "} else suffix", "tail", ""), layout.rows.map { text.substring(it.start, it.end) })
        assertEquals(listOf(0, 3, 4, 5), layout.rows.map { it.logicalLine })
        assertEquals(text, layout.text)
        assertEquals(0, layout.rows.computedLines)
        assertEquals(0, layout.rowForOffset(region.hiddenStart))
        assertEquals(0, layout.rowForOffset(region.hiddenEnd - 1))
        assertEquals(1, layout.rowForOffset(region.hiddenEnd))
        assertEquals(1, layout.rowForOffset(region.closeOffset))
        assertEquals(3, layout.rowForOffset(text.length))
    }

    @Test fun disjointNestedAndDuplicateFoldsHaveConsistentBidirectionalRowMaps() {
        val text = "a(\n one\n)\nb[\n two\n]\nc{\n three\n}\n"
        val regions = scanEditorFoldRegions(text)
        val full = EditorVisualLayout(text, Int.MAX_VALUE, 0)
        val folded = EditorVisualLayout(text, Int.MAX_VALUE, 0, collapsedRegions = regions)
        val logicalLines = listOf(0, 2, 3, 5, 6, 8, 9)
        assertEquals(logicalLines, folded.rows.map { it.logicalLine })
        logicalLines.forEachIndexed { visible, source ->
            assertEquals(source, folded.rows.sourceRowForVisible(visible))
            assertEquals(visible, folded.rows.visibleRowForSource(source))
            assertEquals(full.rows[source], folded.rows[visible])
        }
        for (region in regions) {
            assertEquals(folded.rowForOffset(region.openOffset), folded.rows.visibleRowForSource(region.startLine + 1))
        }
        val nestedText = "{\n [\n  (\n   x\n  )\n ]\n}\ntail"
        val nested = scanEditorFoldRegions(nestedText)
        val all = EditorVisualLayout(nestedText, 3, 0, collapsedRegions = nested + nested)
        assertEquals(listOf(0, 6, 7, 7), all.rows.map { it.logicalLine })
        val outerOnly = EditorVisualLayout(nestedText, 3, 0, collapsedRegions = listOf(nested.first()))
        assertEquals(outerOnly.rows.toList(), all.rows.toList())
    }

    @Test fun wrappedBoundaryRowsAndVisibleSymbolCoordinatesSurviveFolding() {
        val text = "😀前缀abcdef {\n\t内部👋内容abcdef\n} 后缀uvwxyz\ntail"
        val region = scanEditorFoldRegions(text).single()
        for (columns in listOf(1, 4, 8, Int.MAX_VALUE)) {
            val full = EditorVisualLayout(text, columns, 0, tabWidth = 2)
            val folded = EditorVisualLayout(text, columns, 0, tabWidth = 2, collapsedRegions = listOf(region))
            assertEquals(full.rows.filter { it.logicalLine != 1 }, folded.rows.toList())
            for ((rowIndex, row) in folded.rows.withIndex()) {
                assertEquals(rowIndex, folded.rowForOffset(row.start))
                var offset = row.start
                while (true) {
                    val column = folded.columnForOffset(offset, rowIndex)
                    assertEquals(offset, folded.offsetForColumn(rowIndex, column.toFloat()))
                    if (offset == row.end) break
                    offset = editorNextSymbolOffset(text, offset, row.end)
                }
            }
            val lastOpeningRow = folded.rows.indexOfLast { it.logicalLine == 0 }
            assertEquals(lastOpeningRow, folded.rowForOffset(region.hiddenStart))
        }
    }

    @Test fun revealQueriesUseHalfOpenSourceRangesAndIncludeNestedFolds() {
        val text = "{\n [\n  item\n ]\n}"
        val folds = scanEditorFoldRegions(text)
        val outer = folds[0]
        val inner = folds[1]
        assertEquals(listOf(outer), editorFoldsToReveal(folds, outer.hiddenStart))
        assertEquals(folds, editorFoldsToReveal(folds, inner.hiddenStart))
        assertTrue(editorFoldsToReveal(folds, outer.hiddenEnd).isEmpty())
        assertTrue(editorFoldsToReveal(folds, outer.hiddenStart - 1, outer.hiddenStart).isEmpty())
        assertEquals(folds, editorFoldsToReveal(folds, text.length, 0))
        assertEquals(folds, editorFoldsToReveal(folds, 0, text.length))
    }

    @Test fun foldLayoutsReuseTheExistingWrapCacheAndCopyTheCollapsedList() {
        val text = "head {\n  body\n} suffix\ntail"
        val snapshot = EditorTextSnapshot(EditorLineIndex.fromText(text), 7, Any())
        val before = EditorVisualLayout(snapshot, 4, 7)
        assertEquals(4, before.rows.computedLines)
        val regions = scanEditorFoldRegions(snapshot).toMutableList()
        val after = EditorVisualLayout(snapshot, 4, 7, collapsedRegions = regions)
        assertEquals(0, after.rows.computedLines)
        val expected = after.rows.toList()
        regions.clear()
        assertEquals(1, after.collapsedRegions.size)
        assertEquals(expected, after.rows.toList())
        assertEquals(text, snapshot.toString())
    }
}