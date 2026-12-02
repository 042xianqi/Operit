package com.ai.assistance.operit.util.stream

import kotlinx.coroutines.CoroutineScope

/** 流式修订使用生产者记录的原始输出坐标，不能从消费者当前正文长度推算。 */
data class TextStreamEvent(
    val eventType: TextStreamEventType,
    val id: String,
    val contentLength: Int,
    val discardedLength: Int = 0
)

fun TextStreamEvent.shiftedBy(offset: Int): TextStreamEvent {
    if (offset == 0) return this
    return copy(contentLength = contentLength + offset)
}

enum class TextStreamEventType {
    SAVEPOINT,
    ROLLBACK
}

interface TextStreamEventCarrier {
    val eventChannel: SharedStream<TextStreamEvent>
}

/** 为回滚或重订阅恢复标记已经投影完成的可见前缀。 */
internal interface StreamRollbackPrefix {
    val rollbackPrefix: String
}

interface RevisableTextStream : Stream<String>, TextStreamEventCarrier

interface RevisableSharedTextStream : SharedStream<String>, RevisableTextStream

interface RevisableCharStream : Stream<Char>, TextStreamEventCarrier

private class DelegatingRevisableTextStream(
    private val upstream: Stream<String>,
    override val eventChannel: SharedStream<TextStreamEvent>
) : RevisableTextStream {
    override val isLocked: Boolean
        get() = upstream.isLocked

    override val bufferedCount: Int
        get() = upstream.bufferedCount

    override suspend fun lock() {
        upstream.lock()
    }

    override suspend fun unlock() {
        upstream.unlock()
    }

    override fun clearBuffer() {
        upstream.clearBuffer()
    }

    override suspend fun collect(collector: StreamCollector<String>) {
        upstream.collect(collector)
    }
}

private class DelegatingRevisableSharedTextStream(
    private val upstream: SharedStream<String>,
    override val eventChannel: SharedStream<TextStreamEvent>
) : RevisableSharedTextStream {
    override val isLocked: Boolean
        get() = upstream.isLocked

    override val bufferedCount: Int
        get() = upstream.bufferedCount

    override val subscriptionCount: Int
        get() = upstream.subscriptionCount

    override val replayCache: List<String>
        get() = upstream.replayCache

    override val completionCause: Throwable?
        get() = upstream.completionCause

    override suspend fun lock() {
        upstream.lock()
    }

    override suspend fun unlock() {
        upstream.unlock()
    }

    override fun clearBuffer() {
        upstream.clearBuffer()
    }

    override suspend fun collect(collector: StreamCollector<String>) {
        upstream.collect(collector)
    }
}

private class DelegatingRevisableCharStream(
    private val upstream: Stream<Char>,
    override val eventChannel: SharedStream<TextStreamEvent>
) : RevisableCharStream {
    override val isLocked: Boolean
        get() = upstream.isLocked

    override val bufferedCount: Int
        get() = upstream.bufferedCount

    override suspend fun lock() {
        upstream.lock()
    }

    override suspend fun unlock() {
        upstream.unlock()
    }

    override fun clearBuffer() {
        upstream.clearBuffer()
    }

    override suspend fun collect(collector: StreamCollector<Char>) {
        upstream.collect(collector)
    }
}

private class DelegatingRollbackPrefixStream<T>(
    private val upstream: Stream<T>,
    override val rollbackPrefix: String,
) : Stream<T> by upstream, StreamRollbackPrefix

fun Stream<String>.withEventChannel(eventChannel: SharedStream<TextStreamEvent>): Stream<String> {
    if (this is RevisableTextStream && this.eventChannel === eventChannel) {
        return this
    }
    return DelegatingRevisableTextStream(this, eventChannel)
}

fun SharedStream<String>.withEventChannel(
    eventChannel: SharedStream<TextStreamEvent>
): SharedStream<String> {
    if (this is RevisableSharedTextStream && this.eventChannel === eventChannel) {
        return this
    }
    return DelegatingRevisableSharedTextStream(this, eventChannel)
}

fun Stream<Char>.withTextEventChannel(eventChannel: SharedStream<TextStreamEvent>): Stream<Char> {
    if (this is RevisableCharStream && this.eventChannel === eventChannel) {
        return this
    }
    return DelegatingRevisableCharStream(this, eventChannel)
}

/** 可见前缀只标记恢复位置，包装后保留字符流或文本块流的元素类型。 */
internal fun <T> Stream<T>.withRollbackPrefix(rollbackPrefix: String): Stream<T> {
    if (this is StreamRollbackPrefix && this.rollbackPrefix == rollbackPrefix) {
        return this
    }
    return DelegatingRollbackPrefixStream(this, rollbackPrefix)
}

fun Stream<String>.shareRevisable(
    scope: CoroutineScope,
    replay: Int = 0,
    started: StreamStart = StreamStart.EAGERLY,
    onComplete: suspend () -> Unit = {},
    propagateCompletionCause: Boolean = true,
): SharedStream<String> {
    val sharedTextStream = share(
        scope = scope,
        replay = replay,
        started = started,
        onComplete = onComplete,
        propagateCompletionCause = propagateCompletionCause,
    )
    val carrier = this as? TextStreamEventCarrier ?: return sharedTextStream
    return sharedTextStream.withEventChannel(carrier.eventChannel)
}
