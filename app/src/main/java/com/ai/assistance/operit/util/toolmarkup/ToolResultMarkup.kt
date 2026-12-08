package com.ai.assistance.operit.util.toolmarkup

import com.ai.assistance.operit.core.chat.protocol.ChatMarkupRegex

/** 工具结果的外层边界与正文提取；正文中的 XML 和代码保持原样。 */
object ToolResultMarkup {
    private val contentWrapper = Regex(
        """\s*<content>([\s\S]*)</content>\s*""",
        RegexOption.IGNORE_CASE,
    )

    /** 输入是单个工具结果的 body，兼容历史记录中没有 content 包裹的正文。 */
    fun contentFromBody(body: String): String {
        val wrapper = contentWrapper.matchEntire(body)
        return if (wrapper != null) wrapper.groupValues[1] else body
    }

    /** 内部自闭合标签不代表工具结果闭合，多个结果也不能作为单个块解析。 */
    fun isCompleteBlock(block: String): Boolean = completeBlockBody(block) != null

    /** 输入是已经分离的完整工具结果块，禁止从混合消息跨块提取正文。 */
    fun contentFromBlock(block: String): String {
        val body = requireNotNull(completeBlockBody(block)) { "Expected one complete tool result block" }
        return block.substring(contentRange(block, body))
    }

    /** 用原始字符串的索引比较或恢复完整正文，不在检查时创建大字符串。 */
    internal fun trimmedContentRangeFromBlock(block: String): IntRange? {
        val body = completeBlockBody(block) ?: return null
        val content = contentRange(block, body)
        return trimRange(block, content.first, content.last + 1)
    }

    private fun completeBlockBody(block: String): IntRange? {
        val range = trimRange(block, 0, block.length)
        if (range.isEmpty()) return null
        val end = range.last + 1
        if (ChatMarkupRegex.toolResultSelfClosingTag.toPattern().matcher(block).region(range.first, end).matches()) {
            return range.first until range.first
        }
        val result = ChatMarkupRegex.toolResultAnyPattern.toPattern().matcher(block).region(range.first, end)
        if (!result.lookingAt() || result.end() != end) return null
        return result.start(2) until result.end(2)
    }

    private fun contentRange(block: String, body: IntRange): IntRange {
        val wrapper = contentWrapper.toPattern().matcher(block).region(body.first, body.last + 1)
        return if (wrapper.matches()) wrapper.start(1) until wrapper.end(1) else body
    }

    private fun trimRange(text: String, start: Int, end: Int): IntRange {
        var first = start
        var limit = end
        while (first < limit && text[first].isWhitespace()) first++
        while (limit > first && text[limit - 1].isWhitespace()) limit--
        return first until limit
    }
}
