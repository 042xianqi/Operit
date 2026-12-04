package com.ai.assistance.operit.ui.features.conversation.workspace.editor.editing

import com.ai.assistance.operit.ui.features.conversation.workspace.editor.CommentSyntax

/** 仅检查选区紧邻的一层，不向外搜索其他语法范围。返回的两端均为符号位置。 */
internal fun editorSelectionPair(
    text: CharSequence, start: Int, end: Int, opening: Char, closing: Char, syntax: CommentSyntax?,
): IntRange? {
    val candidates = listOf(start to end - 1, start - 1 to end, start - 1 to end - 1, start to end)
    return candidates.firstOrNull { (left, right) ->
        left >= 0 && right < text.length && left < right && text[left] == opening && text[right] == closing &&
            isSingleSelectionPair(text, left, right, opening, closing, syntax)
    }?.let { (left, right) -> left..right }
}

private fun isSingleSelectionPair(
    text: CharSequence, start: Int, end: Int, opening: Char, closing: Char, syntax: CommentSyntax?,
): Boolean {
    fun escaped(offset: Int): Boolean {
        var preceding = offset - 1
        while (preceding >= 0 && text[preceding] == '\\') preceding--
        return (offset - preceding - 1) % 2 != 0
    }
    if (opening == closing) {
        if (escaped(start) || escaped(end)) return false
        // 两个相邻字符串的最外引号不属于同一配对，不能一起删除。
        return (start + 1 until end).none { text[it] == closing && !escaped(it) }
    }
    val expected = ArrayDeque<Char>().apply { addLast(closing) }
    var quote: Char? = null
    var lineComment = false
    var blockComment = false
    var offset = start + 1
    fun starts(token: String): Boolean = token.isNotEmpty() && offset + token.length <= end + 1 &&
        token.indices.all { text[offset + it] == token[it] }
    while (offset <= end) {
        val char = text[offset]
        if (lineComment) {
            if (char == '\n') lineComment = false
            offset++
            continue
        }
        if (blockComment) {
            val close = checkNotNull(syntax?.blockEnd)
            if (starts(close)) { blockComment = false; offset += close.length } else offset++
            continue
        }
        if (quote != null) {
            if (char == quote && !escaped(offset)) quote = null
            offset++
            continue
        }
        val blockStart = syntax?.blockStart
        val comment = syntax?.linePrefixes?.firstOrNull(::starts)
        when {
            blockStart != null && starts(blockStart) -> { blockComment = true; offset += blockStart.length }
            comment != null -> { lineComment = true; offset += comment.length }
            (char == '\'' || char == '"' || char == '`') && !escaped(offset) &&
                !(char == '\'' && text.getOrNull(offset - 1)?.isLetterOrDigit() == true && text.getOrNull(offset + 1)?.isLetterOrDigit() == true) -> {
                quote = char
                offset++
            }
            char in "([{" -> {
                expected.addLast(checkNotNull(editorClosingCharacter(char)))
                offset++
            }
            char in ")]}" -> {
                if (char != expected.removeLast()) return false
                if (expected.isEmpty()) return offset == end
                offset++
            }
            else -> offset++
        }
    }
    return false
}
