package com.ai.assistance.operit.ui.common.markdown

import com.ai.assistance.operit.util.markdown.MarkdownNodeStable
import com.ai.assistance.operit.util.markdown.MarkdownProcessorType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompletedProcessTest {
    private fun node(type: MarkdownProcessorType, value: String) = MarkdownNodeStable(type, value, emptyList())
    private fun text(value: String) = node(MarkdownProcessorType.PLAIN_TEXT, value)
    private fun xml(value: String) = node(MarkdownProcessorType.XML_BLOCK, value)
    private val think = xml("<think>思考</think>")
    private val tool = xml("<tool_custom name=\"read_file\"></tool_custom>")
    private val result = xml("<tool_result_custom><content>结果</content></tool_result_custom>")
    private val search = xml("<search>搜索</search>")
    private val hidden = xml("<meta provider=\"openai:responses_reasoning\">隐藏</meta>")
    private val card = node(MarkdownProcessorType.CODE_BLOCK, "````a2ui\n{}\n````")

    @Test fun contiguousProcessKeepsOnlyItsLocalControl() {
        val nodes = listOf(text("前言"), think, tool, hidden, text("\n "), result,
            node(MarkdownProcessorType.HTML_BREAK, "<br>"), card, search, text("答案"))
        assertEquals(-1, completedProcessEnd(nodes, hasA2uiOwner = true))
        assertEquals(-1, completedProcessEnd(listOf(think, text("答案"))))
        assertEquals(-1, completedProcessEnd(listOf(text("仅正文"))))
    }

    @Test fun visibleMarkdownBetweenProcessNodesMakesTheWholePrefixFoldable() {
        val bodies = listOf(
            text("中途说明"),
            node(MarkdownProcessorType.ORDERED_LIST, "1. 列表").copy(children = listOf(text("列表"))),
            text("").copy(children = listOf(node(MarkdownProcessorType.BOLD, "**中途说明**"))),
            xml("<font>可见文字</font>"),
            node(MarkdownProcessorType.CODE_BLOCK, "```json\n{}\n```"),
        )
        for (body in bodies) {
            val nodes = listOf(text("前言"), think, body, tool, result, hidden, card, text("答案"))
            assertEquals(6, completedProcessEnd(nodes, hasA2uiOwner = true))
            assertEquals(-1, completedProcessEnd(nodes, streaming = true, hasA2uiOwner = true))
            assertEquals(-1, completedProcessEnd(nodes, collapseEnabled = false, hasA2uiOwner = true))
            assertEquals(-1, completedProcessEnd(nodes, showThinkingProcess = false, hasA2uiOwner = true))
        }
    }

    @Test fun totalControlRequiresFinalOrdinaryBodyButNotAToolCall() {
        val prefix = listOf(think, text("中途说明"), search, hidden, card)
        assertEquals(-1, completedProcessEnd(prefix, hasA2uiOwner = true))
        assertEquals(4, completedProcessEnd(prefix + text("答案"), hasA2uiOwner = true))
        assertEquals(2, completedProcessEnd(listOf(think, text("中途说明"), think, text("答案"))))
        assertEquals(-1, completedProcessEnd(prefix + xml("<status type=\"completion\"/>"), hasA2uiOwner = true))
    }

    @Test fun progressBetweenThreeBatchesIsNeverTheFinalBody() {
        val process = listOf(tool, result, text("已检查"), tool, result, text("已处理"), tool, result)
        val withoutAnswer = process + listOf(hidden, card)
        assertEquals(-1, completedProcessEnd(withoutAnswer, streaming = true, hasA2uiOwner = true))
        assertEquals(-1, completedProcessEnd(withoutAnswer, hasA2uiOwner = true))
        val withAnswer = withoutAnswer + text("核对结果")
        assertEquals(-1, completedProcessEnd(withAnswer, streaming = true, hasA2uiOwner = true))
        assertEquals(withoutAnswer.lastIndex, completedProcessEnd(withAnswer, hasA2uiOwner = true))
    }

    @Test fun a2uiUsesRealCodeLanguageAndOwnerNotToolOutputOrLiteralExamples() {
        assertTrue(isNativeA2uiNode(card, hasA2uiOwner = true))
        assertFalse(isNativeA2uiNode(card, hasA2uiOwner = false))
        assertFalse(isNativeA2uiNode(text(card.content), hasA2uiOwner = true))
        assertFalse(isNativeA2uiNode(xml("<tool_result><content>${card.content}</content></tool_result>"), true))
        assertFalse(isNativeA2uiNode(node(MarkdownProcessorType.CODE_BLOCK, "```a2ui-ref\ncard-1\n```"), true))
        val nodes = listOf(tool, card, result, text("答案"))
        assertEquals(-1, completedProcessEnd(nodes, hasA2uiOwner = true))
        assertEquals(2, completedProcessEnd(nodes, hasA2uiOwner = false))
    }

    @Test fun nativeContainersExcludeOnlyTheirCardsFromTheBodyDecision() {
        val quote = node(MarkdownProcessorType.BLOCK_QUOTE, "原生引用").copy(children = listOf(card))
        val list = node(MarkdownProcessorType.UNORDERED_LIST, "原生列表").copy(children = listOf(quote))
        assertTrue(isNativeA2uiNode(list, hasA2uiOwner = true))
        assertFalse(isNativeA2uiNode(list, hasA2uiOwner = false))
        assertFalse(isNativeA2uiNode(xml("工具结果").copy(children = listOf(card)), hasA2uiOwner = true))
        val nodes = listOf(think, list, tool, result, text("答案"))
        assertEquals(-1, completedProcessEnd(nodes, hasA2uiOwner = true))
        assertEquals(3, completedProcessEnd(nodes, hasA2uiOwner = false))
        val withBody = list.copy(children = listOf(quote, text("卡片旁的独立说明")))
        assertEquals(3, completedProcessEnd(listOf(think, withBody, tool, result, text("答案")), hasA2uiOwner = true))
    }

    @Test fun expansionIdentitySeparatesMessagesAndSelectedVariants() {
        assertNotEquals(responseProcessKey(10, 0), responseProcessKey(11, 0))
        assertNotEquals(responseProcessKey(10, 0), responseProcessKey(10, 1))
    }
}
