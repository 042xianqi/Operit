package com.ai.assistance.operit.util.logging

import com.ai.assistance.operit.core.diagnostics.ThrowableTextFormatter
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** 队列只持有限长后的文本，不保留原始异常及其引用的对象。 */
internal data class FileLogRecord(
    val priority: Int,
    val tag: String,
    val message: String,
    val throwableText: String?,
    val generation: Long,
)

internal class FileLogWriter(
    private val executor: ThreadPoolExecutor = createExecutor(),
    private val append: (FileLogRecord) -> Unit,
) {
    private val admissionLock = Any()

    @Volatile
    var stoppedAfterOom: Boolean = false
        private set

    fun write(priority: Int, tag: String, message: String, throwable: Throwable?, generation: Long) {
        try {
            // 队列已满时连格式化也跳过；并发提交的最终上限仍由有界队列保证。
            if (stoppedAfterOom || executor.queue.remainingCapacity() == 0) return
            val record = FileLogRecord(
                priority = priority,
                tag = ThrowableTextFormatter.truncateText(tag, MAX_TAG_CHARS),
                message = ThrowableTextFormatter.truncateText(message, MAX_MESSAGE_CHARS),
                throwableText = throwable?.let { ThrowableTextFormatter.formatForFileLog(it, MAX_THROWABLE_CHARS) },
                generation = generation,
            )
            synchronized(admissionLock) {
                if (stoppedAfterOom) return
                executor.execute {
                    if (!stoppedAfterOom) {
                        try {
                            // 包含时间格式化、主文件和插件镜像文件的整个写入过程。
                            append(record)
                        } catch (_: OutOfMemoryError) {
                            stopAfterOom()
                        }
                    }
                }
            }
        } catch (_: OutOfMemoryError) {
            // 文本准备、任务创建或线程启动也可能先于实际写盘耗尽内存。
            stopAfterOom()
        } catch (_: RejectedExecutionException) {
            // 执行器停止后不把磁盘写入转移到调用线程。
        }
    }

    fun stopAfterOom() {
        synchronized(admissionLock) {
            // 只改状态并释放队列引用；此处不格式化错误、不递归记录日志。
            stoppedAfterOom = true
            executor.queue.clear()
        }
    }

    fun discardPending() {
        synchronized(admissionLock) {
            executor.queue.clear()
        }
    }

    companion object {
        const val MAX_TAG_CHARS = 512
        const val MAX_MESSAGE_CHARS = 12_000
        const val MAX_THROWABLE_CHARS = 24_000
        const val MAX_PENDING_RECORDS = 64

        fun createExecutor(
            capacity: Int = MAX_PENDING_RECORDS,
            threadFactory: ThreadFactory = ThreadFactory { runnable ->
                Thread(runnable, "OperitAppLogger").apply { isDaemon = true }
            },
        ): ThreadPoolExecutor = ThreadPoolExecutor(
            1,
            1,
            0L,
            TimeUnit.MILLISECONDS,
            ArrayBlockingQueue(capacity),
            threadFactory,
            // 保留已接收记录的顺序，队列饱和时丢弃新记录，不阻塞业务线程。
            ThreadPoolExecutor.DiscardPolicy(),
        )
    }
}
