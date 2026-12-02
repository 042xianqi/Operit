package com.ai.assistance.operit.ui.features.conversation.chat.foundation.stream

import com.ai.assistance.operit.core.chat.protocol.RevisableTextDisplayState
import com.ai.assistance.operit.util.stream.MutableSharedStreamImpl
import com.ai.assistance.operit.util.stream.ReplayStreamCollector
import com.ai.assistance.operit.util.stream.Stream
import com.ai.assistance.operit.util.stream.TextStreamEvent
import com.ai.assistance.operit.util.stream.TextStreamEventCarrier
import com.ai.assistance.operit.util.stream.withRollbackPrefix
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 后台串行投影历史快照和新尾部，避免重订阅时逐项播放已经结束的工具组。 */
internal suspend fun collectRevisableTextStream(
    sourceStream: Stream<String>,
    publish: suspend (Stream<String>) -> Unit,
) {
    val carrier = sourceStream as? TextStreamEventCarrier
    val state = RevisableTextDisplayState()
    val stateMutex = Mutex()
    var currentOutput = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
    publish(currentOutput)

    fun replacement(prefix: String): Stream<String> {
        val previous = currentOutput
        currentOutput = MutableSharedStreamImpl(replay = Int.MAX_VALUE)
        previous.resetReplayCache()
        return currentOutput.withRollbackPrefix(prefix)
    }

    coroutineScope {
        val eventJob = carrier?.let { eventCarrier ->
            launch {
                val occurrences = mutableMapOf<TextStreamEvent, Int>()
                eventCarrier.eventChannel.collect { event ->
                    stateMutex.withLock {
                        val occurrence = (occurrences[event] ?: 0) + 1
                        occurrences[event] = occurrence
                        // 历史恢复可能先对账到同一事件，通道稍后送达时不能再次回滚。
                        state.applyOccurrence(event, occurrence)?.let { publish(replacement(it)) }
                    }
                }
            }
        }
        try {
            sourceStream.collect(object : ReplayStreamCollector<String> {
                override suspend fun emitReplay(values: List<String>) {
                    if (values.isEmpty()) return
                    stateMutex.withLock {
                        state.reconcile(carrier?.eventChannel?.replayCache.orEmpty())
                        values.forEach { state.append(it) }
                        // 恢复期间生产者仍可重试；发布前纳入已经到达的修订。
                        state.reconcile(carrier?.eventChannel?.replayCache.orEmpty())
                        publish(replacement(state.visibleContent()))
                    }
                }

                override suspend fun emit(value: String) {
                    stateMutex.withLock {
                        val visibleChunk = state.append(value)
                        if (visibleChunk.isNotEmpty()) currentOutput.emit(visibleChunk)
                    }
                }
            })
        } finally {
            withContext(NonCancellable) {
                eventJob?.cancelAndJoin()
                stateMutex.withLock {
                    state.reconcile(carrier?.eventChannel?.replayCache.orEmpty())
                        ?.let { publish(replacement(it)) }
                    val tail = state.finish()
                    if (tail.isNotEmpty()) currentOutput.emit(tail)
                    // 静态消息接管前保留已完成的尾部缓存。
                    currentOutput.close()
                }
            }
        }
    }
}
