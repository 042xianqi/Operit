package com.ai.assistance.operit.ui.features.conversation.workspace.editor

/** 偏移使用 UTF-16；没有配对位置时仅标记当前括号，不改写文档。 */
internal data class EditorBracketMatch(val anchor: Int, val partner: Int?)

private const val EDITOR_OPEN_BRACKETS = "([{"
private const val EDITOR_CLOSE_BRACKETS = ")]}"

internal fun editorBracketAnchor(text: CharSequence, cursor: Int, ignored: (Int) -> Boolean = { false }): Int? {
    if (cursor !in 0..text.length) return null
    fun eligible(offset: Int): Boolean = offset in text.indices &&
        (text[offset] in EDITOR_OPEN_BRACKETS || text[offset] in EDITOR_CLOSE_BRACKETS) && !ignored(offset)
    // 光标所在字符优先，跳到配对字符前方后可以原路跳回。
    return when {
        eligible(cursor) -> cursor
        eligible(cursor - 1) -> cursor - 1
        else -> null
    }
}

/** 扫描与文件类型无关；调用方用现有词法范围排除字符串和注释。 */
internal fun findEditorBracketMatch(
    text: CharSequence,
    cursor: Int,
    ignored: (Int) -> Boolean = { false },
    checkCancelled: () -> Unit = {},
): EditorBracketMatch? {
    val anchor = editorBracketAnchor(text, cursor, ignored) ?: return null
    val forward = text[anchor] in EDITOR_OPEN_BRACKETS
    fun counterpart(char: Char): Char {
        val open = EDITOR_OPEN_BRACKETS.indexOf(char)
        return if (open >= 0) EDITOR_CLOSE_BRACKETS[open] else EDITOR_OPEN_BRACKETS[EDITOR_CLOSE_BRACKETS.indexOf(char)]
    }
    val expected = ArrayList<Char>()
    expected.add(counterpart(text[anchor]))
    val step = if (forward) 1 else -1
    var index = anchor + step
    checkCancelled()
    while (index in text.indices) {
        if ((index and 511) == 0) checkCancelled()
        val char = text[index]
        val opening = char in EDITOR_OPEN_BRACKETS
        if ((opening || char in EDITOR_CLOSE_BRACKETS) && !ignored(index)) {
            if (opening == forward) {
                expected.add(counterpart(char))
            } else {
                // 混合类型交叉时不能越过错误位置，误画出一对结构括号。
                if (char != expected.last()) return EditorBracketMatch(anchor, null)
                expected.removeAt(expected.lastIndex)
                if (expected.isEmpty()) return EditorBracketMatch(anchor, index)
            }
        }
        index += step
    }
    return EditorBracketMatch(anchor, null)
}
