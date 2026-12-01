package com.ai.assistance.operit.api.chat.protocol

import com.ai.assistance.operit.api.chat.llmprovider.OpenAIResponsesPayloadAdapter
import com.ai.assistance.operit.core.chat.hooks.PromptTurn
import com.ai.assistance.operit.core.chat.hooks.PromptTurnKind
import com.ai.assistance.operit.util.logging.AppLogger
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ToolHistoryRequestReplayTest {
    private var previousSystemLog = true
    private var previousFileLog = true

    @Before
    fun disableLogging() {
        previousSystemLog = AppLogger.enableSystemLog
        previousFileLog = AppLogger.enableFileLogging
        AppLogger.enableSystemLog = false
        AppLogger.enableFileLogging = false
    }

    @After
    fun restoreLogging() {
        AppLogger.enableSystemLog = previousSystemLog
        AppLogger.enableFileLogging = previousFileLog
    }

    @Test
    fun `saved explanatory reply with an appended closing tag permits the next user turn`() {
        // 模拟旧版把正文示例判成截断工具后追加的闭合标签，原历史不能因此一直生成非法请求。
        val savedReply = "格式示例是 `<tool name=\"...\" call_id=\"part-1\">`，这里只讨论属性。 </tool>"
        val input = requestInput(
            listOf(
                PromptTurn(PromptTurnKind.USER, "说明工具格式"),
                PromptTurn(PromptTurnKind.ASSISTANT, savedReply),
                PromptTurn(PromptTurnKind.USER, "继续聊天")
            )
        )

        assertEquals(3, input.length())
        assertTrue((0 until input.length()).all { input.getJSONObject(it).getString("type") == "message" })
        assertEquals(savedReply, input.getJSONObject(1).getString("content"))
        assertEquals("继续聊天", input.getJSONObject(2).getString("content"))
        assertEquals("user", input.getJSONObject(2).getString("role"))
    }

    @Test
    fun `legacy invalid calls cannot poison the names or ids of later proxied calls`() {
        val target = "本地服务:files.read"
        val input = requestInput(
            listOf(
                PromptTurn(PromptTurnKind.USER, "先讨论格式"),
                PromptTurn(PromptTurnKind.TOOL_CALL, "<tool name=\"...\"></tool>"),
                PromptTurn(PromptTurnKind.USER, "再读取文件"),
                PromptTurn(PromptTurnKind.TOOL_CALL, "<tool_T1 name=\"$target\"><param name=\"path\">a.txt</param></tool_T1>"),
                PromptTurn(PromptTurnKind.TOOL_RESULT, "<tool_result_R1 name=\"$target\"><content>alpha</content></tool_result_R1>")
            )
        )
        val items = (0 until input.length()).map { input.getJSONObject(it) }
        val calls = items.filter { it.getString("type") == "function_call" }
        val results = items.filter { it.getString("type") == "function_call_output" }

        assertEquals(1, calls.size)
        assertEquals(1, results.size)
        assertTrue(calls.all { Regex("[A-Za-z0-9_-]+").matches(it.getString("name")) })
        assertEquals("package_proxy", calls.single().getString("name"))
        assertEquals(target, JSONObject(calls.single().getString("arguments")).getString("tool_name"))
        assertEquals(calls.single().getString("call_id"), results.single().getString("call_id"))
        assertEquals("alpha", results.single().getString("output"))
        assertFalse(input.toString().contains("工具结果缺失"))
    }

    private fun requestInput(history: List<PromptTurn>): JSONArray {
        val messages = JSONArray(StructuredToolCallBridge.buildMessagesJson(history, preserveThinkInHistory = false))
        return OpenAIResponsesPayloadAdapter.toResponsesRequest(JSONObject().put("messages", messages))
            .getJSONArray("input")
    }
}