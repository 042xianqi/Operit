package com.ai.assistance.operit.ui.features.conversation.workspace.editor.folding

import com.ai.assistance.operit.ui.features.conversation.workspace.editor.EditorVisualRow
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.EditorVisualRows

/** 折叠索引只保存隐藏区间，不复制显示行或改动软换行树的缓存。 */
internal class EditorFoldedRows(
    private val baseRows: EditorVisualRows,
    collapsedRegions: List<EditorFoldRegion>,
) : AbstractList<EditorVisualRow>() {
    private data class HiddenRows(val start: Int, val end: Int, val removedBefore: Int) {
        val removedThrough: Int get() = removedBefore + end - start
        val visibleBefore: Int get() = start - removedBefore
    }

    private val hidden: List<HiddenRows> = buildHiddenRows(collapsedRegions)
    val computedLines: Int get() = baseRows.computedLines
    val hasFolds: Boolean get() = hidden.isNotEmpty()
    override val size: Int get() = baseRows.size - (hidden.lastOrNull()?.removedThrough ?: 0)

    override fun get(index: Int): EditorVisualRow = baseRows[sourceRowForVisible(index)]

    /** 可见行映射回原软换行树；二分查找累计删除量，不随文件行数线性增长。 */
    fun sourceRowForVisible(index: Int): Int {
        require(index in indices)
        val preceding = precedingIndex(index) { it.visibleBefore }
        return index + if (preceding >= 0) hidden[preceding].removedThrough else 0
    }

    /** 隐藏偏移统一落到开始边界的最后一个显示行，定位前仍应显式展开。 */
    fun visibleRowForSource(index: Int): Int {
        require(index in baseRows.indices)
        val preceding = precedingIndex(index) { it.start }
        if (preceding < 0) return index
        val range = hidden[preceding]
        return if (index < range.end) range.visibleBefore - 1 else index - range.removedThrough
    }

    private fun precedingIndex(value: Int, key: (HiddenRows) -> Int): Int {
        var low = 0
        var high = hidden.lastIndex
        while (low <= high) {
            val middle = (low + high) ushr 1
            if (key(hidden[middle]) <= value) low = middle + 1 else high = middle - 1
        }
        return high
    }

    private fun firstRowForLogicalLine(line: Int): Int {
        var low = 0
        var high = baseRows.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (baseRows[middle].logicalLine < line) low = middle + 1 else high = middle
        }
        return low
    }

    private fun buildHiddenRows(regions: List<EditorFoldRegion>): List<HiddenRows> {
        if (regions.isEmpty()) return emptyList()
        val intervals = regions.map { region ->
            firstRowForLogicalLine(region.startLine + 1) until firstRowForLogicalLine(region.endLine)
        }.filterNot { it.isEmpty() }.sortedBy { it.first }
        val merged = ArrayList<IntRange>()
        for (range in intervals) {
            val previous = merged.lastOrNull()
            if (previous != null && range.first <= previous.last + 1) {
                merged[merged.lastIndex] = previous.first..maxOf(previous.last, range.last)
            } else merged.add(range)
        }
        var removed = 0
        return merged.map { range ->
            HiddenRows(range.first, range.last + 1, removed).also { removed += range.last - range.first + 1 }
        }
    }
}