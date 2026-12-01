package com.ai.assistance.operit.ui.common.markdown

import com.ai.assistance.operit.core.chat.protocol.ChatMarkupRegex
import com.ai.assistance.operit.util.markdown.MarkdownFence
import com.ai.assistance.operit.util.markdown.MarkdownNodeStable
import com.ai.assistance.operit.util.markdown.MarkdownProcessorType

/** 有尾答时沿用原回复用时；只有过程里夹着普通正文时，顶部才可折叠。 */
internal data class CompletedResponseProcess(val foldEnd: Int?) {
    fun showsHeader(durationMs: Long): Boolean = foldEnd != null || durationMs > 0L
}

internal fun completedResponseProcess(
    nodes: List<MarkdownNodeStable>,
    collapseEnabled: Boolean = true,
    streaming: Boolean = false,
    showThinkingProcess: Boolean = true,
    hasCardOwner: Boolean = true,
): CompletedResponseProcess? {
    if (!collapseEnabled || streaming) return null
    var lastActivity = -1
    var tailStart = -1
    var hasAnswer = false
    var hasBody = false
    var hasProgressBody = false
    var hasVisibleActivity = false
    for ((index, node) in nodes.withIndex()) {
        when (val role = node.responseProcessRole(hasCardOwner)) {
            ResponseProcessRole.THINKING, ResponseProcessRole.ACTIVITY -> {
                lastActivity = index
                tailStart = -1
                hasAnswer = false
                hasProgressBody = hasBody
                hasVisibleActivity = hasVisibleActivity || showThinkingProcess || role == ResponseProcessRole.ACTIVITY
            }
            ResponseProcessRole.BODY -> {
                hasBody = true
                hasAnswer = true
                if (tailStart < 0) tailStart = index
            }
            ResponseProcessRole.CARD -> {
                // 卡片不算尾答，但若在末次过程之后，应留在可见尾部。
                if (tailStart < 0) tailStart = index
            }
            ResponseProcessRole.OTHER -> Unit
        }
    }
    // 没有真实尾答时（例如在卡片等待输入），过程仍应可见。
    if (lastActivity < 0 || !hasAnswer || (!hasProgressBody && !hasVisibleActivity)) return null
    return CompletedResponseProcess(foldEnd = if (hasProgressBody) tailStart - 1 else null)
}

private enum class ResponseProcessRole { ACTIVITY, THINKING, BODY, CARD, OTHER }

private fun MarkdownNodeStable.responseProcessRole(hasCardOwner: Boolean): ResponseProcessRole {
    if (type == MarkdownProcessorType.XML_BLOCK) {
        val tag = ChatMarkupRegex.normalizeToolLikeTagName(ChatMarkupRegex.extractOpeningTagName(content)?.lowercase())
        return when (tag) {
            "think", "thinking" -> ResponseProcessRole.THINKING
            "tool", "tool_result", "search" -> ResponseProcessRole.ACTIVITY
            "meta", "status" -> ResponseProcessRole.OTHER
            else -> if (content.isNotBlank()) ResponseProcessRole.BODY else ResponseProcessRole.OTHER
        }
    }
    if (type == MarkdownProcessorType.HTML_BREAK) return ResponseProcessRole.OTHER
    if (type == MarkdownProcessorType.CODE_BLOCK && hasCardOwner) {
        val language = MarkdownFence.parse(content.substringBefore('\n'))?.language
        if (language == "a2ui" || language == "a2ui-ref") return ResponseProcessRole.CARD
    }
    return if (content.isNotBlank() || children.any { it.responseProcessRole(hasCardOwner) == ResponseProcessRole.BODY }) {
        ResponseProcessRole.BODY
    } else {
        ResponseProcessRole.OTHER
    }
}

/** 跨过折叠边界的项目必须保留，不能带走尾答。 */
internal fun responseProcessItemVisible(itemEnd: Int, processEnd: Int?, expanded: Boolean): Boolean =
    processEnd == null || expanded || itemEnd > processEnd

internal fun responseProcessKey(timestamp: Long, variant: Int): String =
    "single-process-$timestamp/$variant"
