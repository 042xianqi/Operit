package com.ai.assistance.operit.core.tools.javascript

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.Writer
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QuickJsToolResultDeliveryTest {
    @Test
    fun deliversLargeResultAsAnObjectWithAllUtf16CodeUnits() {
        val tail = "\"\\\n中文🌲\u0000\uD800x\uDC00"
        val payload = "a".repeat(3 * 1024 * 1024) + tail
        val envelope = buildJsonObject {
            put("success", JsonPrimitive(true))
            put("data", buildJsonObject { put("output", JsonPrimitive(payload)) })
        }
        OperitQuickJsEngine().use { engine ->
            engine.evaluate<Any?>(
                """
                globalThis.inspectToolResult = function(id, result, isError) {
                    const text = result.data.output;
                    const tailStart = text.length - ${tail.length};
                    const codes = [];
                    for (let i = tailStart; i < text.length; ++i) codes.push(text.charCodeAt(i));
                    return [id === 'tool-callback', result.success, isError, text.length,
                        text.charCodeAt(0), text.charCodeAt(8192), text.charCodeAt(tailStart - 1),
                        codes.join(',')].join('|');
                };
                null;
                """.trimIndent()
            )
            val summary = engine.callFunctionWithJsonWriter<String>("inspectToolResult", "<tool-result-test>") {
                writeToolResultCallbackArgs(it, "tool-callback", envelope, false)
            }
            val codes = tail.map { it.code }.joinToString(",")
            assertEquals("true|true|false|${payload.length}|97|97|97|$codes", summary)
        }
    }

    @Test
    fun writerFailureDoesNotDispatchPartialJsonOrKeepNativeSinkAlive() {
        val expected = IllegalStateException("写入中断")
        var staleWriter: Writer? = null
        OperitQuickJsEngine().use { engine ->
            engine.evaluate<Any?>(
                "globalThis.toolCalls = 0; globalThis.countTool = () => ++globalThis.toolCalls; null;"
            )
            val failure = runCatching {
                engine.callFunctionWithJsonWriter<Int>("countTool", "<tool-result-test>") { writer ->
                    staleWriter = writer
                    writer.write("[\"")
                    // 确保异常发生前至少已经提交一块原生数据。
                    writer.write("a".repeat(16 * 1024))
                    throw expected
                }
            }.exceptionOrNull()
            assertSame(expected, failure)
            val count = engine.callFunctionWithJsonWriter<Int>("countTool", "<tool-result-test>") { writer ->
                val staleFailure = runCatching { requireNotNull(staleWriter).write('x'.code) }.exceptionOrNull()
                assertTrue(staleFailure is IllegalStateException)
                writer.write("[]")
            }
            assertEquals(1, count)
        }
    }
}
