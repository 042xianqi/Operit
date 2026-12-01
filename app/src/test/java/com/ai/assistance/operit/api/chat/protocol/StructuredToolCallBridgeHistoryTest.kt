package com.ai.assistance.operit.api.chat.protocol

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

/**
 * Protocol-level regression tests for the structured message builder shared by the local-model
 * providers. Same invariant as [OpenAiToolCallHistoryTest]: a `tool` message may only answer a call
 * opened by the message right before its run. See issue #1027.
 */
class StructuredToolCallBridgeHistoryTest {
    private var previousSystemLogEnabled = true
    private var previousFileLogEnabled = true

    @Before
    fun disableAndroidLogging() {
        previousSystemLogEnabled = AppLogger.enableSystemLog
        previousFileLogEnabled = AppLogger.enableFileLogging
        AppLogger.enableSystemLog = false
        AppLogger.enableFileLogging = false
    }

    @After
    fun restoreAndroidLogging() {
        AppLogger.enableSystemLog = previousSystemLogEnabled
        AppLogger.enableFileLogging = previousFileLogEnabled
    }

    @Test
    fun `unanswered calls are closed before the trailing tool result text`() {
        val messages =
            buildMessages(
                listOf(
                    PromptTurn(kind = PromptTurnKind.USER, content = "Read both files."),
                    PromptTurn(
                        kind = PromptTurnKind.ASSISTANT,
                        content = toolCall("read_file", "path" to "a.txt") +
                            toolCall("read_file_part", "path" to "b.txt")
                    ),
                    PromptTurn(
                        kind = PromptTurnKind.TOOL_RESULT,
                        content = toolResult("read_file", "alpha") + "\nThe second read was skipped."
                    )
                )
            )

        assertEquals(listOf("user", "assistant", "tool", "tool", "user"), messages.roles())
        val placeholder = messages.at(3).getString("content")
        assertEquals(
            StructuredToolCallBridge.unmatchedToolResultContent(
                "tool_result_partial_batch",
                "read_file_part"
            ),
            placeholder
        )
        assertTrue(placeholder.contains("这不是用户取消"))
        assertEquals("The second read was skipped.", messages.at(4).getString("content"))
        assertToolResultsFollowTheirCalls(messages)
    }

    @Test
    fun `tool results are paired by tool name when they come back out of order`() {
        val messages =
            buildMessages(
                listOf(
                    PromptTurn(kind = PromptTurnKind.USER, content = "Do both."),
                    PromptTurn(
                        kind = PromptTurnKind.ASSISTANT,
                        content = toolCall("list_files", "path" to ".") +
                            toolCall("calculate", "expression" to "1+1")
                    ),
                    PromptTurn(
                        kind = PromptTurnKind.TOOL_RESULT,
                        content = toolResult("calculate", "2") + toolResult("list_files", "a.txt")
                    )
                )
            )

        val toolCalls = messages.at(1).getJSONArray("tool_calls")
        assertEquals(
            toolCalls.getJSONObject(1).getString("id"),
            messages.at(2).getString("tool_call_id")
        )
        assertEquals(
            toolCalls.getJSONObject(0).getString("id"),
            messages.at(3).getString("tool_call_id")
        )
        assertToolResultsFollowTheirCalls(messages)
    }

    @Test
    fun `unmatched result does not consume an unrelated open call`() {
        val openToolCalls =
            mutableListOf(
                StructuredToolCallBridge.OpenToolCall("first-id", "first"),
                StructuredToolCallBridge.OpenToolCall("second-id", "second")
            )

        val matched =
            StructuredToolCallBridge.consumeMatchingToolCalls(
                openToolCalls,
                listOf("missing", "first")
            )

        assertEquals(listOf(1), matched.map { it.resultIndex })
        assertEquals(listOf("first-id"), matched.map { it.call.id })
        assertEquals(listOf("second"), openToolCalls.map { it.matchingName })
    }

