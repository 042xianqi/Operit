package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering.tooltiming

import com.ai.assistance.operit.R
import com.ai.assistance.operit.core.chat.protocol.ChatMarkupRegex
import com.ai.assistance.operit.core.chat.tools.timing.ToolExecutionTiming
import com.ai.assistance.operit.core.chat.tools.timing.ToolCallExecution
import com.ai.assistance.operit.util.markdown.MarkdownNodeStable
import com.ai.assistance.operit.util.markdown.MarkdownProcessorType
import com.ai.assistance.operit.util.toolmarkup.ToolResultMarkup

internal data class ToolCallTiming(
    val nodeIndex: Int,
    val resultSeen: Boolean,
    val clockId: String? = null,
    val startedMs: Long? = null,
    val durationMs: Long? = null,
    val batchEndedMs: Long? = null,
    val batchStopped: Boolean = false,
) {
    // 真实终态先于按调用顺序输出的结果文本到达。
    val complete: Boolean get() = !batchStopped &&
        (durationMs != null || batchEndedMs != null || (clockId == null && resultSeen))
    val completedWithoutExecution: Boolean get() =
        !batchStopped && startedMs == null && durationMs == 0L
    fun ticking(live: Boolean): Boolean = live && clockId == ToolExecutionTiming.clockId &&
        startedMs != null && durationMs == null && batchEndedMs == null && !batchStopped

    fun interval(now: Long, live: Boolean): LongRange? {
        val start = startedMs ?: return null
        val duration = durationMs
        val end = when {
            duration != null -> start + duration
            batchEndedMs != null -> batchEndedMs
            ticking(live) -> now
            else -> return null
        }
        return start..end.coerceAtLeast(start)
    }
}

internal data class ToolTimingSummary(
    val calls: List<ToolCallTiming>,
    val live: Boolean = false,
) {
    val complete: Boolean get() = calls.isNotEmpty() && calls.all { it.complete }
    val stopped: Boolean get() = !complete && calls.any { it.batchStopped }
    fun ticking(): Boolean = calls.any { it.ticking(live) }
    val statusRes: Int get() = toolStatusRes(complete, ticking(), stopped, live && calls.isNotEmpty())

    fun elapsedMillis(now: Long): Long? {
        // 活动组只统计已开始的真实区间；追加尚未执行的调用不能遮蔽已有时间。
        if (!live && calls.any { it.clockId == null }) return null
        val clockGroups = calls.filter { it.clockId != null }.groupBy { it.clockId }
        val known = clockGroups.values.map { group ->
            group.mapNotNull { call ->
                val interval = call.interval(now, live)
                // 历史必须有完整区间，或已确认在执行前就结束；排队快照不算完整。
                if (!live && interval == null && !call.completedWithoutExecution) return null
                interval
            }
        }
        if (known.all { it.isEmpty() }) return null
        // 不同进程或重启后的单调时钟不能直接互相合并。
        return known.sumOf(::elapsedUnion)
    }
}

/** 合并重叠区间，工具并行时不重复累计；模型生成和确认等待不在区间内。 */
internal fun elapsedUnion(intervals: List<LongRange>): Long {
    val sorted = intervals.filter { it.last > it.first }.sortedBy { it.first }
    if (sorted.isEmpty()) return 0L
    var start = sorted.first().first
    var end = sorted.first().last
    var total = 0L
    for (interval in sorted.drop(1)) {
        if (interval.first <= end) end = maxOf(end, interval.last)
        else {
            total += end - start
            start = interval.first
            end = interval.last
        }
    }
    return total + end - start
}

private fun toolStatusRes(complete: Boolean, running: Boolean, stopped: Boolean, editing: Boolean): Int = when {
    complete -> R.string.tool_timing_completed
    running -> R.string.tool_timing_running
    stopped -> R.string.tool_timing_stopped
    editing -> R.string.tool_timing_editing
    else -> R.string.tool_call_block
}
/** 按批次和原始位置关联，支持同名工具、串行、并行及多轮工具调用。 */
internal class ToolTimingIndex private constructor(
    private val calls: Map<Int, ToolCallTiming>,
    private val live: Boolean = false,
) {
    fun toolStatus(index: Int): Int = calls[index]?.let {
        toolStatusRes(it.complete, it.ticking(live), it.batchStopped, live)
    } ?: R.string.tool_call_block
    fun group(start: Int, end: Int): ToolTimingSummary =
        ToolTimingSummary(calls.values.filter { it.nodeIndex in start..end }, live)

    companion object {
        val Empty = ToolTimingIndex(emptyMap())

        fun parse(
            nodes: List<MarkdownNodeStable>,
            records: List<ToolCallExecution> = emptyList(),
            live: Boolean = false,
        ): ToolTimingIndex {
            data class Call(val node: Int, var result: Boolean = false)
            val calls = mutableListOf<Call>()
            for ((index, node) in nodes.withIndex()) {
                if (node.type != MarkdownProcessorType.XML_BLOCK) continue
                val tag = ChatMarkupRegex.normalizeToolLikeTagName(ChatMarkupRegex.extractOpeningTagName(node.content))
                if (tag == "tool") calls += Call(index)
                if (tag == "tool_result" && ToolResultMarkup.isCompleteBlock(node.content)) {
                    // 结果层已经按原始调用顺序发布，同名并行工具仍按位置对应。
                    calls.firstOrNull { !it.result }?.result = true
                }
            }
            val executions = records.associateBy { it.callIndex }
            return ToolTimingIndex(calls.mapIndexed { index, call ->
                val execution = executions[index]
                call.node to ToolCallTiming(
                    nodeIndex = call.node,
                    resultSeen = call.result,
                    clockId = execution?.clockId,
                    startedMs = execution?.startedMs,
                    durationMs = execution?.durationMs,
                    batchEndedMs = execution?.endedMs,
                    batchStopped = execution?.stopped == true,
                )
            }.toMap(), live)
        }
    }
}
