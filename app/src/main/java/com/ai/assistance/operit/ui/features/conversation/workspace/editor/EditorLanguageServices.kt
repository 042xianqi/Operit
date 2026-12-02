package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** 先验证 JSON，再仅整理字符串之外的空白，保留数值精度、转义和重复键原文。 */
internal fun formatEditorJson(source: String, indent: String): String {
    require(indent.isNotEmpty() && indent.all { it == ' ' || it == '\t' })
    Json.parseToJsonElement(source)
    validateEditorJsonLiterals(source)
    return buildString(source.length) {
        var depth = 0
        var quoted = false
        var escaped = false
        var previous = '\u0000'
        fun newline() { append('\n'); repeat(depth) { append(indent) } }
        for (char in source) {
            if (quoted) {
                append(char)
                if (escaped) escaped = false
                else if (char == '\\') escaped = true
                else if (char == '"') quoted = false
                continue
            }
            if (char in " \t\r\n") continue
            when (char) {
                '"' -> {
                    if (previous == '{' || previous == '[') newline()
                    quoted = true
                    append(char)
                }
                '{', '[' -> {
                    if (previous == '{' || previous == '[') newline()
                    append(char)
                    depth++
                }
                '}', ']' -> {
                    depth--
                    if (previous != '{' && previous != '[') newline()
                    append(char)
                }
                ',' -> { append(char); newline() }
                ':' -> append(": ")
                else -> {
                    if (previous == '{' || previous == '[') newline()
                    append(char)
                }
            }
            previous = char
        }
    }
}

// 逐个核对原文中的裸值，重复键覆盖之前的非法数字也必须拒绝。
private val editorJsonLiteral = Regex("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?|true|false|null")
private fun validateEditorJsonLiterals(source: String) {
    var index = 0
    while (index < source.length) {
        when {
            source[index] == '"' -> {
                index++
                while (index < source.length) {
                    val char = source[index++]
                    if (char == '"') break
                    if (char < ' ') throw SerializationException("Unescaped control character at offset " + (index - 1))
                    if (char == '\\') index++
                }
            }
            source[index] in "{}[],: \t\r\n" -> index++
            else -> {
                val start = index
                while (index < source.length && source[index] !in "{}[],: \t\r\n") index++
                if (!editorJsonLiteral.matches(source.substring(start, index))) {
                    throw SerializationException("Invalid JSON literal at offset $start")
                }
            }
        }
    }
}

/** 区间使用 UTF-16，结束位置不包含在错误范围内；零长度范围表示文件末尾等插入点。 */
data class EditorDiagnostic(val start: Int, val end: Int, val message: String) {
    init { require(start >= 0 && end >= start) }
    internal fun contains(cursor: Int): Boolean = if (start == end) cursor == start else cursor in start until end
}

/** 诊断与原文绑定，文档变化后不能继续用旧坐标绘制。 */
data class EditorDiagnosticSnapshot(val source: String, val diagnostics: List<EditorDiagnostic>)

internal fun diagnosticRowRange(diagnostic: EditorDiagnostic, row: EditorVisualRow, text: CharSequence): IntRange? {
    if (diagnostic.start > text.length || diagnostic.end > text.length) return null
    if (diagnostic.start == diagnostic.end) {
        return if (diagnostic.start in row.start..row.end) diagnostic.start..diagnostic.start else null
    }
    val start = maxOf(diagnostic.start, row.start)
    val end = minOf(diagnostic.end, row.end)
    if (end <= start) {
        // 语法错误落在换行符上时，在所属行末保留可见标记。
        return if (diagnostic.start == row.end && row.end < text.length &&
            text[row.end] in "\r\n" && diagnostic.end > row.end) row.end..row.end else null
    }
    return editorSnapOffsetToCharacterBoundary(text, start)..editorExpandOffsetToCharacterEnd(text, end)
}
