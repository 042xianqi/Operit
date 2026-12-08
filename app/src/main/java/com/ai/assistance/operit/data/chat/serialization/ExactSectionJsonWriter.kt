package com.ai.assistance.operit.data.chat.serialization

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** JSON 树与片段共享原字段字符串；不生成逐片段的 JSON 文本。 */
internal fun encodeExactSectionJson(root: JsonElement): String {
    val counter = SectionJsonWriter()
    counter.write(root)
    val output = CharArray(counter.size)
    SectionJsonWriter(output).write(root)
    return output.concatToString()
}

private class SectionJsonWriter(private val output: CharArray? = null) {
    var size: Int = 0
        private set

    fun write(element: JsonElement) {
        when (element) {
            is JsonObject -> {
                writeChar('{')
                var first = true
                for ((name, value) in element) {
                    if (!first) writeChar(',')
                    first = false
                    writeQuoted(name)
                    writeChar(':')
                    write(value)
                }
                writeChar('}')
            }
            is JsonArray -> {
                writeChar('[')
                element.forEachIndexed { index, value ->
                    if (index != 0) writeChar(',')
                    write(value)
                }
                writeChar(']')
            }
            is JsonPrimitive -> {
                // 数字、布尔和 null 沿用现有序列化器生成的标量文本。
                if (element.isString) writeQuoted(element.content) else writeSpan(element.content)
            }
        }
    }

    private fun writeQuoted(value: String) {
        writeChar('"')
        var spanStart = 0
        for (index in value.indices) {
            val code = value[index].code
            val escaped = if (code < quotedEscapes.size) quotedEscapes[code] else null
            if (escaped != null) {
                writeSpan(value, spanStart, index)
                writeSpan(escaped)
                spanStart = index + 1
            }
        }
        writeSpan(value, spanStart, value.length)
        writeChar('"')
    }

    private fun writeSpan(value: String, start: Int = 0, end: Int = value.length) {
        if (start == end) return
        val index = reserve(end - start)
        if (output != null) value.toCharArray(output, index, start, end)
    }

    private fun writeChar(value: Char) {
        val index = reserve(1)
        if (output != null) output[index] = value
    }

    private fun reserve(length: Int): Int {
        val index = size
        if (length > Int.MAX_VALUE - index) {
            throw SerializationException("数据库片段 JSON 超过单个字符串的长度上限")
        }
        size += length
        return index
    }
}

// 与 kotlinx.serialization 1.9.0 的紧凑 JSON 相同，其他 UTF-16 码元（包括孤代理项）原样写入。
private val quotedEscapes = arrayOfNulls<String>('\\'.code + 1).apply {
    val hex = "0123456789abcdef"
    for (code in 0..0x1f) this[code] = "\\u00${hex[code ushr 4]}${hex[code and 0xf]}"
    this['"'.code] = "\\\""
    this['\\'.code] = "\\\\"
    this['\t'.code] = "\\t"
    this['\b'.code] = "\\b"
    this['\n'.code] = "\\n"
    this['\r'.code] = "\\r"
    this[0x0c] = "\\f"
}
