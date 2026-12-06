package com.ai.assistance.operit.data.dao

import android.content.Context
import androidx.room.Room
import com.ai.assistance.operit.data.chat.serialization.MessageSectionStorage
import com.ai.assistance.operit.data.db.AppDatabase
import com.ai.assistance.operit.data.db.JdbcSQLiteDriver
import com.ai.assistance.operit.data.model.ChatEntity
import com.ai.assistance.operit.data.model.ChatMessage
import com.ai.assistance.operit.data.model.MessageEntity
import com.ai.assistance.operit.data.model.MessageSection
import com.ai.assistance.operit.data.model.MessageVariantEntity
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/**
 * 真实 Room + JVM SQLite 驱动下的消息读取测试。
 *
 * 重点覆盖 U+0000：SQLite 的 LENGTH/SUBSTR 把 TEXT 当字符处理并在第一个 NUL 处截断，
 * 旧实现会把 `AB + NUL + CD` 读成 `AB`，把整条 PDF 工具结果和后续回复丢掉。
 * 修复后按 BLOB 字节分段，这些用例保证短消息、长消息、跨分块边界和消息变体都能完整还原。
 */
class ChatContentDaoNulContentTest {

    private lateinit var tempDir: File
    private lateinit var database: AppDatabase
    private lateinit var chatContentDao: ChatContentDao

    private val chatId = "chat-nul-content"

    @Before
    fun setUp() = runBlocking {
        tempDir = createTempDirectory("chat-content-nul-test").toFile()
        val context = mock<Context>()
        whenever(context.applicationContext).thenReturn(context)
        whenever(context.packageName).thenReturn("com.ai.assistance.operit")
        whenever(context.filesDir).thenReturn(tempDir)
        whenever(context.cacheDir).thenReturn(tempDir)
        whenever(context.getDatabasePath(any())).thenAnswer { invocation ->
            File(tempDir, invocation.getArgument<String>(0))
        }

        database =
            Room.databaseBuilder(context, AppDatabase::class.java, "app_database")
                .setDriver(JdbcSQLiteDriver())
                .allowMainThreadQueries()
                .build()
        chatContentDao = database.chatContentDao()
        database.chatDao().insertChat(ChatEntity(id = chatId, title = "NUL content"))
    }

    @After
    fun tearDown() {
        database.close()
        tempDir.deleteRecursively()
    }

    @Test
    fun shortMessageWithNulIsRestoredCompletely() = runBlocking {
        val content = "AB\u0000CD"
        insertMessage(timestamp = 1L, orderIndex = 0, content = content)

        val messages = chatContentDao.getMessagesForChat(chatId)

        assertEquals(1, messages.size)
        assertEquals(content, messages.single().content)
        assertEquals(5, messages.single().content.length)
    }

    @Test
    fun emptyContentIsRestoredAsEmptyString() = runBlocking {
        insertMessage(timestamp = 1L, orderIndex = 0, content = "")

        assertEquals("", chatContentDao.getMessagesForChat(chatId).single().content)
    }

    @Test
    fun messageWithLeadingAndMultipleNulCharactersIsRestoredCompletely() = runBlocking {
        val content = "\u0000A\u0000B\u0000C\u0000"
        insertMessage(timestamp = 1L, orderIndex = 0, content = content)

        val message = chatContentDao.getMessagesForChat(chatId).single()

        assertEquals(content, message.content)
        assertEquals(content.length, message.content.length)
    }

