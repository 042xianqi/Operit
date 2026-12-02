package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio

import com.ai.assistance.operit.data.theme.script.authoring.ThemeSourceCapabilities
import com.ai.assistance.operit.data.theme.script.authoring.ThemeSourceCompletions
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.CompletionItem
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.CompletionItemKind
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.CompletionProvider
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.completion.CompletionTextEdit
import com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio.completion.ThemeJavaScriptCompletionService

/** 主题约束只负责提供候选，弹层、键盘与实际文档修改由共享编辑器持有。 */
internal class ThemeStudioCompletionProvider(
    private val file: String,
    private val assets: Map<String, String>,
) : CompletionProvider {
    private val capabilities by lazy { ThemeSourceCapabilities.fields().filter { it.id.startsWith("context.") } }

    private val javascript = ThemeJavaScriptCompletionService { capabilities }
    override fun shouldShowCompletion(text: CharSequence, position: Int): Boolean {
        if (position !in 1..text.length) return false
        return text[position - 1].let {
            if (file.endsWith(".json")) it.isLetterOrDigit() || it in "\"_:.,{[ \n"
            else it.isLetterOrDigit() || it in "_$."
        }
    }

    override fun getCompletionItems(text: CharSequence, position: Int): List<CompletionItem> {
        if (position !in 0..text.length) return emptyList()
        val source = text.toString()
        if (file.endsWith(".json")) {
            return ThemeSourceCompletions.suggest(file, source, position, assets).filter { option ->
                source.substring(option.start, option.end) != option.replacement
            }.map { option ->
                CompletionItem(
                    option.label, option.replacement, option.detail, CompletionItemKind.PROPERTY,
                    CompletionTextEdit(source, option.start, option.end,
                        option.start + option.selectionStart, option.start + option.selectionEnd),
                )
            }
        }
        return javascript.complete(source, position)
    }
}
