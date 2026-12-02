package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio

import com.ai.assistance.operit.data.theme.script.authoring.ThemeSourceCapabilities
import com.ai.assistance.operit.data.theme.script.authoring.ThemeSourceCompletions
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.CompletionItem
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.CompletionItemKind
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.CompletionProvider
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.CompletionTextEdit
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.JavaScriptCompletionProvider

/** 主题约束只负责提供候选，弹层、键盘与实际文档修改由共享编辑器持有。 */
internal class ThemeStudioCompletionProvider(
    private val file: String,
    private val assets: Map<String, String>,
) : CompletionProvider {
    private val javascript = JavaScriptCompletionProvider()
    private val capabilities by lazy { ThemeSourceCapabilities.fields().filter { it.id.startsWith("context.") } }

    override fun shouldShowCompletion(text: CharSequence, position: Int): Boolean {
        if (position !in 1..text.length) return false
        return text[position - 1].let { it.isLetterOrDigit() || it in "\"_:.,{[ \n" }
    }

    override fun getCompletionItems(text: CharSequence, position: Int): List<CompletionItem> {
        if (position !in 0..text.length) return emptyList()
        val source = text.toString()
        if (file.endsWith(".json")) {
            return ThemeSourceCompletions.suggest(file, source, position, assets).map { option ->
                CompletionItem(
                    option.label, option.replacement, option.detail, CompletionItemKind.PROPERTY,
                    CompletionTextEdit(source, option.start, option.end,
                        option.start + option.selectionStart, option.start + option.selectionEnd),
                )
            }
        }
        if (!isJavascriptCode(source, position)) return emptyList()
        val member = Regex("(?<![A-Za-z0-9_$.])(context(?:\\.[A-Za-z_$][A-Za-z0-9_$]*)*)\\.([A-Za-z0-9_$]*)$")
            .find(source.substring(0, position))
        if (member != null) {
            val parent = member.groupValues[1] + "."
            val prefix = member.groupValues[2]
            val start = position - prefix.length
            var end = position
            while (end < source.length && (source[end].isLetterOrDigit() || source[end] in "_$")) end++
            return capabilities.filter {
                it.id.startsWith(parent) && it.id.removePrefix(parent).let { name ->
                    '.' !in name && name != "*" && name != "[]" && name.startsWith(prefix, ignoreCase = true)
                }
            }.map { field ->
                val name = field.id.removePrefix(parent)
                CompletionItem(name, name, field.detail, CompletionItemKind.PROPERTY,
                    CompletionTextEdit(source, start, end, start + name.length, start + name.length))
            }
        }
        return javascript.getCompletionItems(source, position)
    }

    private fun isJavascriptCode(source: String, position: Int): Boolean {
        var quote: Char? = null
        var escaped = false
        var lineComment = false
        var blockComment = false
        var index = 0
        while (index < position) {
            val char = source[index]
            val next = source.getOrNull(index + 1)
            when {
                lineComment -> if (char == '\n' || char == '\r') lineComment = false
                blockComment -> if (char == '*' && next == '/') { blockComment = false; index++ }
                quote != null -> {
                    if (escaped) escaped = false
                    else if (char == '\\') escaped = true
                    else if (char == quote) quote = null
                }
                char == '/' && next == '/' -> { lineComment = true; index++ }
                char == '/' && next == '*' -> { blockComment = true; index++ }
                char == '\'' || char == '"' || char == '`' -> quote = char
            }
            index++
        }
        return quote == null && !lineComment && !blockComment
    }
}