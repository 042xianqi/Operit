package com.ai.assistance.operit.services.core

import com.ai.assistance.operit.core.chat.protocol.MessageSectionCodec
import com.ai.assistance.operit.data.model.ChatMessage
import com.ai.assistance.operit.data.model.ChatMessageDisplayMode
import com.ai.assistance.operit.data.model.MessageSection
import com.ai.assistance.operit.util.stream.SharedStream
import com.ai.assistance.operit.util.stream.StreamCollector
import com.ai.assistance.operit.util.stream.StreamLogger
import com.ai.assistance.operit.util.stream.TextStreamEvent
import com.ai.assistance.operit.util.stream.TextStreamEventCarrier
import com.ai.assistance.operit.util.stream.TextStreamEventType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** 显示前缀用于静态投影，分段流只使用生产者提供的原始坐标。 */
internal class SteeredTranscript {
    private data class ReplayPosition(val chars: Int, val events: Int)
    private data class LiveSegment(val position: ReplayPosition, val stream: SteeredSegmentStream)

    private data class Boundary(
        val displayPrefix: String,
        val nextTimestamp: Long,
        val assistantTimestamp: Long,
        val toolCallCount: Int,
        val live: LiveSegment?,
    )

    private class SourceCursor {
        var job: Job? = null
        var ended = false
        var rawChars = 0
        var chunks = 0L
        var eventCount = 0
        val savepoints = mutableMapOf<String, Int>()
        val startedNanos = System.nanoTime()
        var lastLogNanos = startedNanos
    }

    // 只保护游标、修订和分段切换，不与解析正文或持久化共享锁。
    private val lock = Any()
    private var cursor: SourceCursor? = null
    // 只保留最新的整轮显示前缀，不为每个封存段重复持有。
    private var boundary: Boundary? = null
    private var released = false