    @Test
    fun `Gemini package proxy result matches concrete tool and retains proxy identity`() {
        val geminiFunctionCall =
            JSONObject().apply {
                put("name", "package_proxy")
                put(
                    "args",
                    JSONObject().apply {
                        put("tool_name", "extended_http_tools:http_request")
                    }
                )
            }
        val openToolCalls =
            mutableListOf(
                StructuredToolCallBridge.OpenToolCall(
                    id = geminiFunctionCall.getString("name"),
                    matchingName = StructuredToolCallBridge.toolCallName(geminiFunctionCall),
                )
            )

        val matched =
            StructuredToolCallBridge.consumeMatchingToolCalls(
                openToolCalls,
                listOf("extended_http_tools:http_request")
            )

        assertEquals(1, matched.size)
        assertEquals("package_proxy", matched.single().call.id)
        assertTrue(openToolCalls.isEmpty())
    }

    @Test
    fun `Claude package proxy result matches concrete tool from input`() {
        val claudeToolUse =
            JSONObject().apply {
                put("type", "tool_use")
                put("name", "package_proxy")
                put(
                    "input",
                    JSONObject().apply {
                        put("tool_name", "extended_http_tools:http_request")
                    }
                )
            }

        val openToolCalls =
            mutableListOf(
                StructuredToolCallBridge.OpenToolCall(
                    id = "claude-tool-use-id",
                    matchingName = StructuredToolCallBridge.toolCallName(claudeToolUse),
                )
            )
        val matched =
            StructuredToolCallBridge.consumeMatchingToolCalls(
                openToolCalls,
                listOf("extended_http_tools:http_request")
            )

        assertEquals(1, matched.size)
        assertEquals("claude-tool-use-id", matched.single().call.id)
        assertTrue(openToolCalls.isEmpty())
    }

    @Test
    fun `OpenAI local proxy result matches concrete target from arguments`() {
        val openAiProxyCall =
            JSONObject().apply {
                put("id", "openai-local-proxy-id")
                put(
                    "function",
                    JSONObject().apply {
                        put("name", "proxy")
                        put(
                            "arguments",
                            JSONObject().apply {
                                put("tool_name", "read_file")
                                put("params", JSONObject().apply { put("path", "a.txt") }.toString())
                            }.toString()
                        )
                    }
                )
            }
        val openToolCalls =
            mutableListOf(
                StructuredToolCallBridge.OpenToolCall(
                    id = openAiProxyCall.getString("id"),
                    matchingName = StructuredToolCallBridge.toolCallName(openAiProxyCall),
                )
            )

        val matched =
            StructuredToolCallBridge.consumeMatchingToolCalls(
                openToolCalls,
                listOf("read_file")
            )

        assertEquals(1, matched.size)
        assertEquals("openai-local-proxy-id", matched.single().call.id)
        assertTrue(openToolCalls.isEmpty())
    }

    @Test
    fun `built-in tool channel compiles tool turns into plain roles`() {
        val compiled =
            StructuredToolCallBridge.compileHistoryForProvider(
                listOf(
                    PromptTurn(kind = PromptTurnKind.SYSTEM, content = "You are a helpful assistant."),
                    PromptTurn(kind = PromptTurnKind.USER, content = "Use the package."),
                    PromptTurn(
                        kind = PromptTurnKind.TOOL_CALL,
                        content = toolCall("use_package", "package_name" to "qwen_draw")
                    ),
                    PromptTurn(
                        kind = PromptTurnKind.TOOL_RESULT,
                        content = toolResult("use_package", "activated")
                    )
                ),
                useToolCall = false
            )

        assertEquals(
            listOf(
                PromptTurnKind.SYSTEM,
                PromptTurnKind.USER,
                PromptTurnKind.ASSISTANT,
                PromptTurnKind.USER
            ),
            compiled.map { it.kind }
        )
    }

