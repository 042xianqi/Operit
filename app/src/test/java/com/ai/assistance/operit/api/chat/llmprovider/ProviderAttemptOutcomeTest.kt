package com.ai.assistance.operit.api.chat.llmprovider

import android.content.Context
import com.ai.assistance.operit.api.chat.AIService
import com.ai.assistance.operit.api.chat.decorator.TokenTrackingAIService
import com.ai.assistance.operit.api.chat.keypool.SingleApiKeyProvider
import com.ai.assistance.operit.core.chat.hooks.PromptTurn
import com.ai.assistance.operit.core.chat.hooks.PromptTurnKind
import com.ai.assistance.operit.data.model.TokenRequestLogEntity
import com.ai.assistance.operit.data.model.TokenUsageRecordEntity
import com.ai.assistance.operit.util.logging.AppLogger
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/** 使用各提供商真实重试循环和延迟流，禁止最终成功覆盖先前 HTTP 失败。 */
class ProviderAttemptOutcomeTest {
    private var previousSystemLogEnabled = true

    @Before fun disableAndroidLogging() {
        previousSystemLogEnabled = AppLogger.enableSystemLog
        AppLogger.enableSystemLog = false
    }

    @After fun restoreAndroidLogging() {
        AppLogger.enableSystemLog = previousSystemLogEnabled
    }

    @Test fun openAiRecords503BeforeSuccessfulRetry() = verifyRetry("OPENAI")
    @Test fun claudeRecords503BeforeSuccessfulRetry() = verifyRetry("CLAUDE")
    @Test fun geminiRecords503BeforeSuccessfulRetry() = verifyRetry("GEMINI")
    @Test fun geminiRetryIncludesReportedThoughtTokensInBilledOutput() =
        verifyRetry("GEMINI", geminiThoughtTokens = 5L, expectedOutputTokens = 8L)
    @Test fun geminiRetryWithoutThoughtUsageKeepsBilledOutputUnknown() =
        verifyRetry("GEMINI", geminiThoughtTokens = null, expectedOutputTokens = null)

    @Test fun openAiStreamingRetryKeepsTheFailedAttempt() = verifyRetry("OPENAI", streaming = true)

    @Test fun disabledRecordingDoesNotStoreRetryFailures() = verifyRetry("OPENAI", recording = false)

    @Test fun nonRetryableHttp400IsRecordedExactlyOnce() = verifyTerminalFailure(400, "Bad request", null)

    @Test fun malformedSuccessfulHttpResponseRetainsLocalParseError() = verifyTerminalFailure(200, "{invalid", "5081")

