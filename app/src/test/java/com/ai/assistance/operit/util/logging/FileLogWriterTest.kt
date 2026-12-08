package com.ai.assistance.operit.util.logging

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileLogWriterTest {
    private val executors = mutableListOf<ThreadPoolExecutor>()
    private val escaped = AtomicReference<Throwable?>()

    @After
    fun tearDown() {
        executors.forEach { it.shutdownNow() }
        executors.forEach { assertTrue(it.awaitTermination(5, TimeUnit.SECONDS)) }
    }

    private fun executor(capacity: Int = FileLogWriter.MAX_PENDING_RECORDS): ThreadPoolExecutor {
        return FileLogWriter.createExecutor(capacity, ThreadFactory { runnable ->
            Thread(runnable, "test-file-logger").apply {
                isDaemon = true
                uncaughtExceptionHandler = Thread.UncaughtExceptionHandler { _, error -> escaped.set(error) }
            }
        }).also { executors.add(it) }
    }

    private fun finish(executor: ThreadPoolExecutor) {
        executor.shutdown()
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS))
        assertNull(escaped.get())
    }

    private fun block(executor: ThreadPoolExecutor): CountDownLatch {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        executor.execute {
            entered.countDown()
            assertTrue(release.await(5, TimeUnit.SECONDS))
        }
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        return release
    }

    @Test
    fun normalRecordKeepsMetadataAndExceptionText() {
        val executor = executor()
        val records = CopyOnWriteArrayList<FileLogRecord>()
        val writer = FileLogWriter(executor, records::add)
        writer.write(5, "ToolPkg", "记录正文", IllegalStateException("异常内容"), 7L)
        finish(executor)

        val record = records.single()
        assertEquals(5, record.priority)
        assertEquals("ToolPkg", record.tag)
        assertEquals("记录正文", record.message)
        assertEquals(7L, record.generation)
        assertTrue(record.throwableText!!.contains("IllegalStateException: 异常内容"))
        assertFalse(writer.stoppedAfterOom)
    }

    @Test
    fun queuedRecordContainsOnlyBoundedText() {
        val executor = executor()
        val release = block(executor)
        val records = CopyOnWriteArrayList<FileLogRecord>()
        val writer = FileLogWriter(executor, records::add)
        val failure = IllegalStateException("错".repeat(40_000))
        try {
            writer.write(6, "签".repeat(2_000), "文".repeat(100_000), failure, 2L)
        } finally {
            release.countDown()
        }
        finish(executor)

        val record = records.single()
        assertEquals(FileLogWriter.MAX_TAG_CHARS, record.tag.length)
        assertEquals(FileLogWriter.MAX_MESSAGE_CHARS, record.message.length)
        assertTrue(record.throwableText!!.length <= FileLogWriter.MAX_THROWABLE_CHARS)
        assertTrue(record.message.endsWith("[truncated]"))
    }

    @Test
    fun exceptionTextIsCapturedBeforeItWaitsInTheQueue() {
        val executor = executor()
        val release = block(executor)
        val records = CopyOnWriteArrayList<FileLogRecord>()
        val writer = FileLogWriter(executor, records::add)
        val failure = IllegalStateException("短异常")
        try {
            writer.write(6, "test", "记录", failure, 0L)
            failure.stackTrace = arrayOf(StackTraceElement("ChangedAfterSubmit", "method", "file", 1))
        } finally {
            release.countDown()
        }
        finish(executor)
        assertFalse(records.single().throwableText!!.contains("ChangedAfterSubmit"))
    }

    @Test
    fun preparationInFlightCannotEnqueueAfterOomStop() {
        val executor = executor()
        val records = CopyOnWriteArrayList<FileLogRecord>()
        val writer = FileLogWriter(executor, records::add)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val failure = object : Throwable() {
            override val message: String
                get() {
                    entered.countDown()
                    assertTrue(release.await(5, TimeUnit.SECONDS))
                    return "格式化完成"
                }
        }
        val producer = Thread { writer.write(6, "test", "并发提交", failure, 0L) }
        producer.start()
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            writer.stopAfterOom()
        } finally {
            release.countDown()
            producer.join(5_000)
        }
        assertFalse(producer.isAlive)
        finish(executor)
        assertTrue(writer.stoppedAfterOom)
        assertTrue(records.isEmpty())
    }

    @Test
    fun defaultQueueDropsExcessWithoutFormattingOrCallerWrites() {
        val executor = executor()
        val release = block(executor)
        val records = CopyOnWriteArrayList<FileLogRecord>()
        val writer = FileLogWriter(executor, records::add)
        val inspected = AtomicInteger()
        val failure = object : Throwable() {
            override val message: String
                get() { inspected.incrementAndGet(); return "队列满后不应格式化" }
        }
        try {
            repeat(FileLogWriter.MAX_PENDING_RECORDS) {
                writer.write(3, "test", "记录 $it", null, 0L)
            }
            repeat(100) { writer.write(6, "test", "过载", failure, 0L) }
            assertEquals(FileLogWriter.MAX_PENDING_RECORDS, executor.queue.size)
            assertEquals(0, inspected.get())
            assertTrue(records.isEmpty())
        } finally {
            release.countDown()
        }
        finish(executor)
        assertEquals((0 until FileLogWriter.MAX_PENDING_RECORDS).map { "记录 $it" }, records.map { it.message })
        assertFalse(writer.stoppedAfterOom)
    }

    @Test
    fun formattingOomDiscardsBacklogAndRejectsLaterRecords() {
        val executor = executor(2)
        val release = block(executor)
        val records = CopyOnWriteArrayList<FileLogRecord>()
        val writer = FileLogWriter(executor, records::add)
        val error = OutOfMemoryError("注入格式化失败")
        val inspections = AtomicInteger()
        val failure = object : Throwable() {
            override val message: String
                get() {
                    if (inspections.incrementAndGet() == 1) throw error
                    return "不应继续尝试替代格式化"
                }
        }
        try {
            writer.write(3, "test", "等待写入", null, 0L)
            writer.write(6, "test", "格式化失败", failure, 0L)
            assertTrue(writer.stoppedAfterOom)
            assertEquals(1, inspections.get())
            assertTrue(executor.queue.isEmpty())
            writer.discardPending()
            writer.write(3, "test", "停止后不应写入", null, 1L)
            assertTrue(executor.queue.isEmpty())
        } finally {
            release.countDown()
        }
        finish(executor)
        assertTrue(records.isEmpty())
    }

    @Test
    fun writeOomStopsWorkerAndReleasesPendingRecords() {
        assertWriteOomStopsAtStage(failAfterPrimaryWrite = false)
    }

    @Test
    fun mirrorOomAfterPrimaryWriteAlsoStopsWorker() {
        assertWriteOomStopsAtStage(failAfterPrimaryWrite = true)
    }

    private fun assertWriteOomStopsAtStage(failAfterPrimaryWrite: Boolean) {
        val executor = executor()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val primaryWrites = AtomicInteger()
        val calls = AtomicInteger()
        val writer = FileLogWriter(executor) {
            calls.incrementAndGet()
            entered.countDown()
            assertTrue(release.await(5, TimeUnit.SECONDS))
            if (failAfterPrimaryWrite) primaryWrites.incrementAndGet()
            throw OutOfMemoryError("注入写入失败")
        }
        writer.write(3, "ToolPkg", "第一条", null, 0L)
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        try {
            repeat(8) { writer.write(3, "ToolPkg", "等待 $it", null, 0L) }
            assertEquals(8, executor.queue.size)
        } finally {
            release.countDown()
        }
        finish(executor)
        assertTrue(writer.stoppedAfterOom)
        assertTrue(executor.queue.isEmpty())
        assertEquals(1, calls.get())
        assertEquals(if (failAfterPrimaryWrite) 1 else 0, primaryWrites.get())
        writer.write(3, "test", "停止后不应提交", null, 1L)
        assertEquals(1, calls.get())
    }

    @Test
    fun threadCreationOomDoesNotEscapeTheCaller() {
        val executor = FileLogWriter.createExecutor(threadFactory = ThreadFactory {
            throw OutOfMemoryError("注入线程创建失败")
        }).also { executors.add(it) }
        val calls = AtomicInteger()
        val writer = FileLogWriter(executor) { calls.incrementAndGet() }
        writer.write(3, "test", "无法提交", null, 0L)
        assertTrue(writer.stoppedAfterOom)
        assertTrue(executor.queue.isEmpty())
        assertEquals(0, calls.get())
    }

    @Test
    fun discardingPendingRecordsAllowsNewGenerationWithoutOom() {
        val executor = executor(2)
        val release = block(executor)
        val records = CopyOnWriteArrayList<FileLogRecord>()
        val writer = FileLogWriter(executor, records::add)
        try {
            writer.write(3, "test", "旧记录", null, 0L)
            writer.discardPending()
            writer.write(3, "test", "新记录", null, 1L)
        } finally {
            release.countDown()
        }
        finish(executor)
        assertEquals("新记录", records.single().message)
        assertEquals(1L, records.single().generation)
        assertFalse(writer.stoppedAfterOom)
    }
}
