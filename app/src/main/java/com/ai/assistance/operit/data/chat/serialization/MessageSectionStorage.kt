package com.ai.assistance.operit.data.chat.serialization

import com.ai.assistance.operit.core.chat.protocol.MessageSectionCodec
import com.ai.assistance.operit.data.model.MessageSection
import com.ai.assistance.operit.util.toolmarkup.ToolResultMarkup
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** 数据库 sections 列和 CSV 单元格共用的纯 JSON 数组格式。 */
object MessageSectionStorage {
    internal const val LEGACY_PREFIX = "operit-sections:1:"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(sections: List<MessageSection>): String = json.encodeToString(sections)

    internal fun encodeForDatabase(sections: List<MessageSection>): String {
        if (sections.size <= 1) return encode(sections.map(::compactToolResult))

        // 逐片段限制序列化器的临时数组大小，再按实际长度一次分配拼接缓冲区。
        val encoded = sections.map { json.encodeToString(compactToolResult(it)) }
        val length = encoded.sumOf { it.length } + encoded.size + 1
        return buildString(length) {
            encoded.joinTo(this, separator = ",", prefix = "[", postfix = "]")
        }
    }

    private fun compactToolResult(section: MessageSection): MessageSection {
        if (section !is MessageSection.ToolResult || section.content.isEmpty()) return section
        val range = ToolResultMarkup.trimmedContentRangeFromBlock(section.raw) ?: return section
        // 原始标签已经完整保存正文，读取时从同一范围恢复，避免序列化第二份。
        return if (section.matchesContent(range)) section.copy(content = "") else section
    }

    fun decode(stored: String, legacyContent: String = ""): List<MessageSection> {
        if (stored.isNotEmpty()) {
            val decoded = try {
                decodeStored(stored)
            } catch (_: Exception) {
                null
            }
            if (decoded != null && (decoded.isNotEmpty() || legacyContent.isEmpty())) return restoreToolResultContent(decoded)
        }
        if (legacyContent.isEmpty()) return emptyList()
        return try {
            decodeLegacy(legacyContent)
        } catch (_: Exception) {
            try {
                MessageSectionCodec.parse(legacyContent)
            } catch (_: Exception) {
                listOf(MessageSection.Text(legacyContent))
            }
        }
    }

    private fun restoreToolResultContent(sections: List<MessageSection>): List<MessageSection> {
        return sections.filterNot {
            it is MessageSection.Protocol && it.provider == "operit:tool_timing"
        }.map { section ->
            if (section !is MessageSection.ToolResult) return@map section
            val range = ToolResultMarkup.trimmedContentRangeFromBlock(section.raw) ?: return@map section
            if (section.matchesContent(range)) section else section.copy(content = section.raw.substring(range))
        }
    }

    private fun MessageSection.ToolResult.matchesContent(range: IntRange): Boolean =
        content.length == range.last + 1 - range.first &&
            raw.regionMatches(range.first, content, 0, content.length)

    private fun decodeStored(stored: String): List<MessageSection> {
        if (stored.startsWith(LEGACY_PREFIX)) return decodeLegacy(stored)
        // 规范数组直接解码，避免长工具结果先生成完整 JSON 树，再生成片段对象。
        if (stored.firstOrNull { !it.isWhitespace() } == '[') {
            return json.decodeFromString<List<MessageSection>>(stored)
        }
        return when (val element = json.parseToJsonElement(stored)) {
            is JsonObject -> decodeLegacySections(
                element["sections"]
                    ?: throw kotlinx.serialization.SerializationException("Missing sections field")
            )
            else -> throw kotlinx.serialization.SerializationException(
                "Expected a sections array or envelope"
            )
        }
    }


    /** 只在旧库升级、旧备份导入时调用，保留已写入的开发版前缀记录。 */
    fun decodeLegacy(content: String): List<MessageSection> {
        if (!content.startsWith(LEGACY_PREFIX)) return restoreToolResultContent(MessageSectionCodec.parse(content))
        val envelope = json.parseToJsonElement(content.removePrefix(LEGACY_PREFIX)).jsonObject
        return decodeLegacySections(envelope.getValue("sections"))
    }

    internal fun decodeLegacySections(element: JsonElement): List<MessageSection> {
        return element.jsonArray.map { item ->
            val fields = item.jsonObject.toMutableMap()
            fields["type"] = JsonPrimitive(normalizeLegacyType(fields.getValue("type").jsonPrimitive.content))
            json.decodeFromJsonElement<MessageSection>(JsonObject(fields))
        }.let(::restoreToolResultContent)
    }

    internal fun normalizeLegacyType(type: String): String = when (val name = type.substringAfterLast('.')) {
        "Text" -> MessageSection.Text.TYPE
        "Thinking" -> MessageSection.Thinking.TYPE
        "ToolCall" -> MessageSection.ToolCall.TYPE
        "ToolResult" -> MessageSection.ToolResult.TYPE
        "Protocol" -> MessageSection.Protocol.TYPE
        "Search" -> MessageSection.Search.TYPE
        "Status" -> MessageSection.Status.TYPE
        else -> name
    }
}
