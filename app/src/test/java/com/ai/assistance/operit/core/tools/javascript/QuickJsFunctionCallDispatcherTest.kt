package com.ai.assistance.operit.core.tools.javascript

import java.util.concurrent.CompletableFuture
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickJsFunctionCallDispatcherTest {
    private class ManualDispatcher : CoroutineDispatcher() {
        private val pending = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            pending.addLast(block)
        }

        fun drain() {
            while (pending.isNotEmpty()) pending.removeFirst().run()
        }
    }

    @Test
    fun memoryFailureEndsWaitsAndSkipsOldPayloadsBeforeTheNextCall() {
        val executor = ManualDispatcher()
        val unhandled = mutableListOf<Throwable>()
        val scope = CoroutineScope(SupervisorJob() + executor + CoroutineExceptionHandler { _, e -> unhandled += e })
        val dispatcher = QuickJsFunctionCallDispatcher(scope)
        val current = dispatcher.currentGeneration()
        val first = current.resultOrMemoryFailure(CompletableFuture())
        val activeCallbackWaiter = current.resultOrMemoryFailure(CompletableFuture())
        val queued = current.resultOrMemoryFailure(CompletableFuture())
        var invokedOldCall = false
        var invokedNewCall = false
        dispatcher.launchCall(current, { throw AssertionError(it) }) {
            throw OutOfMemoryError("测试 QuickJS 调用分配失败")
        }
        dispatcher.launchCall(current, { throw AssertionError(it) }) {
            invokedOldCall = true
        }
        executor.drain()
        assertTrue(current.isFailed())
        assertSame(QuickJsFunctionMemoryFailure, first.getNow(null))
        assertSame(QuickJsFunctionMemoryFailure, activeCallbackWaiter.getNow(null))
        assertSame(QuickJsFunctionMemoryFailure, queued.getNow(null))
        assertFalse(invokedOldCall)
        assertTrue(unhandled.isEmpty())

        val next = dispatcher.beginExecution()
        assertFalse(next.isFailed())
        dispatcher.launchCall(next, { throw AssertionError(it) }) {
            invokedNewCall = true
        }
        executor.drain()
        assertTrue(invokedNewCall)
        assertSame(next, dispatcher.currentGeneration())
    }

    @Test
    fun memoryFailureDuringOrdinaryErrorDeliveryStillCompletesTheWaiter() {
        val executor = ManualDispatcher()
        val dispatcher = QuickJsFunctionCallDispatcher(CoroutineScope(SupervisorJob() + executor))
        val generation = dispatcher.currentGeneration()
        val result = generation.resultOrMemoryFailure(CompletableFuture())
        dispatcher.launchCall(generation, { throw OutOfMemoryError("测试错误回执分配失败") }) {
            throw IllegalArgumentException("测试脚本错误")
        }
        executor.drain()
        assertTrue(generation.isFailed())
        assertSame(QuickJsFunctionMemoryFailure, result.getNow(null))
    }

    @Test
    fun ordinaryErrorsUseTheExistingFailureCallbackWithoutInvalidatingTheQueue() {
        val executor = ManualDispatcher()
        val dispatcher = QuickJsFunctionCallDispatcher(CoroutineScope(SupervisorJob() + executor))
        val generation = dispatcher.currentGeneration()
        val error = IllegalStateException("测试脚本错误")
        var observedError: Exception? = null
        var invoked = false
        dispatcher.launchCall(generation, { observedError = it }) { throw error }
        dispatcher.launchCall(generation, { throw AssertionError(it) }) { invoked = true }
        executor.drain()
        assertSame(error, observedError)
        assertFalse(generation.isFailed())
        assertSame(generation, dispatcher.currentGeneration())
        assertTrue(invoked)
    }
}
