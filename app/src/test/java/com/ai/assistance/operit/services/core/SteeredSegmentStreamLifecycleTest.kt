package com.ai.assistance.operit.services.core

import com.ai.assistance.operit.data.model.ChatMessage
import com.ai.assistance.operit.util.stream.MutableSharedStreamImpl
import com.ai.assistance.operit.util.stream.SharedStream
import com.ai.assistance.operit.util.stream.StreamLogger
import com.ai.assistance.operit.util.stream.TextStreamEvent
import com.ai.assistance.operit.util.stream.TextStreamEventCarrier
import com.ai.assistance.operit.util.stream.TextStreamEventType.ROLLBACK
import com.ai.assistance.operit.util.stream.TextStreamEventType.SAVEPOINT
import com.ai.assistance.operit.util.stream.applyRevisionEvents
import com.ai.assistance.operit.util.stream.withEventChannel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class SteeredSegmentStreamLifecycleTest {
    @Test fun switchingClosesOnlyThePreviousSegmentWhileTheSourceRemainsOpen() = runBlocking {
        StreamLogger.setEnabled(false)
        val transcript = SteeredTranscript()
        try {
            val raw = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
            val revisions = MutableSharedStreamImpl<TextStreamEvent>(replay = Int.MAX_VALUE)
            val source = raw.withEventChannel(revisions)
            transcript.attachSource(source, this)
            val prefix = "sealed"
            assertTrue(raw.tryEmit(prefix))
            transcript.add(prefix, 3, 1, prefix.length, 0)
            val first = transcript.segment(prefix, source)
            val firstReads = Channel<String>(Channel.UNLIMITED)
            val firstReader = launch(start = CoroutineStart.UNDISPATCHED) {
                first.collect { firstReads.send(it) }
            }
            val middle = " middle"
            val savepoint = TextStreamEvent(SAVEPOINT, "previous", prefix.length)
            assertTrue(revisions.tryEmit(savepoint))
            assertTrue(raw.tryEmit(middle))
            assertEquals(middle, withTimeout(2_000) { firstReads.receive() })
            withTimeout(2_000) { while (first.events().isEmpty()) delay(1) }
            assertEquals(listOf(savepoint.copy(contentLength = 0)), first.events())
            assertFalse(firstReader.isCompleted)

            val secondPrefix = prefix + middle
            transcript.add(secondPrefix, 5, 1, secondPrefix.length, 1)
            withTimeout(2_000) { firstReader.join() }
            val second = transcript.segment(secondPrefix, source)
            assertNotSame(first, second)
            assertTrue(second.events().isEmpty())
            val secondReads = Channel<String>(Channel.UNLIMITED)
            val secondReader = launch(start = CoroutineStart.UNDISPATCHED) {
                second.collect { secondReads.send(it) }
            }
            assertTrue(raw.tryEmit("next"))
            assertEquals("next", withTimeout(2_000) { secondReads.receive() })
            assertEquals(listOf(middle), first.replayCache)
            assertEquals(listOf("next"), second.replayCache)
            assertFalse(secondReader.isCompleted)
            assertEquals(1, raw.subscriptionCount)
            assertEquals(1, revisions.subscriptionCount)
        } finally {
            transcript.clear()
            StreamLogger.setEnabled(true)
        }
    }

    @Test fun releaseClosesTheSegmentAndUnsubscribesWithoutClosingTheOpenSource() = runBlocking {
        StreamLogger.setEnabled(false)
        val transcript = SteeredTranscript()
        try {
            val raw = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
            val revisions = MutableSharedStreamImpl<TextStreamEvent>(replay = Int.MAX_VALUE)
            val source = raw.withEventChannel(revisions)
            transcript.attachSource(source, this)
            transcript.add("", 3, 1, 0, 0)
            val segment = transcript.segment("", source)
            val sourceReads = Channel<String>(Channel.UNLIMITED)
            val upstreamReader = launch(start = CoroutineStart.UNDISPATCHED) {
                raw.collect { sourceReads.send(it) }
            }
            val segmentReads = Channel<String>(Channel.UNLIMITED)
            val segmentReader = launch(start = CoroutineStart.UNDISPATCHED) {
                segment.collect { segmentReads.send(it) }
            }
            try {
                withTimeout(2_000) {
                    while (raw.subscriptionCount != 2 || revisions.subscriptionCount != 1) delay(1)
                }
                assertTrue(raw.tryEmit("kept"))
                assertEquals("kept", withTimeout(2_000) { sourceReads.receive() })
                assertEquals("kept", withTimeout(2_000) { segmentReads.receive() })

                transcript.release()
                withTimeout(2_000) {
                    segmentReader.join()
                    while (raw.subscriptionCount != 1 || revisions.subscriptionCount != 0) delay(1)
                }
                assertEquals(3L, transcript.finalTimestamp(1))
                assertTrue(transcript.project(ChatMessage("ai", "late snapshot", timestamp = 1)).isEmpty())
                assertTrue(revisions.tryEmit(TextStreamEvent(SAVEPOINT, "still-open", 4)))
                assertTrue(raw.tryEmit("still-open"))
                assertEquals("still-open", withTimeout(2_000) { sourceReads.receive() })
                assertFalse(upstreamReader.isCompleted)
                assertEquals(listOf("kept"), segment.replayCache)
                assertTrue(segment.events().isEmpty())

                transcript.clear()
                assertEquals(1L, transcript.finalTimestamp(1))
            } finally {
                upstreamReader.cancel()
            }
        } finally {
            transcript.clear()
            StreamLogger.setEnabled(true)
        }
    }

    @Test fun rollbackCanArriveBeforeTheDiscardedText() = runBlocking {
        val segment = SteeredSegmentStream(rawStart = 5)
        segment.apply(TextStreamEvent(SAVEPOINT, "retry", 6))
        segment.apply(TextStreamEvent(ROLLBACK, "retry", 6, " discarded".length))
        val received = StringBuilder()
        val reader = launch(start = CoroutineStart.UNDISPATCHED) {
            segment.stream.collect { received.append(it) }
        }
        segment.append("xA discarded", 4)
        segment.append("replacement", 16)
        segment.close()
        withTimeout(2_000) { reader.join() }
        assertEquals("A discardedreplacement", received.toString())
        assertEquals("Areplacement", applyRevisionEvents(received.toString(), segment.stream.events()))
    }

    @Test fun closingAnEmptySegmentFinishesItsReader() = runBlocking {
        val segment = SteeredSegmentStream(rawStart = 0)
        val received = mutableListOf<String>()
        val reader = launch(start = CoroutineStart.UNDISPATCHED) {
            segment.stream.collect { received += it }
        }
        segment.close()
        segment.close()
        withTimeout(2_000) { reader.join() }
        assertTrue(received.isEmpty())
    }

    private fun SteeredTranscript.segment(prefix: String, source: SharedStream<String>): SharedStream<String> =
        project(ChatMessage("ai", prefix, timestamp = 1, contentStream = source)).single().contentStream as SharedStream<String>

    private fun SharedStream<String>.events() = (this as TextStreamEventCarrier).eventChannel.replayCache
}