    @Test
    fun `complete tool examples inside Markdown code remain assistant text`() {
        val inline = toolCall("read_file", "path" to "a.txt")
        val backtickFenced = toolCall("list_files", "path" to ".")
        val tildeFenced = toolCall("calculate", "expression" to "1+1")
        val examples = "行内示例：`$inline`\n\n```xml\n$backtickFenced\n```\n\n~~~xml\n$tildeFenced\n~~~"
        val followUp = "不执行这些示例。"
        val messages =
            buildMessages(
                listOf(
                    PromptTurn(kind = PromptTurnKind.USER, content = "展示工具格式。"),
                    PromptTurn(kind = PromptTurnKind.ASSISTANT, content = examples),
                    PromptTurn(kind = PromptTurnKind.USER, content = followUp)
                )
            )

        assertEquals(listOf("user", "assistant", "user"), messages.roles())
        assertEquals(examples, messages.at(1).getString("content"))
        assertFalse(messages.at(1).has("tool_calls"))
        assertEquals(followUp, messages.at(2).getString("content"))
    }

    @Test
    fun `only the real call is removed when an inline example contains identical XML`() {
        val call = toolCall("read_file", "path" to "a.txt")
        val example = "示例：`$call`"
        val messages =
            buildMessages(
                listOf(
                    PromptTurn(kind = PromptTurnKind.USER, content = "先展示格式，再读取文件。"),
                    PromptTurn(kind = PromptTurnKind.ASSISTANT, content = "$example\n\n$call"),
                    PromptTurn(kind = PromptTurnKind.TOOL_RESULT, content = toolResult("read_file", "alpha"))
                )
            )

        assertEquals(listOf("user", "assistant", "tool"), messages.roles())
        assertEquals(example, messages.at(1).getString("content"))
        val calls = messages.at(1).getJSONArray("tool_calls")
        assertEquals(1, calls.length())
        val actualCall = calls.at(0)
        assertEquals("read_file", actualCall.getJSONObject("function").getString("name"))
        assertEquals(actualCall.getString("id"), messages.at(2).getString("tool_call_id"))
        assertEquals("alpha", messages.at(2).getString("content"))
        assertToolResultsFollowTheirCalls(messages)
    }

    @Test
    fun `invalid bare names remain text even outside Markdown code`() {
        val examples = listOf("read file", "files.read", "files/read", "读取文件")
            .joinToString("\n") { name -> toolCall(name, "path" to "a.txt") }
        val messages =
            buildMessages(
                listOf(
                    PromptTurn(kind = PromptTurnKind.USER, content = "列出不合法的工具名示例。"),
                    PromptTurn(kind = PromptTurnKind.ASSISTANT, content = examples)
                )
            )

        assertEquals(listOf("user", "assistant"), messages.roles())
        assertEquals(examples, messages.at(1).getString("content"))
        assertFalse(messages.at(1).has("tool_calls"))
    }

    @Test
    fun `MCP target keeps its original name in the proxy arguments and matches the result`() {
        val target = "本地服务:files.read"
        val messages =
            buildMessages(
                listOf(
                    PromptTurn(kind = PromptTurnKind.USER, content = "读取文件。"),
                    PromptTurn(kind = PromptTurnKind.TOOL_CALL, content = toolCall(target, "path" to "a.txt")),
                    PromptTurn(kind = PromptTurnKind.TOOL_RESULT, content = toolResult(target, "alpha"))
                )
            )

        assertEquals(listOf("user", "assistant", "tool"), messages.roles())
        val calls = messages.at(1).getJSONArray("tool_calls")
        assertEquals(1, calls.length())
        val proxyCall = calls.at(0)
        val function = proxyCall.getJSONObject("function")
        assertEquals("package_proxy", function.getString("name"))
        val arguments = JSONObject(function.getString("arguments"))
        assertEquals(target, arguments.getString("tool_name"))
        assertEquals("a.txt", arguments.getJSONObject("params").getString("path"))
        assertEquals(proxyCall.getString("id"), messages.at(2).getString("tool_call_id"))
        assertEquals("alpha", messages.at(2).getString("content"))
        assertToolResultsFollowTheirCalls(messages)
    }

