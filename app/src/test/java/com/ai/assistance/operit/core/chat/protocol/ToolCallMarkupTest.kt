package com.ai.assistance.operit.core.chat.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolCallMarkupTest {
    private fun call(name: String = "read_file", tag: String = "tool_A1", body: String = "") =
        "<$tag name=\"$name\">$body</$tag>"

    @Test
    fun `代码示例与其他结构块中的工具不是调用`() {
        val example = call()
        val prefixes = listOf(
            "说明 `$example`\n",
            "说明 ``$example``\n",
            "```xml\n$example\n```\n",
            "~~~xml\n$example\n~~~\n",
            "````xml\n```\n$example\n````\n",
            "<details>$example</details>\n",
            "<tool_result_R1><content>$example</content></tool_result_R1>\n",
            "<think token=\"a\"></think>$example</think token=\"a\">\n",
        )
        for (prefix in prefixes) {
            val content = prefix + example + "尾部"
            val matches = ToolCallMarkup.findCalls(content)
            val match = matches.single()
            assertEquals(listOf(example, "tool_A1", "read_file", ""), match.groupValues)
            assertEquals(prefix.length until prefix.length + example.length, match.range)
            assertEquals(prefix + "尾部", ToolCallMarkup.removeCalls(content, matches))
        }
    }

    @Test
    fun `代理名称保持原值且多段调用只删匹配范围`() {
        val body = "<param name=\"path\">示例</param>"
        val first = call("my.package:读取.文件", "tool", body)
        val second = call("mcp.server:namespace:读取", "tool_Mcp", body)
        val third = call("read-file_1", "tool_2")
        val content = "前$first 中$second 间$third 后"
        val matches = ToolCallMarkup.findCalls(content)
        assertEquals(listOf("my.package:读取.文件", "mcp.server:namespace:读取", "read-file_1"),
            matches.map { it.groupValues[2] })
        assertEquals(listOf(body, body, ""), matches.map { it.groupValues[3] })
        assertEquals("前 中 间 后", ToolCallMarkup.removeCalls(content, matches.reversed()))
        assertNull(ToolCallMarkup.findIncompleteCallStart(content))
    }

    @Test
    fun `非法或畸形开头保留原文并且不吞掉后续合法调用`() {
        val real = call(tag = "tool")
        val prefixes = listOf(
            call("...", "tool"),
            call("read.file", "tool"),
            call("示例名称", "tool"),
            call("with space", "tool"),
            "<tool name=\"...\">",
            "<tool name=\"...",
            "<tool>",
            "<tool name=\"\">",
            "<tool data-name=\"read_file\">",
            "<tool name=\"read_file\"/>",
        )
        for (prefix in prefixes) {
            val content = prefix + real
            val matches = ToolCallMarkup.findCalls(content)
            assertEquals(prefix.length, matches.single().range.first)
            assertEquals(prefix, ToolCallMarkup.removeCalls(content, matches))
            assertNull(ToolCallMarkup.findIncompleteCallStart(content))
        }
    }

    @Test
    fun `截断查询识别部分名字属性或参数并保留原始位置`() {
        val prefix = "普通正文\n" + call() + "后续\n"
        val tails = listOf(
            "<tool_B2 nam",
            "<tool_B2 name=",
            "<tool_B2 name=\"",
            "<tool_B2 name=\"read_fi",
            "<tool_B2 name=\"read_file\"",
            "<tool_B2 name=\"read_file\"><par",
            "<tool_B2 name=\"read_file\"><param name=\"path\">部分",
            "<tool_B2 name=\"my.package:读取\"><param na",
        )
        for (tail in tails) {
            val content = prefix + tail
            assertEquals(tail, prefix.length, ToolCallMarkup.findIncompleteCallStart(content))
            assertEquals(1, ToolCallMarkup.findCalls(content).size)
        }
    }

    @Test
    fun `代码截断和非法完整名字不触发工具截断`() {
        val tail = "<tool_B2 name=\"read_file\"><param na"
        val examples = listOf(
            "例 `$tail`",
            "```xml\n$tail\n```",
            "~~~xml\n$tail",
            "<details>$tail</details>",
            "<think>$tail",
            "<tool_B2 name=\"...\">",
            "<tool_B2 name=\"...\"",
            "<tool_B2 data-name=\"read_file\"><param name=\"path\">部分",
        )
        for (example in examples) {
            assertNull(example, ToolCallMarkup.findIncompleteCallStart(example))
            assertTrue(example, ToolCallMarkup.findCalls(example).isEmpty())
        }
    }

    @Test
    fun nestedCallCannotSupplyTheClosingTagOfAnUnfinishedOuterCall() {
        val prefix = call(tag = "tool_A1") + "\n"
        val malformed = "<tool name=\"read_file\">未完成\n" + call("other", "tool", "<param name=\"path\">other.txt</param>")
        val content = prefix + malformed
        assertEquals(1, ToolCallMarkup.findCalls(content).size)
        assertEquals(prefix.length, ToolCallMarkup.findIncompleteCallStart(content))
    }

    @Test
    fun nestedToolSourceInsideACompleteParameterIsOnlyParameterText() {
        val nested = call("other", "tool", "<param name=\"path\">other.txt</param>")
        val content = call("apply_file", "tool_A1", "<param name=\"new\">$nested</param>")
        assertEquals(1, ToolCallMarkup.findCalls(content).size)
        assertEquals("apply_file", ToolCallMarkup.findCalls(content).single().groupValues[2])
        assertNull(ToolCallMarkup.findIncompleteCallStart(content))
    }

}