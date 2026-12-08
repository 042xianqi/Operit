package com.ai.assistance.operit.core.tools.javascript

import com.google.gson.stream.JsonWriter
import java.io.Writer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal const val TOOL_RESULT_CALLBACK_FUNCTION = "__operitDeliverToolResult"
internal const val STRING_RESULT_CALLBACK_FUNCTION = "__operitDeliverStringResult"

internal fun buildNativeResultCallbackRuntime(): String = """
    (function() {
        var root = globalThis;
        var windowRef = typeof window !== 'undefined' ? window : root;
        __operitExpose('$TOOL_RESULT_CALLBACK_FUNCTION', function(callbackId, result, isError) {
            if (typeof windowRef[callbackId] === 'function') {
                windowRef[callbackId](result, isError);
            } else {
                console.error('Callback not found: ' + callbackId);
            }
        });
        __operitExpose('$STRING_RESULT_CALLBACK_FUNCTION', function(callbackId, result, isError) {
            var callback = root[callbackId];
            if (typeof callback === 'function') {
                callback(result, isError);
            } else {
                console.error('Callback not found: ' + callbackId);
            }
        });
    })();
""".trimIndent()

internal fun writeToolResultCallbackArgs(
    destination: Writer,
    callbackId: String,
    result: JsonObject,
    isError: Boolean
) {
    // JsonWriter 把未转义的字符串区段直接交给底层 Writer，不构造完整的转义结果。
    val json = JsonWriter(destination).apply { setSerializeNulls(true) }
    json.beginArray()
    json.value(callbackId)
    json.writeToolResultElement(result)
    json.value(isError)
    json.endArray()
}

private fun JsonWriter.writeToolResultElement(node: JsonElement) {
    when (node) {
        is JsonObject -> {
            beginObject()
            for ((key, value) in node) {
                name(key)
                writeToolResultElement(value)
            }
            endObject()
        }
        is JsonArray -> {
            beginArray()
            for (value in node) writeToolResultElement(value)
            endArray()
        }
        JsonNull -> nullValue()
        is JsonPrimitive -> {
            if (node.isString) {
                value(node.content)
            } else {
                // 单个数值或布尔值沿用原有序列化规则，不引入另一套数值语义。
                jsonValue(Json.encodeToString(JsonElement.serializer(), node))
            }
        }
    }
}

internal fun buildToolResultCallbackArgs(
    callbackId: String,
    result: String,
    isError: Boolean
): String {
    val first = result.indexOfFirst { !it.isWhitespace() }
    val last = result.indexOfLast { !it.isWhitespace() }
    val isJsonLiteral = first >= 0 && when (result[first]) {
        '{' -> result[last] == '}'
        '[' -> result[last] == ']'
        '"' -> result[last] == '"'
        else -> false
    }
    // JSON 结果作为参数原样交付；普通文本只进行一次 JSON 转义，不再插入脚本源码。
    val payload = if (isJsonLiteral) result else Json.encodeToString(result)
    return buildNativeResultCallbackArgs(callbackId, payload, isError)
}

internal fun buildStringResultCallbackArgs(
    callbackId: String,
    result: String,
    isError: Boolean
): String = buildNativeResultCallbackArgs(callbackId.trim(), Json.encodeToString(result), isError)

private fun buildNativeResultCallbackArgs(
    callbackId: String,
    payload: String,
    isError: Boolean
): String {
    val callbackIdJson = Json.encodeToString(callbackId)
    // 预留完整参数容量，避免大结果在 StringBuilder 中反复扩容。
    return buildString(callbackIdJson.length + payload.length + 10) {
        append('[')
        append(callbackIdJson)
        append(',')
        append(payload)
        append(',')
        append(isError)
        append(']')
    }
}
