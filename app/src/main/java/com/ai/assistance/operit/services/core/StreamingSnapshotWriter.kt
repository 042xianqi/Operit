package com.ai.assistance.operit.services.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** 保存完整快照而非文本增量，慢写入只合并待保存版本，不能阻塞正文收集。 */
internal class StreamingSnapshotWriter<T>(
    scope: CoroutineScope,
    private val onFailure: (Throwable) -> Unit,
    persist: suspend (T) -> Unit,
) {
    private val snapshots = Channel<T>(Channel.CONFLATED)
    private val job = scope.launch {
        try {
            for (snapshot in snapshots) persist(snapshot)
        } catch (error: Throwable) {
            snapshots.cancel()
            // 主收集负责向请求边界传递保存错误，自身停机产生的取消不再重复报告。
            if (error !is CancellationException || currentCoroutineContext().isActive) onFailure(error)
        }
    }

    init {
        // 父任务在协程开始前取消时也必须关闭队列，不能接受无人保存的快照。
        job.invokeOnCompletion { snapshots.cancel() }
    }

    /** 关闭之后不再接受快照，终态由请求的定稿路径负责。 */
    fun submit(snapshot: T): Boolean = job.isActive && snapshots.trySend(snapshot).isSuccess

    suspend fun finish() {
        snapshots.close()
        job.join()
    }

    suspend fun cancelAndJoin() {
        // 先取消任务，空闲 receive 因关队列恢复时才不会把主动停机误报成保存失败。
        job.cancelAndJoin()
        snapshots.cancel()
    }
}
