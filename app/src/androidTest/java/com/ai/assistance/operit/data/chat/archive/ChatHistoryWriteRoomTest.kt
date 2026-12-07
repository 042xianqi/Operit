package com.ai.assistance.operit.data.chat.archive

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.data.chat.serialization.MessageSectionStorage
import com.ai.assistance.operit.data.db.AppDatabase
import com.ai.assistance.operit.data.model.ChatEntity
import com.ai.assistance.operit.data.model.ChatMessage
import com.ai.assistance.operit.data.model.MessageEntity
import com.ai.assistance.operit.data.model.MessageVariantEntity
import com.ai.assistance.operit.data.repository.ChatHistoryManager
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatHistoryWriteRoomTest {
    @Test
    fun replacesLargeBaseMessageAndVariantInPlace() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = AppDatabase.getDatabase(context)
        val manager = ChatHistoryManager.getInstance(context)
        val chatId = "history-write-test-${UUID.randomUUID()}"
        val timestamp = 42L
        database.chatDao().insertChat(ChatEntity(id = chatId, title = "定稿写入测试"))
        try {
            val old = sample("旧记录", timestamp, 0)
            val oldSections = MessageSectionStorage.encode(old.sections)
            assertTrue(oldSections.length > 2 * 1024 * 1024)
            val oldRow = MessageEntity.fromChatMessage(chatId, old, orderIndex = 7).copy(sections = oldSections)
            val messageId = database.messageDao().insertMessage(oldRow)
            val oldVariant = MessageVariantEntity.fromChatMessage(chatId, timestamp, 1, old).copy(sections = oldSections)
            val variantId = database.messageVariantDao().insertVariant(oldVariant)

            repeat(2) { index ->
                val expectedBase = sample("正文$index", timestamp, 0)
                val expectedVariant = sample("候选$index", timestamp, 1)
                manager.updateMessage(chatId, expectedBase)
                manager.updateMessage(chatId, expectedVariant)

                val base = checkNotNull(database.chatContentDao().getMessageByTimestamp(chatId, timestamp))
                val variant = checkNotNull(database.chatContentDao().getVariantForMessage(chatId, timestamp, 1))
                assertEquals(messageId, base.messageId)
                assertEquals(7, base.orderIndex)
                assertEquals(1, base.selectedVariantIndex)
                assertEquals(variantId, variant.variantId)
                assertEquals(expectedBase.content, base.toChatMessage().content)
                assertEquals(expectedVariant.content, variant.applyTo(base.toChatMessage(), 2).content)
                assertTrue(base.sections.length < oldSections.length)
                assertTrue(variant.sections.length < oldSections.length)
            }
        } finally {
            database.chatDao().deleteChat(chatId)
        }
    }

    private fun sample(label: String, timestamp: Long, selectedVariantIndex: Int): ChatMessage {
        val body = "$label\n" + "数据😀\u0000\n引号\"\\".repeat(3_600)
        val result = "<tool_result_x4 name=\"read_file\" status=\"ok\"><content>$body</content></tool_result_x4>"
        return ChatMessage("ai", result.repeat(36) + label, timestamp = timestamp, selectedVariantIndex = selectedVariantIndex)
    }
}
