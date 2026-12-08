package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio.completion

import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.CompletionItemKind

internal data class JsScope(var start: Int, val end: Int, var function: Boolean = false)
internal data class JsSymbol(
    val name: String, val scope: JsScope, val declared: Int,
    val kind: CompletionItemKind, val initializer: Int? = null, val parameter: Boolean = false, val themeContext: Boolean = false,
    val declarationStart: Int = declared,
)

/** 使用词法括号和声明建立当前文件的有限作用域索引，不把正文里出现过的词全部当变量。 */
internal class ThemeJavaScriptSymbols(val tokens: List<JsToken>, val source: String) {
    private val sourceLength = source.length
    val pairs = mutableMapOf<Int, Int>()
    private val root = JsScope(0, sourceLength + 1, true)
    private val scopes = mutableListOf(root)
    private val braceScopes = mutableMapOf<Int, JsScope>()
    private val symbols = mutableListOf<JsSymbol>()
    private val controls = setOf("if", "for", "while", "switch", "with", "catch")
    private val themeEntryPoints = setOf("render", "textDecorators")

    init {
        val stack = mutableListOf<Int>()
        tokens.forEachIndexed { index, token ->
            when (token.text) {
                "(", "[", "{" -> stack += index
                ")", "]", "}" -> {
                    val open = stack.lastOrNull()
                    if (open != null && tokens[open].text == when (token.text) { ")" -> "("; "]" -> "["; else -> "{" }) {
                        stack.removeAt(stack.lastIndex)
                        pairs[open] = index
                        pairs[index] = open
                    }
                }
            }
        }
        tokens.forEachIndexed { index, token ->
            if (token.text == "{") {
                val scope = JsScope(token.start, pairs[index]?.let { tokens[it].end } ?: (sourceLength + 1))
                braceScopes[index] = scope
                scopes += scope
            }
        }
        collectFunctions()
        collectLoopAndCatchScopes()
        collectDeclarations()
    }

    fun visible(position: Int): List<JsSymbol> {
        val active = scopes.filter { position >= it.start && position < it.end }
            .sortedBy { it.end - it.start }
        // 内层同名绑定遮蔽外层，未到声明位置的词法绑定也不能暴露外层同名对象的成员。
        val result = linkedMapOf<String, JsSymbol>()
        for (scope in active) {
            for (symbol in symbols.filter { it.scope === scope }.sortedByDescending { it.declared }) {
                if (symbol.name !in result) result[symbol.name] = symbol
            }
        }
        return result.values.toList()
    }

    fun isAvailable(symbol: JsSymbol, position: Int): Boolean = symbol.declared <= position

    private fun scopeAt(position: Int): JsScope = scopes.filter { position >= it.start && position < it.end }
        .minBy { it.end - it.start }

    private fun parentOf(scope: JsScope): JsScope = scopes.filter {
        it !== scope && it.start <= scope.start && it.end >= scope.end
    }.minBy { it.end - it.start }

    private fun collectFunctions() {
        for ((body, scope) in braceScopes) {
            val previous = tokens.getOrNull(body - 1) ?: continue
            if (previous.text != ")") continue
            val open = pairs[body - 1] ?: continue
            val nameIndex = open - 1
            val name = tokens.getOrNull(nameIndex) ?: continue
            if (name.text in controls) continue
            if (name.kind != JsTokenKind.IDENTIFIER && !(name.text == "*" && tokens.getOrNull(nameIndex - 1)?.text == "function")) continue
            scope.start = tokens[open].start
            scope.function = true
            addParameters(open + 1, body - 1, scope, name.text in themeEntryPoints)
            val functionIndex = when {
                name.text == "function" -> nameIndex
                tokens.getOrNull(nameIndex - 1)?.text == "function" -> nameIndex - 1
                tokens.getOrNull(nameIndex - 1)?.text == "*" && tokens.getOrNull(nameIndex - 2)?.text == "function" -> nameIndex - 2
                else -> null
            }
            if (functionIndex != null && name.kind == JsTokenKind.IDENTIFIER && name.text != "function") {
                val expression = tokens.getOrNull(functionIndex - 1)?.text in setOf("=", ":", "(", ",", "return", "=>")
                symbols += JsSymbol(name.text, if (expression) scope else parentOf(scope), 0, CompletionItemKind.FUNCTION)
            }
        }
        tokens.forEachIndexed { arrow, token ->
            if (token.text != "=>") return@forEachIndexed
            val last = tokens.getOrNull(arrow - 1) ?: return@forEachIndexed
            val open = if (last.text == ")") pairs[arrow - 1] else null
            val first = if (open != null) open + 1 else arrow - 1
            val end = if (open != null) arrow - 1 else arrow
            val body = arrow + 1
            val scope = braceScopes[body]?.also { it.function = true; it.start = tokens[first].start }
                ?: JsScope(tokens[first].start, expressionEnd(body), true).also { scopes += it }
            val header = open ?: (arrow - 1)
            val themeContext = tokens.getOrNull(header - 1)?.text in setOf("=", ":") &&
                tokens.getOrNull(header - 2)?.text in themeEntryPoints
            addParameters(first, end, scope, themeContext)
        }
    }

