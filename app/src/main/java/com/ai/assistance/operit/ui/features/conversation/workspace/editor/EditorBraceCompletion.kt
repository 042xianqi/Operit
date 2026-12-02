package com.ai.assistance.operit.ui.features.conversation.workspace.editor

/** 只检查本次输入的花括号；既有外层结束括号不能被新块占用。 */
internal fun editorShouldCompleteTypedBrace(text: CharSequence, opening: Int, syntax: CommentSyntax? = null): Boolean {
    if (opening !in text.indices || text[opening] != '{') return false
    var index = 0
    var depth = 0
    var foundOpening = false
    var quote: Char? = null
    var lineComment = false
    var blockComment = false
    val blockStart = syntax?.blockStart
    val blockEnd = syntax?.blockEnd
    while (index < text.length) {
        val char = text[index]
        if (index == opening && (quote != null || lineComment || blockComment)) return false
        when {
            lineComment -> {
                if (char == '\n') lineComment = false
                index++
            }
            blockComment -> {
                if (blockEnd != null && text.startsWith(blockEnd, index)) {
                    blockComment = false
                    index += blockEnd.length
                } else index++
            }
            quote != null -> {
                if (char == '\\') index += 2 else {
                    if (char == quote) quote = null
                    index++
                }
            }
            blockStart != null && blockEnd != null && blockStart.isNotEmpty() && blockEnd.isNotEmpty() && text.startsWith(blockStart, index) -> {
                blockComment = true
                index += blockStart.length
            }
            syntax?.linePrefixes?.any { it.isNotEmpty() && text.startsWith(it, index) } == true -> {
                lineComment = true
                index++
            }
            char == '"' || char == '\'' || char == '`' -> {
                quote = char
                index++
            }
            index == opening -> {
                // 不把新括号计入原文嵌套，保留已有结束括号的原归属。
                foundOpening = true
                index++
            }
            char == '{' -> { depth++; index++ }
            char == '}' -> {
                if (depth == 0) return false
                depth--
                index++
            }
            else -> index++
        }
    }
    return foundOpening
}