    private fun verifyRetry(
        provider: String,
        recording: Boolean = true,
        streaming: Boolean = false,
        geminiThoughtTokens: Long? = 0L,
        expectedOutputTokens: Long? = 3L,
    ) = runBlocking {
        val rows = CopyOnWriteArrayList<Pair<TokenRequestLogEntity, TokenUsageRecordEntity?>>()
        val calls = AtomicInteger()
        val notices = CopyOnWriteArrayList<String>()
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val attempt = calls.incrementAndGet()
            if (attempt == 2 && recording) {
                assertEquals(1, rows.size)
                assertEquals(503, rows.single().first.httpStatus)
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (attempt == 1) 503 else 200)
                .message(if (attempt == 1) "Service unavailable" else "OK")
                .body((if (attempt == 1) "Service unavailable" else successBody(provider, streaming, geminiThoughtTokens))
                    .toResponseBody((if (streaming) "text/event-stream" else "application/json").toMediaType())).build()
        }).build()
        val context = mock<Context>()
        whenever(context.applicationContext).thenReturn(context)
        whenever(context.getString(any<Int>())).thenReturn("status")
        whenever(context.getString(any<Int>(), any())).thenReturn("status")
        whenever(context.getString(any<Int>(), any(), any())).thenReturn("Service unavailable")
        // 通用重试提示包含错误、尝试序号和等待秒数三个格式参数。
        whenever(context.getString(any<Int>(), any(), any(), any())).thenReturn("Retrying after a temporary error")
        val key = SingleApiKeyProvider("test-key")
        val delegate: AIService = when (provider) {
            "OPENAI" -> OpenAIProvider(apiEndpoint = "https://example.test/v1/chat/completions", apiKeyProvider = key, modelName = "test-model", client = client)
            "CLAUDE" -> ClaudeProvider(apiEndpoint = "https://example.test/v1/messages", apiKeyProvider = key, modelName = "test-model", client = client)
            "GEMINI" -> GeminiProvider(apiEndpoint = "https://example.test", apiKeyProvider = key, modelName = "test-model", client = client)
            else -> error("Unsupported test provider")
        }
        var begun = 0
        val service = TokenTrackingAIService(delegate, context, "test-config", beginRecording = { begun += 1; 7L },
            recordingSink = { log, fact, epoch ->
                assertEquals(7L, epoch)
                rows += log to fact
                true
            })
        Mockito.mockStatic(AppLogger::class.java).use {
            val response = service.sendMessage(context,
                chatHistory = listOf(PromptTurn(PromptTurnKind.USER, "Hi")), stream = streaming, recordTokenUsage = recording, onNonFatalError = { notices += it })
            // 收集发生在 sendMessage 的协程上下文作用域之外。
            response.collect { }
        }
        assertEquals(2, calls.get())
        assertEquals(1, notices.size)
        assertTrue(notices.single().isNotBlank())
        if (!recording) {
            assertEquals(0, begun)
            assertTrue(rows.isEmpty())
            return@runBlocking
        }
        assertEquals(1, begun)
        assertEquals(listOf("FAILED", "SUCCESS"), rows.map { it.first.status })
        assertEquals(listOf(1, 2), rows.map { it.first.attemptNumber })
        assertEquals(rows[0].first.callId, rows[1].first.callId)
        assertTrue(rows[0].first.requestId != rows[1].first.requestId)
        assertNull(rows[0].second)
        assertEquals(1L, requireNotNull(rows[1].second).requestCount)
        assertEquals(12L, requireNotNull(rows[1].second).totalInputTokens)
        assertEquals(expectedOutputTokens, requireNotNull(rows[1].second).outputTokens)
        assertEquals(expectedOutputTokens, rows[1].first.outputTokens)
        if (provider == "GEMINI") {
            assertEquals(geminiThoughtTokens, rows[1].first.reasoningTokens)
            assertEquals(false, rows[1].first.reasoningIncludedInOutput)
        }
        assertNull(rows[1].first.errorMessage)
    }

    private fun verifyTerminalFailure(status: Int, body: String, expectedLocalCode: String?) = runBlocking {
        val rows = CopyOnWriteArrayList<TokenRequestLogEntity>()
        val calls = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            calls.incrementAndGet()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(status).message("response")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }).build()
        val context = mock<Context>()
        whenever(context.applicationContext).thenReturn(context)
        whenever(context.getString(any<Int>())).thenReturn("status")
        whenever(context.getString(any<Int>(), any())).thenReturn("status")
        whenever(context.getString(any<Int>(), any(), any())).thenReturn("Bad request")
        val delegate = OpenAIProvider(apiEndpoint = "https://example.test/v1/chat/completions",
            apiKeyProvider = SingleApiKeyProvider("test-key"), modelName = "test-model", client = client)
        val service = TokenTrackingAIService(delegate, context, "test-config", beginRecording = { 7L },
            recordingSink = { log, fact, _ -> rows += log; assertNull(fact); true })
        Mockito.mockStatic(AppLogger::class.java).use {
            try {
                service.sendMessage(context, chatHistory = listOf(PromptTurn(PromptTurnKind.USER, "Hi")), stream = false).collect { }
                fail("Expected request failure")
            } catch (_: IOException) { }
        }
        assertEquals(1, calls.get())
        assertEquals("FAILED", rows.single().status)
        assertEquals(expectedLocalCode, rows.single().errorCode)
        if (expectedLocalCode == null) assertEquals(status, rows.single().httpStatus)
        else assertEquals("PROTOCOL", rows.single().errorDomain)
    }

    private fun successBody(provider: String, streaming: Boolean, geminiThoughtTokens: Long?): String {
        if (streaming) return """
            data: {"choices":[{"delta":{"content":"done"},"finish_reason":null}]}
            data: {"choices":[{"delta":{},"finish_reason":"stop"}],"usage":{"prompt_tokens":12,"completion_tokens":3,"total_tokens":15}}
            data: [DONE]
        """.trimIndent()
        return when (provider) {
        "OPENAI" -> """{"choices":[{"message":{"role":"assistant","content":"done"},"finish_reason":"stop"}],"usage":{"prompt_tokens":12,"completion_tokens":3,"total_tokens":15}}"""
        "CLAUDE" -> """{"type":"message","content":[{"type":"text","text":"done"}],"stop_reason":"end_turn","usage":{"input_tokens":12,"output_tokens":3}}"""
        "GEMINI" -> JSONObject("""{"candidates":[{"content":{"role":"model","parts":[{"text":"done"}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":12,"candidatesTokenCount":3}}""").apply {
            // 默认明确上报零思考；缺失场景省略该字段，避免把未知推理用量写成零。
            if (geminiThoughtTokens != null) {
                getJSONObject("usageMetadata")
                    .put("thoughtsTokenCount", geminiThoughtTokens)
                    .put("totalTokenCount", 15L + geminiThoughtTokens)
            }
        }.toString()
        else -> error("Unsupported test provider")
        }
    }
}
