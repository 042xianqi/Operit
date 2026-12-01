package com.ai.assistance.operit.ui.common.markdown

import com.ai.assistance.operit.util.markdown.MarkdownNodeStable
import com.ai.assistance.operit.util.markdown.MarkdownProcessorType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompletedProcessTest {
    private fun node(type: MarkdownProcessorType, value: String) = MarkdownNodeStable(type, value, emptyList())
    private fun text(value: String) = node(MarkdownProcessorType.PLAIN_TEXT, value)
    private fun xml(value: String) = node(MarkdownProcessorType.XML_BLOCK, value)
    private val thought = xml("<think>Reasoning</think>")
    private val tool = xml("<tool_a name=\"read\"></tool_a>")
    private val result = xml("<tool_result_a>done</tool_result_a>")
    private val answer = text("Final answer")

    @Test fun foldsFirstProgressParagraphAndAllToolRoundsButKeepsEveryFinalBlock() {
        val nodes = listOf(text("Checking"), tool, text("Investigating"), result,
            node(MarkdownProcessorType.HEADER, "# Final heading"), answer, text("Second paragraph"))
        assertEquals(CompletedResponseProcess(foldEnd = 3), completedResponseProcess(nodes))
        assertTrue(completedResponseProcess(nodes)!!.showsHeader(0))
    }

    @Test fun reasoningAndToolsKeepTheirLocalControlsWithOnlyAnApplicableDurationAbove() {
        for (prefix in listOf(listOf(thought), listOf(tool, result), listOf(thought, tool, result))) {
            val process = requireNotNull(completedResponseProcess(prefix + answer))
            assertNull(process.foldEnd)
            assertTrue(process.showsHeader(1400))
            assertFalse(process.showsHeader(0))
        }
    }

    @Test fun noHeaderForOrdinaryRepliesOrAnUnansweredProcess() {
        assertNull(completedResponseProcess(listOf(text("One"), text("Two"))))
        assertNull(completedResponseProcess(listOf(text("Working"), tool, text("\n"))))
        assertNull(completedResponseProcess(listOf(thought)))
    }

    @Test fun blanksAndProtocolBlocksDoNotQualifyAsProgressOrAnswer() {
        val ignored = listOf(node(MarkdownProcessorType.HTML_BREAK, "\n"), text("\n"),
            xml("<meta provider=\"gemini:thought_signature\">hidden</meta>"),
            xml("<status type=\"wait_for_user_need\">waiting</status>"))
        assertEquals(CompletedResponseProcess(foldEnd = null), completedResponseProcess(ignored + tool + answer))
        assertNull(completedResponseProcess(listOf(text("Working"), tool) + ignored))
        assertEquals(CompletedResponseProcess(foldEnd = 5),
            completedResponseProcess(listOf(text("Working"), tool) + ignored + answer))
    }

    @Test fun interactionFencesNeverQualifyButCardsAfterTheLastActivityStayInTheTail() {
        for (language in listOf("a2ui", "a2ui-ref")) {
            val card = node(MarkdownProcessorType.CODE_BLOCK, "```$language\n{}\n```")
            assertNull(completedResponseProcess(listOf(text("Working"), tool, card)))
            assertEquals(CompletedResponseProcess(foldEnd = 1),
                completedResponseProcess(listOf(text("Working"), tool, card), hasCardOwner = false))
            assertEquals(CompletedResponseProcess(foldEnd = null), completedResponseProcess(listOf(card, tool, answer)))
            assertEquals(CompletedResponseProcess(foldEnd = 1), completedResponseProcess(listOf(text("Working"), tool, card, answer)))
        }
    }

    @Test fun visibleXmlAndRegularCodeCanStartTheFinalAnswer() {
        for (final in listOf(xml("<html>Final content</html>"), xml("<font>Final content</font>"),
            xml("<details>Final content</details>"), node(MarkdownProcessorType.CODE_BLOCK, "```text\noutput\n```"))) {
            assertEquals(CompletedResponseProcess(foldEnd = 2),
                completedResponseProcess(listOf(text("Working"), tool, text("\n"), final, answer)))
        }
    }

    @Test fun excludedAndStreamingMessagesDoNotGetAHeaderAndHiddenThinkingAloneDoesNotQualify() {
        val nodes = listOf(text("Working"), thought, answer)
        assertNull(completedResponseProcess(nodes, collapseEnabled = false))
        assertNull(completedResponseProcess(nodes, streaming = true))
        assertNull(completedResponseProcess(listOf(thought, answer), showThinkingProcess = false))
        assertEquals(CompletedResponseProcess(foldEnd = 1), completedResponseProcess(nodes, showThinkingProcess = false))
    }

    @Test fun collapsedProjectionRetainsTheWholeAnswerAndAnyCrossingGroup() {
        assertFalse(responseProcessItemVisible(2, 2, false))
        assertTrue(responseProcessItemVisible(3, 2, false))
        assertTrue(responseProcessItemVisible(20, 2, false))
        assertTrue(responseProcessItemVisible(0, 2, true))
        assertTrue(responseProcessItemVisible(0, null, false))
    }

    @Test fun expansionIdentitySeparatesMessagesAndSelectedVariants() {
        assertNotEquals(responseProcessKey(10, 0), responseProcessKey(11, 0))
        assertNotEquals(responseProcessKey(10, 0), responseProcessKey(10, 1))
    }
}