    @Test
    fun longMessageWithNulAndMultibyteCharacterAcrossChunkBoundaryIsRestoredCompletely() =
        runBlocking {
            // 65,535 个 ASCII 字节之后放一个 3 字节汉字：首块正好切在该字符的第一个字节之后，
            // 只有先把所有字节拼起来再按 UTF-8 解码才能得到正确文本。
            val content =
                buildString {
                    repeat(65_535) { append('a') }
                    append('中')
                    append("\u0000boundary-after-nul")
                    repeat(70_000) { append('b') }
                    append('\u0000')
                    append("emoji-😀-tail")
                    repeat(60_000) { append('c') }
                }
            insertMessage(timestamp = 1L, orderIndex = 0, content = content)

            val message = chatContentDao.getMessagesForChat(chatId).single()

            assertEquals(content, message.content)
            assertArrayEquals(content.toByteArray(Charsets.UTF_8), message.content.toByteArray(Charsets.UTF_8))
        }

    @Test
    fun alternativesReadPathsAlsoRestoreNulContent() = runBlocking {
        val content = "start\u0000middle\u0000end"
        insertMessage(timestamp = 100L, orderIndex = 0, content = content)

        assertEquals(content, chatContentDao.getMessageByTimestamp(chatId, 100L)?.content)
        assertEquals(content, chatContentDao.getMessagesForChatAsc(chatId, 10).single().content)
        assertEquals(content, chatContentDao.getMessagesForChatDesc(chatId, 10).single().content)
        assertEquals(
            content,
            chatContentDao.getMessagesForChatInRangeAsc(chatId, null, null, null).single().content,
        )
        assertEquals(
            content,
            chatContentDao.getMessagesForChatBeforeTimestampDesc(chatId, 100L, 10).single().content,
        )
    }

    @Test
    fun longMessageWithoutNulStillUsesChunkedRead() = runBlocking {
        val content = buildString {
            repeat(200_000) { append(('a'.code + (it % 26)).toChar()) }
            append("😀")
        }
        insertMessage(timestamp = 1L, orderIndex = 0, content = content)

        assertEquals(content, chatContentDao.getMessagesForChat(chatId).single().content)
    }

    @Test
    fun shortVariantWithNulIsRestoredCompletely() = runBlocking {
        val baseContent = "base"
        val variantContent = "variant\u0000with\u0000nul"
        insertMessage(timestamp = 10L, orderIndex = 0, content = baseContent, selectedVariantIndex = 1)
        database.messageVariantDao().insertVariant(
            MessageVariantEntity(
                chatId = chatId,
                messageTimestamp = 10L,
                variantIndex = 1,
                sections = encodeSections(variantContent),
                searchText = variantContent,
            )
        )

        val variants = chatContentDao.getVariantsForChat(chatId)
        assertEquals(1, variants.size)
        assertEquals(variantContent, variants.single().content)
        assertEquals(
            variantContent,
            chatContentDao.getVariantForMessage(chatId, 10L, 1)?.content,
        )
        assertEquals(
            variantContent,
            chatContentDao.getVariantsForMessages(chatId, listOf(10L)).single().content,
        )
    }

    @Test
    fun longVariantWithNulAcrossChunkBoundariesIsRestoredCompletely() = runBlocking {
        val variantContent = buildString {
            repeat(65_535) { append('x') }
            append('中')
            append("\u0000variant-boundary")
            repeat(80_000) { append('y') }
            append('\u0000')
            append("tail")
        }
        insertMessage(timestamp = 20L, orderIndex = 0, content = "base")
        database.messageVariantDao().insertVariant(
            MessageVariantEntity(
                chatId = chatId,
                messageTimestamp = 20L,
                variantIndex = 1,
                sections = encodeSections(variantContent),
                searchText = variantContent,
            )
        )

        assertEquals(
            variantContent,
            chatContentDao.getVariantsForMessage(chatId, 20L).single().content,
        )
        assertEquals(
            variantContent,
            chatContentDao.getVariantForMessage(chatId, 20L, 1)?.content,
        )
    }

