package com.ai.assistance.operit.ui.features.conversation.workspace.editor.editing

import com.ai.assistance.operit.ui.features.conversation.workspace.editor.editorNextSymbolOffset
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.editorPreviousSymbolOffset
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.editorSnapOffsetToCharacterBoundary

private fun wordUnitKind(text: CharSequence, offset: Int): Int {
    val point = Character.codePointAt(text, offset)
    return when {
        point == '\n'.code || point == '\r'.code -> 3
        Character.isWhitespace(point) || Character.isSpaceChar(point) -> 0
        Character.isLetterOrDigit(point) || point == '_'.code || point == '$'.code -> 1
        else -> 2
    }
}

/** 行内按词移动；只有从行边界出发才跨一个换行，方向移动和删除共用目标。 */
internal fun editorPreviousWordOffset(text: CharSequence, offset: Int): Int {
    var target = editorSnapOffsetToCharacterBoundary(text, offset)
    if (target > 0 && wordUnitKind(text, target - 1) == 3) {
        return if (text[target - 1] == '\n' && target > 1 && text[target - 2] == '\r') target - 2 else target - 1
    }
    while (target > 0) {
        val previous = editorPreviousSymbolOffset(text, target)
        if (wordUnitKind(text, previous) != 0) break
        target = previous
    }
    if (target == 0 || wordUnitKind(text, target - 1) == 3) return target
    val kind = wordUnitKind(text, editorPreviousSymbolOffset(text, target))
    while (target > 0) {
        val previous = editorPreviousSymbolOffset(text, target)
        if (wordUnitKind(text, previous) != kind) break
        target = previous
    }
    return target
}

internal fun editorNextWordOffset(text: CharSequence, offset: Int): Int {
    var target = editorSnapOffsetToCharacterBoundary(text, offset)
    if (target == text.length) return target
    val kind = wordUnitKind(text, target)
    if (kind == 3) {
        return if (text[target] == '\r' && target + 1 < text.length && text[target + 1] == '\n') target + 2 else target + 1
    }
    while (target < text.length && wordUnitKind(text, target) == kind) {
        target = editorNextSymbolOffset(text, target)
    }
    while (target < text.length && wordUnitKind(text, target) == 0) {
        target = editorNextSymbolOffset(text, target)
    }
    return target
}

/** Home 只在当前视觉行内切换，纯空白视觉行直接定位起点。 */
internal fun editorSmartHomeOffset(text: CharSequence, start: Int, end: Int, caret: Int): Int {
    var firstText = start
    while (firstText < end && (text[firstText] == ' ' || text[firstText] == '\t')) firstText++
    return if (firstText == end || caret == firstText) start else firstText
}

internal fun editorPageRowCount(availableHeight: Float, lineHeight: Float): Int =
    ((availableHeight / lineHeight).toInt() - 1).coerceAtLeast(1)
