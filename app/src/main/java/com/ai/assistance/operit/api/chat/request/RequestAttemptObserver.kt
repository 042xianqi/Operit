package com.ai.assistance.operit.api.chat.request

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext

/** 在提供商内部重试与统计器之间传递真实尝试，不改变公开服务接口。 */
internal class RequestAttemptObserver(
    val onStarted: (Int) -> Unit,
    val onFailed: suspend (Int, Throwable) -> Unit,
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<RequestAttemptObserver>
}

internal suspend fun reportRequestAttemptStarted(attempt: Int) {
    currentCoroutineContext()[RequestAttemptObserver]?.onStarted?.invoke(attempt)
}

internal suspend fun reportRequestAttemptFailed(attempt: Int, error: Throwable) {
    currentCoroutineContext()[RequestAttemptObserver]?.onFailed?.invoke(attempt, error)
}
