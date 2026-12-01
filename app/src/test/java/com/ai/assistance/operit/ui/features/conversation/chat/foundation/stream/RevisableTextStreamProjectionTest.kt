package com.ai.assistance.operit.ui.features.conversation.chat.foundation.stream

import com.ai.assistance.operit.util.stream.MutableSharedStreamImpl
import com.ai.assistance.operit.util.stream.Stream
import com.ai.assistance.operit.util.stream.StreamRollbackPrefix
import com.ai.assistance.operit.util.stream.TextStreamEvent
import com.ai.assistance.operit.util.stream.TextStreamEventType
import com.ai.assistance.operit.util.stream.stream
import com.ai.assistance.operit.util.stream.withEventChannel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RevisableTextStreamProjectionTest {
    private fun save(at: Int) = TextStreamEvent(TextStreamEventType.SAVEPOINT, "retry", at)
    private fun rollback(at: Int, length: Int) =
        TextStreamEvent(TextStreamEventType.ROLLBACK, "retry", at, length)

    private suspend fun Stream<String>.text(): String = buildString {
        this@text.collect { append(it) }
    }

    @Test
    fun completedGroupsRestoreAsOnePrefixAndNewTextContinuesSeparately() = runBlocking {
        withTimeout(5_000) {
            val source = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
            val history = buildString {
                repeat(40) { index ->
                    val request = "<tool name=\"read_file\">file-$index</tool>"
                    val result = "<tool_result name=\"read_file\">结果-$index</tool_result>"
                    source.emit(request)
                    source.emit(result)
                    source.emit("第 $index 组已经结束。\n")
                    append(request).append(result).append("第 $index 组已经结束。\n")
                }
            }
            val published = mutableListOf<Stream<String>>()
            val restored = CompletableDeferred<Stream<String>>()
            val projection = launch(start = CoroutineStart.UNDISPATCHED) {
                collectRevisableTextStream(source) { output ->
                    published += output
                    if (output is StreamRollbackPrefix) restored.complete(output)
                }
            }
            val output = restored.await()
            assertEquals(history, (output as StreamRollbackPrefix).rollbackPrefix)
            source.emit("新的工具仍在执行。")
            source.close()
            projection.join()
            assertEquals("新的工具仍在执行。", output.text())
            assertEquals(1, published.count { it is StreamRollbackPrefix })
        }
    }

    @Test
    fun cachedRollbackAndProtocolMetadataAreAppliedBeforePublishingHistory() = runBlocking {
        val text = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
        val events = MutableSharedStreamImpl<TextStreamEvent>(replay = Int.MAX_VALUE)
        val prefix = "保留😀<meta provider=\"openai:responses_reasoning\">hidden</meta>"
        val discarded = "<tool name=\"bad\">已撤销</tool>"
        text.emit(prefix)
        text.emit(discarded)
        text.emit("正确正文")
        events.emit(save(prefix.length))
        events.emit(rollback(prefix.length, discarded.length))
        text.close()
        val published = mutableListOf<Stream<String>>()
        collectRevisableTextStream(text.withEventChannel(events)) { published += it }
        val output = published.last()
        assertEquals("保留😀正确正文", (output as StreamRollbackPrefix).rollbackPrefix)
        assertEquals("", output.text())
        assertFalse(output.rollbackPrefix.contains("hidden"))
        assertFalse(output.rollbackPrefix.contains("已撤销"))
    }

    @Test
    fun delayedDeliveryOfAlreadyReconciledEventsDoesNotRollbackNewTextAgain() = runBlocking {
        withTimeout(5_000) {
            val text = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
            val events = MutableSharedStreamImpl<TextStreamEvent>(replay = Int.MAX_VALUE)
            text.emit("前错误正确")
            events.emit(save(1))
            events.emit(rollback(1, 2))
            val published = mutableListOf<Stream<String>>()
            val projection = launch(start = CoroutineStart.UNDISPATCHED) {
                collectRevisableTextStream(text.withEventChannel(events)) { published += it }
            }
            // 先完成缓存对账，再让独立的事件订阅送达相同历史。
            yield()
            assertEquals(1, events.subscriptionCount)
            text.emit("后续")
            text.close()
            projection.join()
            val restored = published.filterIsInstance<StreamRollbackPrefix>()
            assertEquals(1, restored.size)
            assertEquals("前正确", restored.single().rollbackPrefix)
            assertEquals("后续", published.last().text())
        }
    }

    @Test
    fun aLiveRollbackAfterRestorationReplacesOnlyTheFailedTail() = runBlocking {
        withTimeout(5_000) {
            val text = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
            val events = MutableSharedStreamImpl<TextStreamEvent>(replay = Int.MAX_VALUE)
            text.emit("保留")
            val published = mutableListOf<Stream<String>>()
            val changed = CompletableDeferred<Stream<String>>()
            val projection = launch(start = CoroutineStart.UNDISPATCHED) {
                collectRevisableTextStream(text.withEventChannel(events)) { output ->
                    published += output
                    if (published.count { it is StreamRollbackPrefix } == 2) changed.complete(output)
                }
            }
            events.emit(save(2))
            text.emit("错误")
            events.emit(rollback(2, 2))
            val corrected = changed.await()
            text.emit("正确")
            text.close()
            projection.join()
            assertEquals("保留", (corrected as StreamRollbackPrefix).rollbackPrefix)
            assertEquals("正确", corrected.text())
            assertEquals(2, published.count { it is StreamRollbackPrefix })
        }
    }

    @Test
    fun anIncompleteProtocolTagKeepsItsParserStateAcrossTheReplayBoundary() = runBlocking {
        withTimeout(5_000) {
            val source = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
            source.emit("前😀<me")
            var output: Stream<String>? = null
            val projection = launch(start = CoroutineStart.UNDISPATCHED) {
                collectRevisableTextStream(source) { output = it }
            }
            source.emit("ta provider='openai:responses_reasoning'>secret</meta>后😀")
            source.close()
            projection.join()
            val restored = requireNotNull(output)
            assertEquals("前😀", (restored as StreamRollbackPrefix).rollbackPrefix)
            assertEquals("后😀", restored.text())
        }
    }

    @Test
    fun aColdStreamStillPublishesItsIncrementalTextWithoutAHistoryPrefix() = runBlocking {
        val source = stream<String> {
            emit("前<me")
            emit("ta provider='openai:responses_reasoning'>secret</meta>")
            emit("后")
        }
        val published = mutableListOf<Stream<String>>()
        collectRevisableTextStream(source) { published += it }
        assertEquals(1, published.size)
        assertFalse(published.single() is StreamRollbackPrefix)
        assertEquals("前后", published.single().text())
    }
}
