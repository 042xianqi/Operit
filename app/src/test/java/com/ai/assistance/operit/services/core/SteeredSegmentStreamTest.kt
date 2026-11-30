package com.ai.assistance.operit.services.core

import com.ai.assistance.operit.core.chat.runtime.ConversationRoundManager
import com.ai.assistance.operit.data.model.ChatMessage
import com.ai.assistance.operit.util.logging.AppLogger
import com.ai.assistance.operit.util.stream.MutableSharedStreamImpl
import com.ai.assistance.operit.util.stream.SharedStream
import com.ai.assistance.operit.util.stream.StreamCollector
import com.ai.assistance.operit.util.stream.StreamLogger
import com.ai.assistance.operit.util.stream.TextStreamEvent
import com.ai.assistance.operit.util.stream.TextStreamEventCarrier
import com.ai.assistance.operit.util.stream.TextStreamEventType.ROLLBACK
import com.ai.assistance.operit.util.stream.TextStreamEventType.SAVEPOINT
import com.ai.assistance.operit.util.stream.applyRevisionEvents
import com.ai.assistance.operit.util.stream.withEventChannel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito.mockStatic

class SteeredSegmentStreamTest {
    @Test fun successiveToolRoundsAppendWithoutRendererRollback() {
        mockStatic(AppLogger::class.java).use {
            val rounds = ConversationRoundManager()
            val segment = SteeredSegmentStream(rawStart = 0)
            var rawOffset = 0
            repeat(3) { round ->
                val start = rounds.startNewRound()
                segment.append(start, rawOffset)
                rawOffset += start.length
                for (chunk in listOf("<think>round $round</think>", "reply", "<tool_result>done</tool_result>")) {
                    rounds.appendChunk(chunk)
                    segment.append(chunk, rawOffset)
                    rawOffset += chunk.length
                }
            }
            assertTrue(segment.stream.events().isEmpty())
            assertEquals(rounds.getDisplayContent(), segment.stream.replayCache.joinToString(""))
            segment.close()
        }
    }

    @Test fun sourceDeliversWhileOpenAndStaticOrRepeatedSnapshotsDoNotDriveIt() = runBlocking {
        StreamLogger.setEnabled(false)
        val transcript = SteeredTranscript()
        try {
            val raw = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
            raw.tryEmit("before")
            transcript.attachSource(raw, this)
            transcript.add("before", 3, 1, 6, 0)
            val seed = ChatMessage(sender = "ai", timestamp = 1, content = "before", contentStream = raw)
            val segment = transcript.project(seed).single().contentStream as SharedStream<String>
            val received = Channel<String>(Channel.UNLIMITED)
            val reader = launch(start = CoroutineStart.UNDISPATCHED) {
                segment.collect { received.send(it) }
            }
            raw.tryEmit("newer")
            assertEquals("newer", withTimeout(2_000) { received.receive() })
            assertFalse(reader.isCompleted)

            repeat(2) {
                assertSame(segment, transcript.project(seed.copy(content = "beforeold")).single().contentStream)
            }
            val static = transcript.project(seed.copy(content = "beforeold", contentStream = null)).single()
            assertEquals("old", static.content)
            assertNull(static.contentStream)
            assertEquals(listOf("newer"), segment.replayCache)
            assertTrue(segment.events().isEmpty())
            assertFalse(reader.isCompleted)

            val allowSave = CompletableDeferred<Unit>()
            val saving = launch(start = CoroutineStart.UNDISPATCHED) { allowSave.await() }
            try {
                raw.tryEmit(" last")
                raw.close()
                withTimeout(2_000) { reader.join() }
                assertEquals(" last", received.tryReceive().getOrThrow())
                assertFalse(saving.isCompleted)
                assertEquals(listOf("newer", " last"), segment.replayCache)
            } finally {
                saving.cancel()
            }
        } finally {
            transcript.clear()
            StreamLogger.setEnabled(true)
        }
    }

    @Test fun laggingCollectorsClipRawBoundaryAndReconcileTrailingRollbackAtEof() = runBlocking {
        StreamLogger.setEnabled(false)
        val transcript = SteeredTranscript()
        try {
            val raw = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
            val revisions = MutableSharedStreamImpl<TextStreamEvent>(replay = Int.MAX_VALUE)
            val allowRaw = CompletableDeferred<Unit>()
            val allowEvents = CompletableDeferred<Unit>()
            val source = raw.gatedBy(allowRaw).withEventChannel(revisions.gatedBy(allowEvents))
            transcript.attachSource(source, this)
            val rawPrefix = "🙂sealed-retry"
            val canonicalPrefix = "🙂sealed\n"
            val sealedSavepoint = TextStreamEvent(SAVEPOINT, "sealed retry", 8)
            val oldSavepoint = TextStreamEvent(SAVEPOINT, "crossing", 8)
            revisions.tryEmit(sealedSavepoint)
            revisions.tryEmit(TextStreamEvent(ROLLBACK, sealedSavepoint.id, 8, 6))
            revisions.tryEmit(oldSavepoint)
            transcript.add(canonicalPrefix, 3, 1, rawPrefix.length, 3)
            val seed = ChatMessage(sender = "ai", timestamp = 1, content = canonicalPrefix, contentStream = source)
            val segment = transcript.project(seed).single().contentStream as SharedStream<String>
            raw.tryEmit(rawPrefix + "bad")
            raw.tryEmit("keep")
            raw.tryEmit("tail")
            revisions.tryEmit(TextStreamEvent(ROLLBACK, oldSavepoint.id, 8, rawPrefix.length + 3 - 8))
            revisions.tryEmit(TextStreamEvent(SAVEPOINT, "trailing", rawPrefix.length + 7))
            revisions.tryEmit(TextStreamEvent(ROLLBACK, "trailing", rawPrefix.length + 7, 4))
            raw.close()
            allowRaw.complete(Unit)

            val firstReplay = mutableListOf<String>()
            withTimeout(2_000) { segment.collect { firstReplay += it } }
            val secondReplay = mutableListOf<String>()
            withTimeout(2_000) { segment.collect { secondReplay += it } }
            assertEquals(listOf("bad", "keep", "tail"), firstReplay)
            assertEquals(firstReplay, secondReplay)
            assertEquals(listOf(
                TextStreamEvent(SAVEPOINT, "crossing", 0),
                TextStreamEvent(ROLLBACK, "crossing", 0, 3),
                TextStreamEvent(SAVEPOINT, "trailing", 7),
                TextStreamEvent(ROLLBACK, "trailing", 7, 4),
            ), segment.events())
            assertEquals("keep", applyRevisionEvents(firstReplay.joinToString(""), segment.events()))
            assertFalse(allowEvents.isCompleted)
        } finally {
            transcript.clear()
            StreamLogger.setEnabled(true)
        }
    }

    private fun SharedStream<String>.events() = (this as TextStreamEventCarrier).eventChannel.replayCache

    private fun <T> SharedStream<T>.gatedBy(gate: CompletableDeferred<Unit>): SharedStream<T> {
        val upstream = this
        return object : SharedStream<T> by upstream {
            override suspend fun collect(collector: StreamCollector<T>) {
                gate.await()
                upstream.collect(collector)
            }
        }
    }
}
