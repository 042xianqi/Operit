package com.ai.assistance.operit.data.model

import com.ai.assistance.operit.core.chat.protocol.MessageSectionCodec
import com.ai.assistance.operit.core.chat.tools.timing.ToolCallExecution
import com.ai.assistance.operit.data.chat.archive.OperitArchivedMessageVariant
import com.ai.assistance.operit.data.chat.serialization.MessageSectionStorage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageSectionStorageTest {
    @Test fun encode_writesReadableSectionsArray() {
        val message = ChatMessage(sender = "ai", content = sample())
        val entity = MessageEntity.fromChatMessage("chat", message, orderIndex = 0)
        assertTrue(entity.sections.startsWith("[{\"type\":\"thinking\""))
        assertFalse(entity.sections.contains("operit-sections:"))
        assertFalse(entity.searchText.contains("cGF5bG9hZA=="))
        assertTrue(entity.searchText.contains("answer"))
    }

    @Test fun entityRoundTrip_keepsProtocolAndHidesItFromDisplay() {
        val original = ChatMessage(sender = "ai", content = sample())
        val restored = MessageEntity.fromChatMessage("chat", original, 0).toChatMessage()
        assertEquals(original.resolvedSections(), restored.resolvedSections())
        assertTrue(restored.sections.any { it is MessageSection.Protocol })
        assertEquals(listOf(MessageSection.Thinking("draft"), MessageSection.Text("answer")), restored.displaySections())
    }

    @Test fun archiveRoundTrip_exportsSectionsWithoutContent() {
        val json = Json { encodeDefaults = true }
        val message = ChatMessage(sender = "ai", content = sample(), timestamp = 7L)
        val encoded = json.encodeToString(ChatMessage.serializer(), message)
        assertFalse(json.parseToJsonElement(encoded).jsonObject.containsKey("content"))
        assertTrue(encoded.contains("\"sections\""))
        val decoded = json.decodeFromString(ChatMessage.serializer(), encoded)
        assertEquals(message.resolvedSections(), decoded.resolvedSections())
        assertEquals(listOf(MessageSection.Thinking("draft"), MessageSection.Text("answer")), decoded.displaySections())
    }
    @Test fun archiveImport_convertsLegacyContent() {
        val json = Json { ignoreUnknownKeys = true }
        val legacy = """{"sender":"ai","content":"<think>draft</think>answer","timestamp":7}"""
        val decoded = json.decodeFromString(ChatMessage.serializer(), legacy)
        assertEquals(2, decoded.sections.size)
        assertEquals("draft", (decoded.sections[0] as MessageSection.Thinking).content)
        assertEquals(listOf(MessageSection.Thinking("draft"), MessageSection.Text("answer")), decoded.displaySections())
    }
    @Test fun decode_migratedDevelopmentEnvelopeFromLegacyContent() {
        val legacy = "operit-sections:1:{\"sections\":[{\"type\":\"com.ai.assistance.operit.data.model.MessageSection.Text\",\"content\":\"answer\"}]}"
        assertEquals(
            listOf(MessageSection.Text("answer")),
            MessageSectionStorage.decode("", legacy),
        )
    }
    @Test fun decode_acceptsEnvelopeAlreadyStoredInSections() {
        val stored = "{\"sections\":[{\"type\":\"com.ai.assistance.operit.data.model.MessageSection.Text\",\"content\":\"answer\"}]}"
        assertEquals(listOf(MessageSection.Text("answer")), MessageSectionStorage.decode(stored))
    }
    @Test fun decode_recoversCorruptSectionsFromLegacyText() {
        assertEquals(
            listOf(MessageSection.Text("legacy answer")),
            MessageSectionStorage.decode("{broken", "legacy answer"),
        )
    }
    @Test fun decode_corruptEntitySectionsFallsBackToLegacyText() {
        val entity = MessageEntity(
            chatId = "chat",
            sender = "ai",
            sections = "{broken",
            searchText = "legacy answer",
            orderIndex = 0,
        )
        assertEquals("legacy answer", entity.toChatMessage().content)
    }
    @Test fun decode_emptySectionsUsesLegacyTextWhileBackfillIsPending() {
        assertEquals(
            listOf(MessageSection.Text("legacy answer")),
            MessageSectionStorage.decode("[]", "legacy answer"),
        )
    }


    @Test fun decode_directArrayPreservesLongEscapedToolPayload() {
        val payload = "换行\n引号\"反斜杠\\和中文".repeat(8_192)
        val sections = listOf(
            MessageSection.Text("说明\n"),
            MessageSection.ToolResult("read_file", "success", payload),
            MessageSection.Protocol("provider", "hidden"),
        )
        val stored = MessageSectionStorage.encode(sections)
        assertEquals(sections, MessageSectionStorage.decode(" \n\t$stored\r\n"))
    }
    @Test fun decode_directArrayIgnoresUnknownFields() {
        val stored = """[{"type":"text","content":"回答","future":{"items":[1,2,3]}}]"""
        assertEquals(listOf(MessageSection.Text("回答")), MessageSectionStorage.decode(stored))
    }

    @Test fun databaseWriteStoresMatchingToolBodyOnceAndRestoresItInMessagesAndVariants() {
        val body = ("中😀\u0000\n引号\"反斜杠\\前</content>后").repeat(4_096)
        val raw = "<tool_result_RnD9 name=\"read_file\" status=\"ok\"><content> \n$body\r\n</content></TOOL_RESULT_rnd9>"
        val message = ChatMessage(sender = "ai", content = "$raw\n回答", timestamp = 42L)
        val entity = MessageEntity.fromChatMessage("chat", message, 3)
        val toolRecord = Json.parseToJsonElement(entity.sections).jsonArray.first().jsonObject

        assertEquals(raw, toolRecord.getValue("raw").jsonPrimitive.content)
        assertEquals("", toolRecord.getValue("content").jsonPrimitive.content)
        assertEquals("read_file $body\n回答", entity.searchText)
        val restored = entity.toChatMessage()
        assertEquals(message.content, restored.content)
        assertEquals(message.sections, restored.sections)

        val variant = MessageVariantEntity.fromChatMessage("chat", 42L, 1, message)
        val archivedVariant = OperitArchivedMessageVariant(variantIndex = 1, sections = message.sections)
        assertEquals(entity.sections, variant.sections)
        assertEquals(entity.searchText, variant.searchText)
        assertEquals(entity.sections, archivedVariant.toEntity("chat", 42L).sections)
        assertEquals(message.sections, variant.applyTo(message, 2).sections)
        val archive = Json.encodeToString(ChatMessage.serializer(), restored)
        assertEquals(message.sections, Json.decodeFromString(ChatMessage.serializer(), archive).sections)
    }

    @Test fun databaseWritePreservesNonredundantFieldsAndLegacyReadSemantics() {
        val sections = listOf(
            MessageSection.ToolResult("a", "ok", "另存正文"),
            MessageSection.ToolResult("b", "ok", "未收完", "<tool_result_x><content>开头<br/>"),
            MessageSection.ToolResult("c", "ok", "当前字段", "<tool_result><content>存档字段</content></tool_result>"),
            MessageSection.ToolResult("d", "ok", "", "<tool_result_x name=\"d\" />"),
            MessageSection.ToolResult("e", "ok", "直接正文", " \n<tool_result_x>直接正文</tool_result_x>\t"),
        )
        val stored = MessageSectionStorage.encodeForDatabase(sections)
        val storedBodies = Json.parseToJsonElement(stored).jsonArray.map { it.jsonObject.getValue("content").jsonPrimitive.content }
        assertEquals(listOf("另存正文", "未收完", "当前字段", "", ""), storedBodies)
        assertEquals(MessageSectionStorage.decode(MessageSectionStorage.encode(sections)), MessageSectionStorage.decode(stored))
    }

    @Test fun databaseWriteResolvesEditedContentBeforeEncoding() {
        val message = ChatMessage("ai", "<tool_result><content>旧</content></tool_result>回答")
        message.content = "<tool_result><content>新</content></tool_result>回答"
        val entity = MessageEntity.fromChatMessage("chat", message, 0)
        assertEquals(message.content, entity.toChatMessage().content)
        assertEquals(" 新回答", entity.searchText)
    }

    @Test fun databaseWriteUsesTheSameJsonEscapingAsTheArchiveEncoder() {
        val sections = listOf(
            MessageSection.Text("\uD800 单独的 UTF-16 码元 \uDC00"),
            MessageSection.Text("引号\" 反斜杠\\ NUL\u0000 补充字符😀"),
        )
        val stored = MessageSectionStorage.encodeForDatabase(sections)
        assertEquals(MessageSectionStorage.encode(sections), stored)
        assertEquals(sections, MessageSectionStorage.decode(stored))
    }

    @Test fun databaseWriteKeepsOneMultiMegabyteToolResultAndRestoresTheRemovedDuplicate() {
        val body = ("正文" + "x".repeat(2_048) + "\u0000\"\\\n\uD800|😀|\uDC00尾").repeat(1_024)
        assertTrue(body.length > 2 * 1_024 * 1_024)
        val raw = "<tool_result_Large7 name=\"read_file\" status=\"ok\"><content>\n$body\n</content></tool_result_Large7>"
        val result = MessageSection.ToolResult("read_file", "ok", body, raw)
        val stored = MessageSectionStorage.encodeForDatabase(listOf(result))
        assertEquals(MessageSectionStorage.encode(listOf(result.copy(content = ""))), stored)
        assertEquals(listOf(result), MessageSectionStorage.decode(stored))
    }

    @Test fun databaseWritePreservesMultiMegabyteArrayFieldOrderAndExactJsonEscapes() {
        val allControls = (0..0x1f).map { it.toChar() }.joinToString("")
        val body = ("x".repeat(1_024) + allControls + "中文😀/\"\\\u2028\u2029\uD800|\uDC00尾").repeat(1_024)
        val sections = listOf(
            MessageSection.ToolCall(
                name = "read_file",
                params = linkedMapOf("z\n" to "第一", "a\u0000" to "第二"),
                execution = ToolCallExecution(2, "clock", startedMs = 9_007_199_254_740_993L, stopped = true),
            ),
            MessageSection.ToolResult("read_file", "ok", body),
            MessageSection.Protocol("synthetic:protocol", body),
            MessageSection.Search("Search fixture"),
            MessageSection.Status("<status>保留</status>"),
        )
        assertTrue(body.length * 2 > 2 * 1_024 * 1_024)
        val stored = MessageSectionStorage.encodeForDatabase(sections)
        assertEquals(MessageSectionStorage.encode(sections), stored)
        assertEquals(sections, MessageSectionStorage.decode(stored))
    }

    private fun sample(): String =
        "<think>draft</think>answer<meta provider=\"openai:responses_reasoning\">cGF5bG9hZA==</meta>"

    @Test fun thinkingRoundTripDoesNotPersistRuntimeBoundary() {
        val thought = "前半</think>后半"
        val sections = listOf(MessageSection.Thinking(thought), MessageSection.Text("回答"))
        val stored = MessageSectionStorage.encode(sections)
        assertFalse(stored.contains("token="))
        assertFalse(stored.contains("markup"))
        val restored = MessageSectionStorage.decode(stored)
        assertEquals(sections, restored)
        val rendered = MessageSectionCodec.render(restored)
        assertEquals(rendered, MessageSectionCodec.render(restored))
        assertEquals(sections, MessageSectionCodec.parse(rendered))
    }
}
