package com.ai.assistance.operit.ui.common.markdown

import androidx.compose.runtime.compositionLocalOf
import com.ai.assistance.operit.core.chat.protocol.ChatMarkupRegex
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering.isVisibleChatMarkdownNode
import com.ai.assistance.operit.util.markdown.MarkdownNodeStable
import com.ai.assistance.operit.util.markdown.MarkdownProcessorType

/** 只向主控下已展开的过程节点传递，不接管工具详情弹窗。 */
internal val LocalMarkdownProcessExpanded = compositionLocalOf { false }

/** 总控收起时容器保持原槽位，只隐藏其中的非原生正文。 */
internal val LocalMarkdownProcessContentHidden = compositionLocalOf { false }

internal fun markdownProcessTag(node: MarkdownNodeStable): String? {
    if (node.type != MarkdownProcessorType.XML_BLOCK) return null
    return ChatMarkupRegex.normalizeToolLikeTagName(ChatMarkupRegex.extractOpeningTagName(node.content)?.lowercase())
}

internal fun isMarkdownProcessNode(node: MarkdownNodeStable, showThinkingProcess: Boolean): Boolean =
    when (markdownProcessTag(node)) {
        "tool", "tool_result", "search" -> true
        "think", "thinking" -> showThinkingProcess
        else -> false
    }

/** 与 Canvas 的原生入口共用围栏解析器；不会检查 XML 子节点或读取工具结果里的内容。 */
internal fun isNativeA2uiNode(node: MarkdownNodeStable, hasA2uiOwner: Boolean): Boolean {
    if (!hasA2uiOwner) return false
    return when (node.type) {
        MarkdownProcessorType.CODE_BLOCK -> extractFencedCodeBlockContent(node.content).language == "a2ui"
        in markdownBodyContainerTypes -> node.children.any { isNativeA2uiNode(it, hasA2uiOwner) }
        else -> false
    }
}

/** 只在已完成且过程之间含正文、末尾仍有正文时，用总用时控制整个前缀。 */
internal fun completedProcessEnd(
    nodes: List<MarkdownNodeStable>,
    collapseEnabled: Boolean = true,
    streaming: Boolean = false,
    showThinkingProcess: Boolean = true,
    showStatusTags: Boolean = true,
    hasA2uiOwner: Boolean = false,
): Int {
    if (!collapseEnabled || streaming) return -1
    val first = nodes.indexOfFirst { isMarkdownProcessNode(it, showThinkingProcess) }
    if (first < 0) return -1
    val last = nodes.indexOfLast { isMarkdownProcessNode(it, showThinkingProcess) }
    if ((first + 1 until last).none { nodes[it].isOrdinaryBody(showThinkingProcess, showStatusTags, hasA2uiOwner) }) {
        return -1
    }
    val answerStart = (last + 1 until nodes.size).firstOrNull {
        nodes[it].isOrdinaryBody(showThinkingProcess, showStatusTags, hasA2uiOwner)
    } ?: return -1
    return answerStart - 1
}

internal fun MarkdownNodeStable.isOrdinaryBody(
    showThinkingProcess: Boolean,
    showStatusTags: Boolean,
    hasA2uiOwner: Boolean,
): Boolean {
    if (type == MarkdownProcessorType.HTML_BREAK) return false
    if (isMarkdownProcessNode(this, showThinkingProcess) || markdownProcessTag(this) == "status") return false
    if (!isVisibleChatMarkdownNode(this, showThinkingProcess, showStatusTags)) return false
    if (type in markdownBodyContainerTypes) {
        return children.any { it.isOrdinaryBody(showThinkingProcess, showStatusTags, hasA2uiOwner) }
    }
    if (isNativeA2uiNode(this, hasA2uiOwner)) return false
    return content.isNotBlank() || children.any { it.isOrdinaryBody(showThinkingProcess, showStatusTags, hasA2uiOwner) }
}

internal fun responseProcessKey(timestamp: Long, variant: Int): String =
    "single-process-$timestamp/$variant"