    @Test
    fun `package proxy history serializes valid params as a json object`() {
        val messages =
            buildMessages(
                listOf(
                    PromptTurn(kind = PromptTurnKind.USER, content = "Run command."),
                    PromptTurn(
                        kind = PromptTurnKind.ASSISTANT,
                        content =
                            toolCall(
                                "package_proxy",
                                "tool_name" to "super_admin:terminal",
                                "params" to "{\"command\":\"echo hi\"}"
                            )
                    ),
                    PromptTurn(
                        kind = PromptTurnKind.TOOL_RESULT,
                        content = toolResult("super_admin:terminal", "hi")
                    )
                )
            )

        val argumentsRaw =
            messages.at(1).getJSONArray("tool_calls").getJSONObject(0)
                .getJSONObject("function").getString("arguments")
        val arguments = JSONObject(argumentsRaw)
        assertTrue(arguments.get("params") is JSONObject)
        assertEquals("echo hi", arguments.getJSONObject("params").getString("command"))
    }

    @Test
    fun `convertToolCallPayloadToXml normalizes Gemini args and Claude input`() {
        val geminiPayload = """```json
            {"function_call":{"name":"package_proxy","args":{"tool_name":"time:now","params":{"timezone":"Asia/Seoul"}}}}
        ```""".trimIndent()
        val geminiXml = StructuredToolCallBridge.convertToolCallPayloadToXml(geminiPayload)
        assertTrue(geminiXml.contains("name=\"package_proxy\""))
        assertTrue(geminiXml.contains("<param name=\"tool_name\">time:now</param>"))
        assertTrue(geminiXml.contains("<param name=\"params\">"))

        val claudePayload =
            """{"type":"function_call","name":"read_file","input":{"path":"/tmp/a.txt"}}"""
        val claudeXml = StructuredToolCallBridge.convertToolCallPayloadToXml(claudePayload)
        assertTrue(claudeXml.contains("name=\"read_file\""))
        assertTrue(claudeXml.contains("<param name=\"path\">/tmp/a.txt</param>"))
    }

    private fun buildMessages(history: List<PromptTurn>): JSONArray =
        JSONArray(
            StructuredToolCallBridge.buildMessagesJson(history, preserveThinkInHistory = false)
        )

    private fun toolCall(name: String, vararg params: Pair<String, String>): String {
        val body = params.joinToString("") { (key, value) ->
            "<param name=\"$key\">$value</param>"
        }
        return "<tool name=\"$name\">$body</tool>"
    }

    private fun toolResult(name: String, content: String): String =
        "<tool_result name=\"$name\" status=\"success\"><content>$content</content></tool_result>"

    private fun JSONArray.at(index: Int): JSONObject = getJSONObject(index)

    private fun JSONArray.roles(): List<String> =
        (0 until length()).map { at(it).getString("role") }

    private fun assertToolResultsFollowTheirCalls(messages: JSONArray) {
        val pendingCallIds = mutableSetOf<String>()
        for (index in 0 until messages.length()) {
            val message = messages.at(index)
            when (message.getString("role")) {
                "tool" ->
                    assertTrue(
                        "message $index answers a call that was never opened before it",
                        pendingCallIds.remove(message.getString("tool_call_id"))
                    )

                "assistant" -> {
                    assertTrue(
                        "message $index leaves calls $pendingCallIds unanswered",
                        pendingCallIds.isEmpty()
                    )
                    val toolCalls = message.optJSONArray("tool_calls") ?: JSONArray()
                    for (callIndex in 0 until toolCalls.length()) {
                        pendingCallIds.add(toolCalls.getJSONObject(callIndex).getString("id"))
                    }
                }

                else ->
                    assertTrue(
                        "message $index leaves calls $pendingCallIds unanswered",
                        pendingCallIds.isEmpty()
                    )
            }
        }
        assertTrue("history ends with unanswered calls $pendingCallIds", pendingCallIds.isEmpty())
    }
}