    private fun collectLoopAndCatchScopes() {
        tokens.forEachIndexed { index, token ->
            if (token.text !in setOf("for", "catch") || tokens.getOrNull(index + 1)?.text != "(") return@forEachIndexed
            val close = pairs[index + 1] ?: return@forEachIndexed
            val body = close + 1
            val end = braceScopes[body]?.end ?: expressionEnd(body)
            val scope = JsScope(token.start, end)
            scopes += scope
            if (token.text == "catch") addParameters(index + 2, close, scope)
        }
    }

    private fun addParameters(start: Int, end: Int, scope: JsScope, themeContext: Boolean = false) {
        var index = start
        var expectName = true
        while (index < end) {
            val token = tokens[index]
            if (expectName && token.text == "...") { index++; continue }
            if (expectName && token.kind == JsTokenKind.IDENTIFIER) {
                symbols += JsSymbol(token.text, scope, 0, CompletionItemKind.VARIABLE, parameter = true, themeContext = themeContext && index == start)
            }
            expectName = token.text == ","
            index = pairs[index]?.takeIf { it > index }?.plus(1) ?: (index + 1)
        }
    }

    private fun collectDeclarations() {
        tokens.forEachIndexed { declaration, token ->
            if (token.text !in setOf("let", "const", "var")) return@forEachIndexed
            // 属性名 let/const/var 不构成声明。
            if (tokens.getOrNull(declaration - 1)?.text in setOf(".", "?.")) return@forEachIndexed
            var index = declaration + 1
            while (index < tokens.size) {
                val name = tokens[index]
                if (name.kind != JsTokenKind.IDENTIFIER) break
                var scope = scopeAt(token.start)
                if (token.text == "var") {
                    scope = scopes.filter { it.function && token.start >= it.start && token.start < it.end }
                        .minBy { it.end - it.start }
                }
                val initializer = if (tokens.getOrNull(index + 1)?.text == "=") index + 2 else null
                symbols += JsSymbol(name.text, scope, if (token.text == "var") 0 else name.end, CompletionItemKind.VARIABLE, initializer, declarationStart = token.start)
                index += 1
                while (index < tokens.size) {
                    val current = tokens[index]
                    if (lineBreakBefore(index) && current.kind == JsTokenKind.IDENTIFIER && tokens[index - 1].let {
                        it.kind != JsTokenKind.SYMBOL || it.text in setOf(")", "]", "}")
                    }) break
                    if (current.text in setOf(",", ";", ")", "}", "in", "of")) break
                    if (index > declaration + 1 && current.text in setOf("let", "const", "var", "return", "function")) break
                    index = pairs[index]?.takeIf { it > index }?.plus(1) ?: (index + 1)
                }
                if (tokens.getOrNull(index)?.text != ",") break
                index++
            }
        }
    }

    fun lineBreakBefore(index: Int): Boolean {
        if (index !in 1 until tokens.size) return false
        return source.substring(tokens[index - 1].end, tokens[index].start).any { it == '\n' || it == '\r' }
    }

    private fun expressionEnd(start: Int): Int {
        var index = start
        while (index < tokens.size) {
            if (index > start && lineBreakBefore(index) && tokens[index].kind == JsTokenKind.IDENTIFIER &&
                tokens[index - 1].let { it.kind != JsTokenKind.SYMBOL || it.text in setOf(")", "]", "}") }) return tokens[index].start
            // 分隔符前仍是表达式内的插入位置，跨过分隔符后才离开参数作用域。
            if (tokens[index].text in setOf(",", ";", ")", "]", "}")) return tokens[index].end
            index = pairs[index]?.takeIf { it > index }?.plus(1) ?: (index + 1)
        }
        return sourceLength + 1
    }
}
