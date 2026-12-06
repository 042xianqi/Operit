package com.ai.assistance.operit.data.chat.serialization

import com.ai.assistance.operit.core.chat.protocol.MessageSectionCodec
import com.ai.assistance.operit.core.chat.protocol.XmlEscaper
import com.ai.assistance.operit.data.model.MessageSection
import com.squareup.moshi.JsonReader
import java.io.IOException
import okio.BufferedSource
import okio.ByteString.Companion.encodeUtf8

/** 自动记忆使用的有界正文投影，输入为存储分段的 UTF-8 流。 */
internal object MemoryMessageProjection {
    private const val TEXT_LIMIT = 8_192
    private const val TOOL_LIMIT = 1_024
    private const val TOOL_FIELD_LIMIT = 128
    private const val TOOL_PARAM_LIMIT = 512
    private const val TOOL_PARAM_TAG_LENGTH = 23
    private const val STREAM_STEP = 8_192L
    private val legacyPrefix = MessageSectionStorage.LEGACY_PREFIX.encodeUtf8()
    private val envelopeFields = JsonReader.Options.of("sections")
    private val sectionFields = JsonReader.Options.of("type", "content", "name", "status", "params")

    /** 空的分段列或空数组由 DAO 按旧正文格式读取。只含执行片段的数组仍是有效记录。 */
    fun readSections(source: BufferedSource): String? {
        if (source.exhausted()) return null
        if (source.rangeEquals(0, legacyPrefix)) source.skip(legacyPrefix.size.toLong())
        return JsonReader.of(source).use { reader ->
            when (reader.peek()) {
                JsonReader.Token.BEGIN_ARRAY -> reader.readArray()
                JsonReader.Token.BEGIN_OBJECT -> {
                    reader.beginObject()
                    var foundSections = false
                    var content: String? = null
                    while (reader.hasNext()) {
                        if (reader.selectName(envelopeFields) == 0) {
                            foundSections = true
                            content = reader.readArray()
                        } else {
                            reader.skipName()
                            reader.skipEncodedValue()
                        }
                    }
                    reader.endObject()
                    check(foundSections) { "旧消息分段缺少 sections" }
                    content
                }
                else -> throw IOException("消息分段必须为数组或对象")
            }
        }
    }

    /** 升级期间尚未回填的旧正文最多扫描一个分块，截断处的未闭合工具仍按工具处理。 */
    fun readLegacyText(source: BufferedSource, size: Long, scanLimit: Int): String {
        if (source.rangeEquals(0, legacyPrefix)) return readSections(source).orEmpty()
        val prefix = source.readUtf8(minOf(size, scanLimit.toLong()))
        val sections = if (size > scanLimit) MessageSectionCodec.parseForDisplay(prefix) else MessageSectionCodec.parse(prefix)
        val output = Projection()
        for (section in sections) {
            when (section) {
                is MessageSection.Text -> output.appendText(section.content)
                is MessageSection.ToolCall -> output.appendToolCall(section.name, section.params)
                is MessageSection.ToolResult -> output.appendToolResult(section.name, section.status)
                else -> Unit
            }
        }
        return output.toString()
    }

    private fun JsonReader.readArray(): String? {
        beginArray()
        val output = Projection()
        var hasSections = false
        while (hasNext()) {
            hasSections = true
            readSection(output)
        }
        endArray()
        return if (hasSections) output.toString() else null
    }

    private fun JsonReader.readSection(output: Projection) {
        var type: String? = null
        var content = ""
        var name = ""
        var status = ""
        var params = emptyMap<String, String>()
        beginObject()
        while (hasNext()) {
            when (selectName(sectionFields)) {
                0 -> type = MessageSectionStorage.normalizeLegacyType(readPrefix(TOOL_FIELD_LIMIT))
                1 -> if (type == null || type == MessageSection.Text.TYPE) {
                    content = readPrefix(output.remainingText)
                } else {
                    skipEncodedValue()
                }
                2 -> name = readPrefix(output.remainingTools.coerceAtMost(TOOL_FIELD_LIMIT))
                3 -> status = readPrefix(output.remainingTools.coerceAtMost(TOOL_FIELD_LIMIT))
                4 -> if ((type == null || type == MessageSection.ToolCall.TYPE) && output.remainingTools > 0) {
                    params = readToolParams(output.remainingTools)
                } else {
                    skipEncodedValue()
                }
                else -> {
                    skipName()
                    skipEncodedValue()
                }
            }
        }
        endObject()
        when (type) {
            MessageSection.Text.TYPE -> output.appendText(content)
            MessageSection.ToolCall.TYPE -> output.appendToolCall(name, params)
            MessageSection.ToolResult.TYPE -> output.appendToolResult(name, status)
        }
    }

