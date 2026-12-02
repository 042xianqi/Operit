package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio.completion

internal enum class JsTokenKind { IDENTIFIER, STRING, NUMBER, SYMBOL, REGEXP }
internal data class JsToken(val text: String, val start: Int, val end: Int, val kind: JsTokenKind)

/** 只做补全需要的词法分析，不执行脚本；模板字符串整体视为文字，避免把插值外正文当代码。 */
internal class ThemeJavaScriptLexing(private val source: String) {
    val tokens = mutableListOf<JsToken>()
    private val excluded = mutableListOf<IntRange>()

    init {
        var index = 0
        while (index < source.length) {
            val start = index
            val char = source[index]
            val next = source.getOrNull(index + 1)
            when {
                char.isWhitespace() -> index++
                char == '/' && next == '/' -> {
                    index += 2
                    while (index < source.length && source[index] !in "\r\n") index++
                    exclude(start, index, true)
                }
                char == '/' && next == '*' -> {
                    index += 2
                    while (index < source.length && !(source[index] == '*' && source.getOrNull(index + 1) == '/')) index++
                    val closed = index < source.length
                    if (closed) index += 2
                    exclude(start, index, !closed)
                }
                char == '\'' || char == '"' || char == '`' -> {
                    val scanned = scanString(start, 0)
                    index = scanned.first
                    val closed = scanned.second
                    exclude(start, index, !closed)
                    tokens += JsToken(source.substring(start, index), start, index, JsTokenKind.STRING)
                }
                char == '/' && beginsRegexp() -> {
                    index++
                    var inClass = false
                    var closed = false
                    while (index < source.length && source[index] !in "\r\n") {
                        val current = source[index++]
                        if (current == '\\') {
                            if (index < source.length) index++
                        } else if (current == '[') inClass = true
                        else if (current == ']') inClass = false
                        else if (current == '/' && !inClass) { closed = true; break }
                    }
                    while (closed && index < source.length && source[index].isLetter()) index++
                    exclude(start, index, !closed)
                    tokens += JsToken(source.substring(start, index), start, index, JsTokenKind.REGEXP)
                }
                isIdentifierStart(char) -> {
                    index++
                    while (index < source.length && isIdentifierPart(source[index])) index++
                    tokens += JsToken(source.substring(start, index), start, index, JsTokenKind.IDENTIFIER)
                }
                char.isDigit() -> {
                    index++
                    while (index < source.length && (source[index].isLetterOrDigit() || source[index] in "._")) index++
                    tokens += JsToken(source.substring(start, index), start, index, JsTokenKind.NUMBER)
                }
                else -> {
                    val symbol = when {
                        source.startsWith("...", index) -> "..."
                        source.startsWith("=>", index) -> "=>"
                        source.startsWith("?.", index) -> "?."
                        else -> char.toString()
                    }
                    index += symbol.length
                    tokens += JsToken(symbol, start, index, JsTokenKind.SYMBOL)
                }
            }
        }
    }

    fun isCode(position: Int): Boolean = excluded.none { position in it }

    private fun exclude(start: Int, end: Int, unfinished: Boolean) {
        // 闭合引号后的光标已经回到代码区；未闭合文字末尾仍禁止补全。
        excluded += (start + 1)..(if (unfinished) end else end - 1)
    }

    private fun scanString(start: Int, depth: Int): Pair<Int, Boolean> {
        if (depth >= 64) return source.length to false
        val quote = source[start]
        var index = start + 1
        while (index < source.length) {
            val char = source[index++]
            when {
                char == '\\' -> if (index < source.length) index++
                char == quote -> return index to true
                quote == '`' && char == '$' && source.getOrNull(index) == '{' -> {
                    index = skipTemplateExpression(index + 1, depth + 1)
                }
            }
        }
        return index to false
    }

    private fun skipTemplateExpression(start: Int, depth: Int): Int {
        var index = start
        var braces = 1
        while (index < source.length) {
            val char = source[index]
            val next = source.getOrNull(index + 1)
            when {
                char == '\'' || char == '"' || char == '`' -> index = scanString(index, depth).first
                char == '/' && next == '/' -> {
                    index += 2
                    while (index < source.length && source[index] !in "\r\n") index++
                }
                char == '/' && next == '*' -> {
                    val close = source.indexOf("*/", index + 2)
                    index = if (close >= 0) close + 2 else source.length
                }
                char == '{' -> { braces++; index++ }
                char == '}' -> {
                    index++
                    braces--
                    if (braces == 0) return index
                }
                else -> index++
            }
        }
        return index
    }

    private fun beginsRegexp(): Boolean {
        val previous = tokens.lastOrNull() ?: return true
        if (previous.text == ")") {
            var depth = 0
            for (index in tokens.indices.reversed()) {
                if (tokens[index].text == ")") depth++
                if (tokens[index].text == "(" && --depth == 0) {
                    return tokens.getOrNull(index - 1)?.text in setOf("if", "while", "for", "with")
                }
            }
            return false
        }
        return previous.text in setOf("=", "(", "[", "{", ",", ":", ";", "!", "?", "+", "-", "*", "/", "%", "&", "|", "^", "~", "<", ">", "=>", "return", "throw", "case", "typeof", "void", "delete", "in", "of")
    }

    companion object {
        fun isIdentifierStart(char: Char): Boolean = char.isLetter() || char == '_' || char == '$'
        fun isIdentifierPart(char: Char): Boolean = isIdentifierStart(char) || char.isDigit()
    }
}
