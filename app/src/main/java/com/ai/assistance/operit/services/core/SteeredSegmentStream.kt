package com.ai.assistance.operit.services.core

import com.ai.assistance.operit.util.stream.MutableSharedStreamImpl
import com.ai.assistance.operit.util.stream.TextStreamEvent
import com.ai.assistance.operit.util.stream.TextStreamEventType
import com.ai.assistance.operit.util.stream.withEventChannel

/** 当前分段只重放自己的原始文本和局部修订，由转向记录串行写入。 */
internal class SteeredSegmentStream(private val rawStart: Int) {
    private val text = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
    private val events = MutableSharedStreamImpl<TextStreamEvent>(replay = Int.MAX_VALUE)
    val stream = text.withEventChannel(events)
    private val localSavepoints = mutableMapOf<String, Int>()
    private var closed = false
    var emittedChars = 0
        private set
    var emittedEvents = 0
        private set

    fun append(chunk: String, rawOffset: Int) {
        if (closed) return
        val skip = (rawStart - rawOffset).coerceAtLeast(0)
        if (skip >= chunk.length) return
        val suffix = if (skip == 0) chunk else chunk.substring(skip)
        text.tryEmit(suffix)
        emittedChars += suffix.length
    }

    fun apply(event: TextStreamEvent) {
        if (closed) return
        val localStart = (event.contentLength - rawStart).coerceAtLeast(0)
        when (event.eventType) {
            TextStreamEventType.SAVEPOINT -> savepoint(event.id, localStart)
            TextStreamEventType.ROLLBACK -> {
                val rawEnd = event.contentLength + event.discardedLength
                if (event.contentLength < rawStart && rawEnd <= rawStart) return
                // 封存前的保存点不会转发；后来的回滚若引用它，只在当前段补所需的局部锚点。
                if (event.id !in localSavepoints) savepoint(event.id, localStart)
                val clippedLength = rawEnd - maxOf(event.contentLength, rawStart)
                emit(event.copy(contentLength = localStart, discardedLength = clippedLength))
                localSavepoints.entries.removeAll { it.value > localStart }
            }
        }
    }

    private fun savepoint(id: String, offset: Int) {
        localSavepoints[id] = offset
        emit(TextStreamEvent(TextStreamEventType.SAVEPOINT, id, offset))
    }

    private fun emit(event: TextStreamEvent) {
        events.tryEmit(event)
        emittedEvents++
    }

    fun close() {
        if (closed) return
        closed = true
        localSavepoints.clear()
        events.close()
        text.close()
    }
}
