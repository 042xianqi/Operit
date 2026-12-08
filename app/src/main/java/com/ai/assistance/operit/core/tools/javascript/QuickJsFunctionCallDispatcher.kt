package com.ai.assistance.operit.core.tools.javascript

import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal object QuickJsFunctionMemoryFailure {
    const val MESSAGE = "QuickJS call failed: Java heap memory exhausted"
    const val PAYLOAD = "{\"success\":false,\"message\":\"$MESSAGE\"}"
}

/** 在调用开始时登记等待，堆耗尽时用一个已准备好的信号结束同一批会话。 */
internal class QuickJsFunctionCallDispatcher(private val scope: CoroutineScope) {
    internal class Generation {
        private val memoryFailure = CompletableFuture<Any?>()
        private val failureValue = QuickJsFunctionMemoryFailure

        fun isFailed(): Boolean = memoryFailure.isDone

        fun resultOrMemoryFailure(result: CompletableFuture<Any?>): CompletableFuture<Any?> =
            CompletableFuture.anyOf(result, memoryFailure)

        fun failForMemoryPressure() {
            memoryFailure.complete(failureValue)
        }
    }

    private val generation = AtomicReference(Generation())

    fun currentGeneration(): Generation = generation.get()

    fun beginExecution(): Generation {
        while (true) {
            val previous = currentGeneration()
            if (!previous.isFailed()) return previous
            val next = Generation()
            if (generation.compareAndSet(previous, next)) return next
        }
    }

    fun launchCall(
        generation: Generation,
        onError: (Exception) -> Unit,
        invoke: () -> Unit,
    ): Job? {
        if (generation.isFailed()) return null
        return try {
            scope.launch {
                if (generation.isFailed()) return@launch
                try {
                    try {
                        invoke()
                    } catch (error: Exception) {
                        onError(error)
                    }
                } catch (_: OutOfMemoryError) {
                    generation.failForMemoryPressure()
                }
            }
        } catch (_: OutOfMemoryError) {
            generation.failForMemoryPressure()
            null
        }
    }
}