    @Test
    fun selectedVariantContentIsRestoredCompletelyForHistoryHydration() = runBlocking {
        val baseContent = "base message"
        val selectedVariantContent = "selected\u0000variant\u0000content"
        insertMessage(timestamp = 30L, orderIndex = 0, content = baseContent, selectedVariantIndex = 1)
        database.messageVariantDao().insertVariant(
            MessageVariantEntity(
                chatId = chatId,
                messageTimestamp = 30L,
                variantIndex = 1,
                sections = encodeSections(selectedVariantContent),
                searchText = selectedVariantContent,
            )
        )

        val messages = chatContentDao.getMessagesForChat(chatId)
        val variants = chatContentDao.getVariantsForMessages(chatId, listOf(30L))

        assertEquals(baseContent, messages.single().content)
        assertEquals(selectedVariantContent, variants.single().content)
    }

    @Test
    fun structuredAndSearchFieldsAreReadIndependentlyAcrossByteBoundaries() = runBlocking {
        val prefixBytes = encodeSections("中").substringBefore("中").toByteArray(Charsets.UTF_8).size
        val sections = encodeSections("a".repeat(65_535 - prefixBytes) + "中" + "b".repeat(80_000))
        val searchText = "x".repeat(65_535) + "😀\u0000" + "y".repeat(90_000)
        database.messageDao().insertMessage(
            MessageEntity(chatId = chatId, sender = "ai", sections = sections, searchText = searchText, timestamp = 40L, orderIndex = 0)
        )
        val message = chatContentDao.getMessagesForChat(chatId).single()
        assertEquals(sections, message.sections)
        assertEquals(searchText, message.searchText)
    }

    @Test
    fun runtimeWindowRestoresBaseAndSelectedVariantFields() = runBlocking {
        val content = "正文\u0000保留"
        val variant = "候选\u0000" + "中".repeat(50_000)
        insertMessage(50L, 0, content, selectedVariantIndex = 1)
        database.messageVariantDao().insertVariant(
            MessageVariantEntity(chatId = chatId, messageTimestamp = 50L, variantIndex = 1, sections = encodeSections(variant), searchText = variant)
        )
        val unselected = "未选候选" + "字".repeat(60_000)
        database.messageVariantDao().insertVariant(
            MessageVariantEntity(
                chatId = chatId,
                messageTimestamp = 50L,
                variantIndex = 2,
                sections = encodeSections(unselected),
                searchText = unselected,
            )
        )
        insertMessage(60L, 1, "窗口之外")

        val snapshot = chatContentDao.getRuntimeMessagesForChatWindow(chatId, 50L, 50L)
        assertEquals(content, snapshot.messages.single().content)
        assertEquals(variant, snapshot.selectedVariants.single().content)
        val displayed = snapshot.toChatMessages().single()
        assertEquals(variant, displayed.content)
        assertEquals(1, displayed.selectedVariantIndex)
        assertEquals(3, displayed.variantCount)
    }

    @Test
    fun displayWindowBoundsAreExclusiveAndScopedToTheChat() = runBlocking {
        insertMessage(20L, 0, "早于窗口")
        insertMessage(30L, 1, "窗口内")
        insertMessage(40L, 2, "晚于窗口")
        database.chatDao().insertChat(ChatEntity(id = "other-chat", title = "其他会话"))
        database.messageDao().insertMessage(
            MessageEntity(
                chatId = "other-chat", sender = "user", sections = "[]", searchText = "", timestamp = 10L, orderIndex = 0,
            )
        )

        val dao = database.messageDao()
        assertEquals(MessageWindowBounds(true, true), dao.getMessageWindowBounds(chatId, 30L, 30L))
        assertEquals(MessageWindowBounds(false, true), dao.getMessageWindowBounds(chatId, 20L, 30L))
        assertEquals(MessageWindowBounds(true, false), dao.getMessageWindowBounds(chatId, 30L, 40L))
        assertEquals(MessageWindowBounds(false, false), dao.getMessageWindowBounds(chatId, 20L, 40L))
    }

