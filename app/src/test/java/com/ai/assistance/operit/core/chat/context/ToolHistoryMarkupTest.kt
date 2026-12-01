package com.ai.assistance.operit.core.chat.context

import org.junit.Assert.assertEquals
import org.junit.Test

class ToolHistoryMarkupTest {
    private val call = "<tool_A1 name=\"read_file\"><param name=\"path\">a.txt</param></tool_A1>"
    private val result = "<tool_result_A1 name=\"read_file\"><content>alpha</content></tool_result_A1>"

    @Test
    fun `inline tool and result examples remain one text segment`() {
        val text = "调用示例：`$call`，结果示例：`$result`。"
        assertEquals(listOf(listOf("text", text)), splitHistoryXmlTags(text))
    }

    @Test
    fun `backtick fence preserves tool result context before provider conversion`() {
        val text = "示例：\n```xml\n$call\n$result\n```\n结束"
        assertEquals(listOf(listOf("text", text)), splitHistoryXmlTags(text))
    }

    @Test
    fun `tilde fence preserves tool and result examples`() {
        val text = "~~~xml\n$call\n$result\n~~~"
        assertEquals(listOf(listOf("text", text)), splitHistoryXmlTags(text))
    }

    @Test
    fun `open code fence keeps its tool examples as text`() {
        val text = "```xml\n$call\n$result"
        assertEquals(listOf(listOf("text", text)), splitHistoryXmlTags(text))
    }

    @Test
    fun `actual tool and result keep their raw suffix tags and ordering`() {
        assertEquals(
            listOf(listOf("text", "开始"), listOf("tool_A1", call), listOf("tool_result_A1", result), listOf("text", "结束")),
            splitHistoryXmlTags("开始$call${result}结束")
        )
    }

    @Test
    fun `real tool after examples is separated without promoting the examples`() {
        val example = "```xml\n$call\n$result\n```\n"
        assertEquals(
            listOf(listOf("text", example), listOf("tool_A1", call), listOf("tool_result_A1", result)),
            splitHistoryXmlTags(example + call + result)
        )
    }

    @Test
    fun `tool output backticks cannot hide the following real call`() {
        val sourceResult = "<tool_result_A1 name=\"read_file\"><content>未配对 ` 和 ```\n</content></tool_result_A1>"
        assertEquals(
            listOf(listOf("tool_result_A1", sourceResult), listOf("tool_A1", call)),
            splitHistoryXmlTags(sourceResult + call)
        )
    }

    @Test
    fun `thinking metadata and status retain original payloads`() {
        val thinking = "<think>分析</think>"
        val metadata = "<meta provider=\"openai:responses_reasoning\">payload</meta>"
        val status = "<status type=\"complete\">完成</status>"
        assertEquals(
            listOf(listOf("think", thinking), listOf("meta", metadata), listOf("status", status)),
            splitHistoryXmlTags(thinking + metadata + status)
        )
    }
}