    private fun JsonReader.readToolParams(limit: Int): Map<String, String> {
        val params = linkedMapOf<String, String>()
        var remaining = limit
        beginObject()
        while (hasNext()) {
            if (remaining <= 0) {
                skipName()
                skipEncodedValue()
                continue
            }
            val name = nextName().take(TOOL_FIELD_LIMIT)
            val room = (remaining - name.length - TOOL_PARAM_TAG_LENGTH).coerceAtLeast(0)
            val value = readPrefix(minOf(room, TOOL_PARAM_LIMIT))
            params[name] = value
            remaining -= name.length + value.length + TOOL_PARAM_TAG_LENGTH
        }
        endObject()
        return params
    }

    // Moshi 的普通跳过可能缓存整段无转义字符串。逐段消耗编码值，只保留当前缓冲区。
    private fun JsonReader.skipEncodedValue() = nextSource().use { it.discardRemaining() }

    private fun BufferedSource.discardRemaining() {
        while (request(STREAM_STEP)) skip(STREAM_STEP)
        skip(buffer.size)
    }

    private fun JsonReader.readPrefix(limit: Int): String {
        if (limit == 0 || peek() != JsonReader.Token.STRING) {
            skipEncodedValue()
            return ""
        }
        return nextSource().use { value ->
            check(value.readByte().toInt() == '"'.code)
            val prefix = StringBuilder(minOf(limit, 256))
            while (prefix.length < limit) {
                when (val codePoint = value.readUtf8CodePoint()) {
                    '"'.code -> break
                    '\\'.code -> prefix.append(value.readEscape())
                    else -> {
                        if (Character.charCount(codePoint) > limit - prefix.length) break
                        prefix.appendCodePoint(codePoint)
                    }
                }
            }
            value.discardRemaining()
            if (prefix.lastOrNull()?.isHighSurrogate() == true) prefix.setLength(prefix.length - 1)
            prefix.toString()
        }
    }

    private fun BufferedSource.readEscape(): Char = when (val marker = readByte().toInt().toChar()) {
        '"', '\\', '/' -> marker
        'b' -> '\b'
        'f' -> '\u000c'
        'n' -> '\n'
        'r' -> '\r'
        't' -> '\t'
        'u' -> readUtf8(4).toInt(16).toChar()
        else -> throw IOException("消息分段含有无效的 JSON 转义")
    }

    private class Projection {
        private val content = StringBuilder()
        var remainingText = TEXT_LIMIT
            private set
        var remainingTools = TOOL_LIMIT
            private set

        fun appendText(text: String) {
            var end = minOf(text.length, remainingText)
            if (end > 0 && text[end - 1].isHighSurrogate()) end--
            content.append(text, 0, end)
            remainingText -= end
        }

        fun appendToolCall(name: String, params: Map<String, String>) {
            val open = "<tool name=\"${XmlEscaper.escape(name.take(TOOL_FIELD_LIMIT))}\">"
            val close = "</tool>"
            var room = remainingTools - open.length - close.length
            if (room < 0) return
            content.append(open)
            for ((key, value) in params) {
                if (value.length > room) continue
                val param = "<param name=\"${XmlEscaper.escape(key.take(TOOL_FIELD_LIMIT))}\">" +
                    XmlEscaper.escape(value) + "</param>"
                if (param.length > room) continue
                content.append(param)
                room -= param.length
            }
            content.append(close)
            remainingTools = room
        }

        fun appendToolResult(name: String, status: String) {
            val toolName = XmlEscaper.escape(name.take(TOOL_FIELD_LIMIT))
            val toolStatus = XmlEscaper.escape(status.take(TOOL_FIELD_LIMIT))
            val marker = "<tool_result name=\"$toolName\" status=\"$toolStatus\"></tool_result>"
            if (marker.length > remainingTools) return
            content.append(marker)
            remainingTools -= marker.length
        }

        override fun toString(): String = content.toString()
    }
}