    @Test
    fun automaticMemoryKeepsWindowAndReadsPastLargeSections() = runBlocking {
        insertMessage(10L, 0, "窗口之外")
        insertAutomaticMemoryMessage(20L, "user", encodeSections("问题"), "索引中不应进入历史")
        insertAutomaticMemoryMessage(25L, "system", encodeSections("系统记录"), "")
        val body = "TOOL_RESULT_BODY" + "r".repeat(1_200_000)
        val result = MessageSection.ToolResult(name = "read_file", status = "ok", content = body, raw = body)
        val sample = MessageSectionStorage.encode(listOf(result, MessageSection.Text("中")))
        val beforeText = sample.substringBeforeLast("中").toByteArray(Charsets.UTF_8).size
        val padding = (65_535 - beforeText % 65_536).coerceAtLeast(0)
        val sections = MessageSectionStorage.encode(
            listOf(result.copy(raw = body + "r".repeat(padding)), MessageSection.Text("中\u0000😀 正文")),
        )
        insertAutomaticMemoryMessage(30L, "ai", sections, "SEARCH_INDEX" + "s".repeat(300_000))
        insertMessage(40L, 4, "触发时间之后")

        assertEquals(
            listOf(
                MemoryHistoryMessage("user", "问题"),
                MemoryHistoryMessage("ai", "<tool_result name=\"read_file\" status=\"ok\"></tool_result>中\u0000😀 正文"),
            ),
            chatContentDao.getAutomaticMemoryHistory(chatId, maxTimestamp = 30L, limit = 3),
        )
        assertEquals(
            listOf(MemoryHistoryMessage("ai", "<tool_result name=\"read_file\" status=\"ok\"></tool_result>中\u0000😀 正文")),
            chatContentDao.getAutomaticMemoryHistory(chatId, maxTimestamp = 30L, limit = 2),
        )
    }

    @Test
    fun automaticMemoryReadsLegacyTextForUnconvertedRows() = runBlocking {
        val legacy = "早期正文<tool_result name=\"read\" status=\"ok\"><content>旧工具输出</content></tool_result>后文"
        insertAutomaticMemoryMessage(10L, "user", sections = "", searchText = legacy)
        insertAutomaticMemoryMessage(20L, "ai", sections = "[]", searchText = "正文😀")
        insertAutomaticMemoryMessage(30L, "ai", sections = """[{"type":"thinking","content":"内部思考"}]""", searchText = "内部索引")

        assertEquals(
            listOf(
                MemoryHistoryMessage("user", "早期正文<tool_result name=\"read\" status=\"ok\"></tool_result>后文"),
                MemoryHistoryMessage("ai", "正文😀"),
                MemoryHistoryMessage("ai", ""),
            ),
            chatContentDao.getAutomaticMemoryHistory(chatId, maxTimestamp = 30L, limit = 48),
        )
    }

    private suspend fun insertAutomaticMemoryMessage(timestamp: Long, sender: String, sections: String, searchText: String) {
        database.messageDao().insertMessage(
            MessageEntity(chatId = chatId, sender = sender, sections = sections, searchText = searchText, timestamp = timestamp, orderIndex = timestamp.toInt()),
        )
    }

    private fun encodeSections(content: String): String =
        MessageSectionStorage.encode(ChatMessage(sender = "ai", content = content, timestamp = 0L).resolvedSections())

    private val MessageEntity.content: String
        get() = toChatMessage().content.also { assertEquals(searchText, it) }

    private val MessageVariantEntity.content: String
        get() = applyTo(ChatMessage(sender = "ai", timestamp = messageTimestamp), 2).content.also {
            assertEquals(searchText, it)
        }

    private suspend fun insertMessage(
        timestamp: Long,
        orderIndex: Int,
        content: String,
        selectedVariantIndex: Int = 0,
    ) {
        database.messageDao().insertMessage(
            MessageEntity(
                chatId = chatId,
                sender = "ai",
                sections = encodeSections(content),
                searchText = content,
                timestamp = timestamp,
                orderIndex = orderIndex,
                selectedVariantIndex = selectedVariantIndex,
            )
        )
    }
}
