package com.ai.assistance.operit.data.chat.serialization

import com.ai.assistance.operit.data.model.MessageSection
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryMessageProjectionTest {
    @Test
    fun skipsLargeExecutionTracesAndKeepsTextOnBothSides() {
        val output = "TRACE\\\"中😀" + "x".repeat(1_200_000)
        val encoded = MessageSectionStorage.encode(
            listOf(
                MessageSection.Text("开始\u0000\n"),
                MessageSection.Thinking(output),
                MessageSection.ToolCall(name = "read_file", params = mapOf("path" to "a&b"), raw = output),
                MessageSection.ToolResult(name = "read_file", status = "success", content = output, raw = output),
                MessageSection.Protocol(provider = "openai:responses", payload = output, raw = output),
                MessageSection.Search(raw = output),
                MessageSection.Status(raw = output),
                MessageSection.Text("结束😀"),
            ),
        )

        assertEquals(
            "开始\u0000\n<tool name=\"read_file\"><param name=\"path\">a&amp;b</param></tool>" +
                "<tool_result name=\"read_file\" status=\"success\"></tool_result>结束😀",
            project(encoded),
        )
    }

    @Test
    fun decodesEscapesAndUtf8AcrossSourceReads() {
        val encoded = """[{"type":"text","content":"汉😀\u0000\uD83D\uDE00\"\\\/\b\f\n\r\t"}]"""

        assertEquals("汉😀\u0000😀\"\\/\b\u000c\n\r\t", project(encoded, sourceStep = 1))
    }

    @Test
    fun legacyEnvelopeAcceptsDiscriminatorsAfterContent() {
        val encoded = """{"version":1,"sections":[
            {"content":"保留", "type":"legacy.Text"},
            {"raw":"${"x".repeat(150_000)}", "content":"不应留下", "name":"grep", "type":"legacy.ToolResult"},
            {"type":"legacy.Text", "content":"后文"}
        ]}"""
        val expected = "保留<tool_result name=\"grep\" status=\"\"></tool_result>后文"

        assertEquals(expected, project(encoded))
        assertEquals(expected, project("operit-sections:1:$encoded"))
    }

    @Test
    fun textBudgetCapsHugeStringWithoutSplittingSurrogatePairs() {
        val prefix = "中".repeat(8_191)
        val encoded = """[{"type":"text","content":"$prefix\uD83D\uDE00${"x".repeat(200_000)}"}]"""

        assertEquals(prefix, project(encoded))
    }

    @Test
    fun largeCallParameterKeepsFollowingShortParameter() {
        val call = MessageSection.ToolCall(
            name = "write",
            params = linkedMapOf("content" to "x".repeat(150_000), "path" to "out.txt"),
        )
        val projection = checkNotNull(project(MessageSectionStorage.encode(listOf(call))))

        assertTrue(projection.contains("<param name=\"path\">out.txt</param>"))
        assertTrue(projection.length <= 1_024)
    }

    @Test
    fun toolBudgetLeavesRoomForAssistantText() {
        val result = MessageSection.ToolResult(name = "search", status = "ok", content = "secret")
        val answer = "正文".repeat(4_096)
        val encoded = MessageSectionStorage.encode(List(100) { result } + MessageSection.Text(answer))
        val projection = checkNotNull(project(encoded))

        assertTrue(projection.endsWith(answer))
        assertTrue(projection.length in (answer.length + 1)..(answer.length + 1_024))
        assertFalse(projection.contains("secret"))
    }

    @Test
    fun executionOnlyRowsDoNotReuseLegacySearchIndex() {
        assertNull(project(""))
        assertNull(project("[]"))
        assertEquals("", project("""[{"type":"thinking","content":"hidden"}]"""))
    }

    private fun project(encoded: String, sourceStep: Long = 8_192): String? {
        val data = Buffer().writeUtf8(encoded)
        val source = object : Source {
            override fun read(sink: Buffer, byteCount: Long): Long {
                assertTrue("流式读取不应累计整个工具输出", sink.size <= 65_536L)
                return data.read(sink, minOf(sourceStep, byteCount))
            }

            override fun timeout(): Timeout = Timeout.NONE
            override fun close() = Unit
        }
        return source.buffer().use(MemoryMessageProjection::readSections)
    }
}
