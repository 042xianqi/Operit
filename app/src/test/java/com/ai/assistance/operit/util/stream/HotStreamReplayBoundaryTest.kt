package com.ai.assistance.operit.util.stream

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class HotStreamReplayBoundaryTest {
    @Test
    fun textAcceptedDuringReplayIsDeliveredOnceAfterTheSnapshot() = runBlocking {
        withTimeout(5_000) {
            val source = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
            source.emit("旧工具")
            source.emit("历史正文")
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val snapshots = mutableListOf<List<String>>()
            val tail = mutableListOf<String>()
            val reader = launch(start = CoroutineStart.UNDISPATCHED) {
                source.collect(object : ReplayStreamCollector<String> {
                    override suspend fun emitReplay(values: List<String>) {
                        snapshots += values
                        entered.complete(Unit)
                        release.await()
                    }
                    override suspend fun emit(value: String) { tail += value }
                })
            }
            entered.await()
            source.emit("恢复期间的新工具")
            source.emit("恢复期间的新正文")
            source.close()
            release.complete(Unit)
            reader.join()

            assertEquals(listOf(listOf("旧工具", "历史正文")), snapshots)
            assertEquals(listOf("恢复期间的新工具", "恢复期间的新正文"), tail)
            val ordinary = mutableListOf<String>()
            source.collect { ordinary += it }
            assertEquals(snapshots.single() + tail, ordinary)
            assertEquals(0, source.subscriptionCount)
        }
    }

    @Test
    fun resettingReplayDoesNotChangeTheSnapshotOrLoseQueuedText() = runBlocking {
        withTimeout(5_000) {
            val source = MutableSharedStreamImpl<Int>(replay = 2)
            repeat(4) { source.emit(it) }
            val received = mutableListOf<Int>()
            source.collect(object : ReplayStreamCollector<Int> {
                override suspend fun emitReplay(values: List<Int>) {
                    source.resetReplayCache()
                    source.emit(4)
                    source.close()
                    received += values
                }
                override suspend fun emit(value: Int) { received += value }
            })
            assertEquals(listOf(2, 3, 4), received)
            assertEquals(listOf(4), source.replayCache)
        }
    }

    @Test
    fun aClosedStreamDeliversItsSnapshotBeforeItsFailure() = runBlocking {
        val source = MutableSharedStreamImpl<String>(replay = Int.MAX_VALUE)
        val expected = IOException("上游失败")
        source.emit("关闭前的历史")
        source.close(expected)
        val order = mutableListOf<String>()
        var observed: Throwable? = null
        try {
            source.collect(object : ReplayStreamCollector<String> {
                override suspend fun emitReplay(values: List<String>) { order += values }
                override suspend fun emit(value: String) { error("缓存不能重复按单项发出") }
            })
        } catch (failure: IOException) {
            observed = failure
        }
        assertEquals(listOf("关闭前的历史"), order)
        assertSame(expected, observed)
        assertEquals(0, source.subscriptionCount)
    }

    @Test
    fun cancellingSnapshotRestorationReleasesOnlyItsOwnSubscription() = runBlocking {
        withTimeout(5_000) {
            val source = MutableSharedStreamImpl<Int>(replay = Int.MAX_VALUE)
            source.emit(1)
            val entered = CompletableDeferred<Unit>()
            val neverRelease = CompletableDeferred<Unit>()
            val restoring = launch(start = CoroutineStart.UNDISPATCHED) {
                source.collect(object : ReplayStreamCollector<Int> {
                    override suspend fun emitReplay(values: List<Int>) {
                        entered.complete(Unit)
                        neverRelease.await()
                    }
                    override suspend fun emit(value: Int) = Unit
                })
            }
            entered.await()
            val received = mutableListOf<Int>()
            val ordinary = launch(start = CoroutineStart.UNDISPATCHED) {
                source.collect { received += it }
            }
            restoring.cancelAndJoin()
            assertEquals(1, source.subscriptionCount)
            source.emit(2)
            source.close()
            ordinary.join()
            assertEquals(listOf(1, 2), received)
            assertEquals(0, source.subscriptionCount)
        }
    }
}
