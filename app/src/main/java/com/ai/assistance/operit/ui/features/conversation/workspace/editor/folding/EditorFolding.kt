package com.ai.assistance.operit.ui.features.conversation.workspace.editor.folding

/** 折叠只隐藏严格内部的完整源行，所有偏移均为原文 UTF-16 半开区间。 */
internal data class EditorFoldRegion(
    val openOffset: Int,
    val closeOffset: Int,
    val startLine: Int,
    val endLine: Int,
    val hiddenStart: Int,
    val hiddenEnd: Int,
) {
    init {
        require(openOffset >= 0 && closeOffset > openOffset)
        require(startLine >= 0 && endLine - startLine > 1)
        require(hiddenStart > openOffset && hiddenEnd in (hiddenStart + 1)..closeOffset)
    }

    val hiddenLineCount: Int get() = endLine - startLine - 1
    fun hidesOffset(offset: Int): Boolean = offset >= hiddenStart && offset < hiddenEnd
}

/** 一次扫描收集三种半角括号；调用方传入同修订词法快照的字符串和注释排除查询。 */
internal fun scanEditorFoldRegions(
    text: CharSequence,
    ignored: (Int) -> Boolean = { false },
    checkCancelled: () -> Unit = {},
): List<EditorFoldRegion> {
    data class Opening(val offset: Int, val line: Int, val expected: Char)
    val openings = ArrayList<Opening>()
    val lineStarts = ArrayList<Int>().apply { add(0) }
    val regions = ArrayList<EditorFoldRegion>()
    var line = 0
    checkCancelled()
    for (offset in text.indices) {
        if ((offset and 511) == 0) checkCancelled()
        val char = text[offset]
        if (char == '\n') {
            line++
            lineStarts.add(offset + 1)
            continue
        }
        val expected = when (char) { '(' -> ')'; '[' -> ']'; '{' -> '}'; else -> null }
        if (expected == null && char != ')' && char != ']' && char != '}') continue
        if (ignored(offset)) continue
        if (expected != null) {
            openings.add(Opening(offset, line, expected))
            continue
        }
        val opening = openings.lastOrNull() ?: continue
        if (opening.expected != char) {
            // 交叉括号不能跨过错误位置形成貌似合法的隐藏范围。
            openings.clear()
            continue
        }
        openings.removeAt(openings.lastIndex)
        if (line - opening.line > 1) {
            regions.add(EditorFoldRegion(opening.offset, offset, opening.line, line,
                lineStarts[opening.line + 1], lineStarts[line]))
        }
    }
    checkCancelled()
    return regions.sortedBy { it.openOffset }
}

/** 光标进入隐藏行或选区跨过隐藏内容时，先展开所有相交范围，再进行坐标计算。 */
internal fun editorFoldsToReveal(
    collapsedRegions: List<EditorFoldRegion>,
    start: Int,
    end: Int = start,
): List<EditorFoldRegion> {
    val from = minOf(start, end)
    val to = maxOf(start, end)
    return collapsedRegions.filter { region ->
        if (from == to) region.hidesOffset(from)
        else from < region.hiddenEnd && to > region.hiddenStart
    }
}
