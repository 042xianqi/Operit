package com.ai.assistance.operit.services.core

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingSnapshotWriterTest {
    private data class Snapshot(val content: String, val rawChars: Int, val revisions: Int = 0)

    @Test
    fun slowSaveKeepsOnlyLatestCompletePendingSnapshot() = runBlocking {
        withTimeout(5_000) {
            val first = Snapshot("前缀", 2)
            val middle = Snapshot("前缀草稿", 4)
            val latest = Snapshot("前缀修订", 6, revisions = 2)
            val firstStarted = CompletableDeferred<Unit>()
            val allowFirstSave = CompletableDeferred<Unit>()
            val nextSaved = CompletableDeferred<Snapshot>()
            val saved = mutableListOf<Snapshot>()
            val writer = StreamingSnapshotWriter<Snapshot>(this, onFailure = { throw AssertionError(it) }) {
                if (it == first) {
                    firstStarted.complete(Unit)
                    allowFirstSave.await()
                }
                saved += it
                if (it != first) nextSaved.complete(it)
            }

            assertTrue(writer.submit(first))
            firstStarted.await()
            // 首次保存仍挂起，两次提交必须都能立即返回。
            assertTrue(writer.submit(middle))
            assertTrue(writer.submit(latest))
            assertTrue(saved.isEmpty())

            allowFirstSave.complete(Unit)
            assertEquals(latest, nextSaved.await())
            writer.finish()
            assertEquals(listOf(first, latest), saved)
        }
    }

    @Test
    fun finishWaitsForInFlightSaveAndPersistsFinalPendingSnapshot() = runBlocking {
        withTimeout(5_000) {
            val firstStarted = CompletableDeferred<Unit>()
            val allowFirstSave = CompletableDeferred<Unit>()
            val saved = mutableListOf<String>()
            val writer = StreamingSnapshotWriter<String>(this, onFailure = { throw AssertionError(it) }) {
                if (it == "第一版") {
                    firstStarted.complete(Unit)
                    allowFirstSave.await()
                }
                saved += it
            }

            assertTrue(writer.submit("第一版"))
            firstStarted.await()
            assertTrue(writer.submit("最终完整版本"))
            val finishing = launch(start = CoroutineStart.UNDISPATCHED) { writer.finish() }
            assertFalse(finishing.isCompleted)
            assertFalse(writer.submit("关闭后的版本"))

            allowFirstSave.complete(Unit)
            finishing.join()
            assertEquals(listOf("第一版", "最终完整版本"), saved)
        }
    }

    @Test
    fun cancelStopsInFlightSaveDiscardsPendingAndRejectsNewSnapshots() = runBlocking {
        withTimeout(5_000) {
            val firstStarted = CompletableDeferred<Unit>()
            val attempts = mutableListOf<String>()
            val failures = mutableListOf<Throwable>()
            var firstStopped = false
            val writer = StreamingSnapshotWriter<String>(this, onFailure = { failures += it }) {
                attempts += it
                if (it == "保存中") {
                    try {
                        firstStarted.complete(Unit)
                        awaitCancellation()
                    } finally {
                        firstStopped = true
                    }
                }
            }

            assertTrue(writer.submit("保存中"))
            firstStarted.await()
            assertTrue(writer.submit("等待保存"))
            writer.cancelAndJoin()

            assertTrue(firstStopped)
            assertEquals(listOf("保存中"), attempts)
            assertTrue(failures.isEmpty())
            assertFalse(writer.submit("取消后的版本"))
        }
    }

    @Test
    fun cancellingIdleWriterDoesNotReportReceiveCancellationAsFailure() = runBlocking {
        withTimeout(5_000) {
            val scope = CoroutineScope(coroutineContext + Dispatchers.Unconfined)
            val failures = mutableListOf<Throwable>()
            val attempts = mutableListOf<String>()
            val writer = StreamingSnapshotWriter<String>(scope, onFailure = { failures += it }) {
                attempts += it
            }

            // 非受限调度让空闲协程立即进入接收；若先取消队列，它可在任务取消前恢复。
            writer.cancelAndJoin()
            assertTrue(failures.isEmpty())
            assertTrue(attempts.isEmpty())
            assertFalse(writer.submit("取消后的版本"))
        }
    }

    @Test
    fun saveFailureReportsOriginalExceptionOnceAndRejectsNewSnapshots() = runBlocking {
        withTimeout(5_000) {
            val expected = IOException("模拟保存失败")
            val firstStarted = CompletableDeferred<Unit>()
            val allowFailure = CompletableDeferred<Unit>()
            val failureReported = CompletableDeferred<Throwable>()
            val attempts = mutableListOf<String>()
            var reportCount = 0
            val writer = StreamingSnapshotWriter<String>(this, onFailure = {
                reportCount++
                failureReported.complete(it)
            }) {
                attempts += it
                if (it == "即将失败的版本") {
                    firstStarted.complete(Unit)
                    allowFailure.await()
                    throw expected
                }
            }

            assertTrue(writer.submit("即将失败的版本"))
            firstStarted.await()
            assertTrue(writer.submit("不应尝试保存的版本"))
            allowFailure.complete(Unit)

            assertSame(expected, failureReported.await())
            assertFalse(writer.submit("失败后的版本"))
            writer.finish()
            assertEquals(1, reportCount)
            assertEquals(listOf("即将失败的版本"), attempts)
        }
    }

    @Test
    fun parentCancelledBeforeFirstDispatchDiscardsQueuedSnapshotAndRejectsNewOnes() = runBlocking {
        withTimeout(5_000) {
            val parent = Job(coroutineContext.job)
            val scope = CoroutineScope(coroutineContext + parent)
            val attempts = mutableListOf<String>()
            val failures = mutableListOf<Throwable>()
            val writer = StreamingSnapshotWriter<String>(scope, onFailure = { failures += it }) {
                attempts += it
            }

            // runBlocking 的事件循环尚未派发保存协程，先提交再取消父任务。
            assertTrue(writer.submit("尚未派发的版本"))
            parent.cancel()
            assertFalse(writer.submit("取消后的版本"))
            parent.join()
            assertFalse(writer.submit("父任务结束后的版本"))
            writer.finish()
            assertTrue(attempts.isEmpty())
            assertTrue(failures.isEmpty())
        }
    }

    @Test
    fun cancellationThrownByActiveSaveIsReportedOnceAsSaveFailure() = runBlocking {
        withTimeout(5_000) {
            val expected = CancellationException("保存操作主动取消")
            val failures = mutableListOf<Throwable>()
            val writer = StreamingSnapshotWriter<String>(this, onFailure = { failures += it }) {
                throw expected
            }

            assertTrue(writer.submit("保存中的版本"))
            writer.finish()
            assertEquals(1, failures.size)
            assertSame(expected, failures.single())
            assertFalse(writer.submit("失败后的版本"))
        }
    }
}