    fun attachSource(source: SharedStream<String>, scope: CoroutineScope) {
        val events = (source as? TextStreamEventCarrier)?.eventChannel
        val state = SourceCursor()
        val job = synchronized(lock) {
            check(cursor == null && boundary == null && !released)
            cursor = state
            scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                coroutineScope {
                    val eventJob = events?.let { channel ->
                        launch {
                            channel.collect(object : StreamCollector<TextStreamEvent> {
                                override suspend fun emit(value: TextStreamEvent) {
                                    ensureActive()
                                    synchronized(lock) {
                                        if (cursor === state && !state.ended) applyEvent(state, value)
                                    }
                                }
                            })
                        }
                    }
                    try {
                        source.collect(object : StreamCollector<String> {
                            override suspend fun emit(value: String) {
                                ensureActive()
                                val progress = synchronized(lock) {
                                    if (cursor !== state || state.ended) return@synchronized null
                                    val offset = state.rawChars
                                    state.rawChars += value.length
                                    state.chunks++
                                    boundary?.live?.stream?.append(value, offset)
                                    waterline(state, eof = false)
                                }
                                progress?.let { StreamLogger.d("SteeredTranscript", it) }
                            }
                        })
                    } catch (error: Exception) {
                        ensureActive()
                        if (error !== source.completionCause) throw error
                    } finally {
                        eventJob?.cancelAndJoin()
                    }
                    ensureActive()
                    // 事件通道可能不关闭；文本结束后，重放补齐尚未收到的事件再发出段 EOF。
                    val history = events?.replayCache.orEmpty()
                    val progress = synchronized(lock) {
                        if (cursor !== state || state.ended) return@synchronized null
                        for (index in state.eventCount until history.size) applyEvent(state, history[index])
                        val finalWaterline = waterline(state, eof = true)
                        finishSource(state)
                        finalWaterline
                    }
                    progress?.let { StreamLogger.d("SteeredTranscript", it) }
                }
            }.also { state.job = it }
        }
        job.invokeOnCompletion {
            synchronized(lock) {
                if (cursor === state) finishSource(state)
            }
        }
        job.start()
    }

    private fun applyEvent(state: SourceCursor, event: TextStreamEvent) {
        val index = state.eventCount++
        when (event.eventType) {
            TextStreamEventType.SAVEPOINT -> state.savepoints[event.id] = event.contentLength
            TextStreamEventType.ROLLBACK -> {
                if (event.id !in state.savepoints) return
                state.savepoints.entries.removeAll { it.value > event.contentLength }
            }
        }
        // 封存前的事件只维护源保存点，不重放到下一段，即使它们现在才被消费。
        val current = boundary?.live ?: return
        if (index >= current.position.events) current.stream.apply(event)
    }

    private fun waterline(state: SourceCursor, eof: Boolean): String? {
        val current = boundary ?: return null
        val live = current.live ?: return null
        val segment = live.stream
        val now = System.nanoTime()
        if (!eof && now - state.lastLogNanos < 5_000_000_000L) return null
        state.lastLogNanos = now
        return "stream.segment.${if (eof) "eof" else "consume"} " +
            "rootTimestamp=${current.assistantTimestamp} boundaryTimestamp=${current.nextTimestamp} " +
            "elapsedMs=${(now - state.startedNanos) / 1_000_000L} chunks=${state.chunks} " +
            "rawStart=${live.position.chars} rawChars=${state.rawChars} segmentChars=${segment.emittedChars} " +
            "sourceEvents=${state.eventCount} segmentEvents=${segment.emittedEvents}"
    }

    private fun finishSource(state: SourceCursor): Job? {
        val job = state.job
        state.job = null
        state.ended = true
        state.savepoints.clear()
        boundary?.live?.stream?.close()
        return job
    }

    fun finalTimestamp(original: Long): Long = synchronized(lock) {
        boundary?.takeIf { it.assistantTimestamp == original }?.nextTimestamp ?: original
    }

    fun closeStream() {
        val job = synchronized(lock) {
            cursor?.let(::finishSource) ?: run {
                boundary?.live?.stream?.close()
                null
            }
        }
        job?.cancel()
    }

    /** 放掉已保存的正文和流，保留行时间；之后到达的旧快照不可再写回。 */
    fun release() = reset(keepTimestamp = true)

    fun clear() = reset(keepTimestamp = false)

    private fun reset(keepTimestamp: Boolean) {
        val job = synchronized(lock) {
            val previous = boundary
            boundary = if (keepTimestamp) previous?.copy(displayPrefix = "", live = null) else null
            released = keepTimestamp && previous != null
            val job = cursor?.job
            cursor = null
            previous?.live?.stream?.close()
            job
        }
        job?.cancel()
    }

    fun add(
        displayPrefix: String,
        nextTimestamp: Long,
        assistantTimestamp: Long,
        replayCharCount: Int,
        revisionEventCount: Int,
    ) = addBoundary(
        displayPrefix, nextTimestamp, assistantTimestamp,
        ReplayPosition(replayCharCount, revisionEventCount),
    )

    /** 静态执行记录没有共享源坐标，分段只保存显示前缀与行时间。 */
    fun addSnapshotBoundary(displayPrefix: String, nextTimestamp: Long, assistantTimestamp: Long) =
        addBoundary(displayPrefix, nextTimestamp, assistantTimestamp, position = null)

    private fun addBoundary(
        displayPrefix: String,
        nextTimestamp: Long,
        assistantTimestamp: Long,
        position: ReplayPosition?,
    ) {
        val (previous, stopped) = synchronized(lock) { boundary to released }
        require(!stopped)
        require(previous == null || (previous.assistantTimestamp == assistantTimestamp &&
            displayPrefix.startsWith(previous.displayPrefix)))
        require(previous == null || (previous.live != null) == (position != null))
        if (position != null) {
            require(position.chars >= (previous?.live?.position?.chars ?: 0))
            require(position.events >= (previous?.live?.position?.events ?: 0))
        }
        val toolCallCount = MessageSectionCodec.parse(displayPrefix).count { it is MessageSection.ToolCall }
        synchronized(lock) {
            check(boundary === previous && !released)
            val live = if (position == null) {
                check(cursor == null) { "静态快照分段不能绑定实时源" }
                null
            } else {
                // 生产者等待切段完成才继续推送；观察器可能落后，不会越过新边界。
                val state = cursor
                check(state == null || (state.rawChars <= position.chars && state.eventCount <= position.events))
                LiveSegment(position, SteeredSegmentStream(position.chars)).also {
                    if (state?.ended == true) it.stream.close()
                }
            }
            boundary = Boundary(displayPrefix, nextTimestamp, assistantTimestamp, toolCallCount, live)
            previous?.live?.stream?.close()
        }
    }

    fun project(input: ChatMessage): List<ChatMessage> {
        val (lastBoundary, wasReleased) = synchronized(lock) { boundary to released }
        val intermediate = input.displayMode == ChatMessageDisplayMode.ASSISTANT_INTERMEDIATE
        if (lastBoundary == null || input.timestamp != lastBoundary.assistantTimestamp) {
            val message = if (intermediate) input.copy(
                content = "", inputTokens = 0, outputTokens = 0, cachedInputTokens = 0,
                waitDurationMs = 0, outputDurationMs = 0, completedAt = 0,
            ).also { it.content = input.content } else input
            val hasTiming = message.toolTimingState != null || message.toolTimingStartIndex != 0
            return listOf(if (lastBoundary == null && message.contentStream == null && hasTiming) {
                message.freezeToolTimings()
            } else message)
        }
        if (wasReleased) return emptyList()
        // 已封存的分段不再投影；转向之前捕获的旧快照也不能覆盖当前分段。
        if (!input.content.startsWith(lastBoundary.displayPrefix)) return emptyList()

        val suffix = input.content.substring(lastBoundary.displayPrefix.length)
        val streaming = input.contentStream != null
        val liveStream = if (streaming) checkNotNull(lastBoundary.live) {
            "静态快照分段不能投影实时消息"
        }.stream.stream else null
        // 只投影源消息已有的快照；实时记录仍存放在整轮共享状态中。
        val savedCalls = input.sections.filterIsInstance<MessageSection.ToolCall>()
        var localCallIndex = 0
        val projectedSections = MessageSectionCodec.parse(suffix).map { section ->
            if (section !is MessageSection.ToolCall) section else {
                val local = localCallIndex++
                val saved = savedCalls.getOrNull(lastBoundary.toolCallCount + local)
                    ?.takeIf { it.raw == section.raw }
                section.copy(execution = saved?.execution?.copy(callIndex = local))
            }
        }
        val projected = input.copy(
            content = suffix, timestamp = lastBoundary.nextTimestamp, sections = projectedSections,
            inputTokens = if (intermediate) 0 else input.inputTokens,
            outputTokens = if (intermediate) 0 else input.outputTokens,
            cachedInputTokens = if (intermediate) 0 else input.cachedInputTokens,
            waitDurationMs = if (intermediate) 0 else input.waitDurationMs,
            outputDurationMs = if (intermediate) 0 else input.outputDurationMs,
            completedAt = if (intermediate) 0 else input.completedAt,
            toolTimingStartIndex = input.toolTimingStartIndex + lastBoundary.toolCallCount,
            contentStream = liveStream,
        )
        return listOf(if (streaming) projected else projected.freezeToolTimings())
    }
}
