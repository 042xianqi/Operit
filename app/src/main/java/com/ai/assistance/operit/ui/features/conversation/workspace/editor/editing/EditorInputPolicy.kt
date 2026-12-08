package com.ai.assistance.operit.ui.features.conversation.workspace.editor.editing

import com.ai.assistance.operit.ui.features.conversation.workspace.editor.CommentSyntax

/** 只记录本会话自动生成的半角字符，偏移使用 UTF-16。 */
internal data class EditorAutoPair(val opening: Int, val closing: Int, val open: Char, val close: Char) {
    fun afterEdit(start: Int, end: Int, insertedLength: Int): EditorAutoPair? {
        if (opening in start until end || closing in start until end) return null
        val delta = insertedLength - (end - start)
        fun moved(offset: Int): Int = if (offset >= end) offset + delta else offset
        return copy(opening = moved(opening), closing = moved(closing))
    }
}

internal fun editorClosingCharacter(opening: Char): Char? = when (opening) {
    '(' -> ')'
    '[' -> ']'
    '{' -> '}'
    '\'', '"' -> opening
    else -> null
}

internal data class EditorInputContext(val literal: Boolean, val comment: Boolean, val multilineLiteral: Boolean)

/** 输入决策同步读取当前文本，避免使用尚未完成的异步高亮快照。 */
internal fun editorInputContext(text: CharSequence, end: Int, syntax: CommentSyntax?): EditorInputContext =
    scanEditorInput(text, end, syntax)

private fun scanEditorInput(
    text: CharSequence,
    end: Int,
    syntax: CommentSyntax?,
    visitBracket: ((Int, Char) -> Boolean)? = null,
): EditorInputContext {
    var quote: Char? = null
    var delimiter = ""
    var triple = false
    var lineComment = false
    var blockComment = false
    var multilineLiteral = false
    var index = 0
    val limit = end.coerceIn(0, text.length)
    fun starts(token: String): Boolean = token.isNotEmpty() && index + token.length <= limit &&
        token.indices.all { text[index + it] == token[it] }
    while (index < limit) {
        val char = text[index]
        when {
            lineComment -> { if (char == '\n') lineComment = false; index++ }
            blockComment -> {
                val blockEnd = syntax?.blockEnd
                if (blockEnd != null && starts(blockEnd)) { blockComment = false; index += blockEnd.length }
                else index++
            }
            quote != null -> {
                if (char == '\n') multilineLiteral = true
                when {
                    char == '\\' -> {
                        if (text.getOrNull(index + 1) == '\n') multilineLiteral = true
                        index += 2
                    }
                    starts(delimiter) -> { quote = null; triple = false; index += delimiter.length }
                    else -> index++
                }
            }
            syntax?.blockStart?.let(::starts) == true -> {
                blockComment = true
                index += syntax.blockStart!!.length
            }
            syntax?.linePrefixes?.any(::starts) == true -> { lineComment = true; index++ }
            char == '\'' || char == '"' || char == '`' -> {
                quote = char
                triple = char != '`' && starts(char.toString().repeat(3))
                delimiter = if (triple) char.toString().repeat(3) else char.toString()
                index += delimiter.length
            }
            else -> {
                if (visitBracket != null && char in "()[]{}" && !visitBracket(index, char)) break
                index++
            }
        }
    }
    return EditorInputContext(quote != null, lineComment || blockComment, multilineLiteral)
}

/** 给可保留的自动右花括号找前方尚缺闭合符的开括号。 */
internal fun editorUnclosedBraceBeforePair(
    text: CharSequence,
    closingOffset: Int,
    syntax: CommentSyntax?,
): Int? {
    val openingOffset = closingOffset - 1
    if (openingOffset <= 0) return null
    val pending = ArrayDeque<Int>()
    var outerOpening: Int? = null
    var depth = 1
    scanEditorInput(text, text.length, syntax) { offset, char ->
        if (offset < openingOffset) {
            if (char in "([{") {
                pending.addLast(offset)
            } else {
                val previous = pending.lastOrNull()
                if (previous != null && editorClosingCharacter(text[previous]) == char) {
                    pending.removeLast()
                } else {
                    pending.clear()
                }
            }
            return@scanEditorInput true
        }
        // 跳过新括号对。前方最近的未闭合符号必须是花括号。
        if (offset == openingOffset) outerOpening = pending.lastOrNull()?.takeIf { text[it] == '{' }
        if (outerOpening == null) return@scanEditorInput false
        // 统计后文的花括号层级，原有闭合符足够时维持成对退格。
        if (offset > closingOffset) {
            if (char == '{') depth++
            if (char == '}') depth--
        }
        depth > 0
    }
    return outerOpening?.takeIf { depth > 0 }
}

internal fun editorShouldAutoPair(
    text: CharSequence,
    cursor: Int,
    opening: Char,
    syntax: CommentSyntax?,
): Boolean {
    if (editorClosingCharacter(opening) == null) return false
    val context = editorInputContext(text, cursor, syntax)
    if (context.literal || context.comment) return false
    val previous = text.getOrNull(cursor - 1)
    val next = text.getOrNull(cursor)
    fun word(char: Char?): Boolean = char != null && (char.isLetterOrDigit() || char == '_' || char == '$')
    if (opening == '\'' || opening == '"') {
        if (previous == '\\' || word(previous) || word(next)) return false
    }
    return next == null || next.isWhitespace() || next in ")]},;:."
}

/** 智能粘贴只在已知代码语言的行首缩进中工作，字符串内容保持原样。 */
internal fun editorReindentPaste(
    pasted: String,
    destination: CharSequence,
    cursor: Int,
    tabWidth: Int,
    language: String?,
    syntax: CommentSyntax?,
): String {
    if ('\n' !in pasted || language?.lowercase() !in setOf(
            "javascript", "typescript", "json", "kotlin", "java", "dart", "c", "cpp", "csharp", "css", "scss", "less"
        )) return pasted
    val lineStart = destination.lastIndexOf('\n', cursor - 1).let { it + 1 }
    val target = destination.subSequence(lineStart, cursor).toString()
    if (target.any { it != ' ' && it != '\t' }) return pasted
    val context = editorInputContext(destination, cursor, syntax)
    if (context.literal || context.comment) return pasted
    // 多行字符串内部的空白属于数据，不对整段内容进行缩进改写。
    if (editorInputContext(pasted, pasted.length, syntax).multilineLiteral) return pasted
    val lines = pasted.split('\n')
    fun width(prefix: String): Int = prefix.sumOf { if (it == '\t') tabWidth else 1 }
    val prefixes = lines.filter { it.any { char -> char != ' ' && char != '\t' } }
        .map { it.takeWhile { char -> char == ' ' || char == '\t' } }
    val common = prefixes.minOfOrNull(::width) ?: return pasted
    fun removeIndent(line: String): String {
        var index = 0
        var removed = 0
        while (index < line.length && removed < common && (line[index] == ' ' || line[index] == '\t')) {
            removed += if (line[index] == '\t') tabWidth else 1
            index++
        }
        // 混合制表符跨过公共缩进边界时，仅把该边界字符剩余部分转为空格。
        return " ".repeat((removed - common).coerceAtLeast(0)) + line.substring(index)
    }
    return lines.mapIndexed { index, line ->
        if (line.all { it == ' ' || it == '\t' }) line
        else (if (index == 0) "" else target) + removeIndent(line)
    }.joinToString("\n")
}
