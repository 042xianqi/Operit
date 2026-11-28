package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering.tooltiming

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import com.ai.assistance.operit.data.model.ChatMessage
import com.ai.assistance.operit.data.model.MessageSection
import com.ai.assistance.operit.core.chat.tools.timing.ToolCallExecution
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import com.ai.assistance.operit.R
import com.ai.assistance.operit.ui.common.format.formatElapsedDuration
import kotlinx.coroutines.delay

internal val LocalToolTimingIndex = staticCompositionLocalOf { ToolTimingIndex.Empty }

/** 正文流和计时状态分别订阅，工具等待输出时仍能刷新标题。 */
@Composable
internal fun rememberMessageToolExecutions(message: ChatMessage): List<ToolCallExecution> {
    val state = message.toolTimingState
    return if (state != null) {
        val records by state.records.collectAsState()
        remember(records, message.toolTimingStartIndex) { message.localToolTimings(records) }
    } else {
        remember(message.content, message.sections) {
            message.resolvedSections().filterIsInstance<MessageSection.ToolCall>().mapNotNull { it.execution }
        }
    }
}

/** 只在工具执行区间内刷新；正文暂停或按静态分段呈现不影响计时。 */
@Composable
internal fun rememberToolElapsedMillis(summary: ToolTimingSummary): Long? {
    val ticking = summary.ticking()
    val now by produceState(SystemClock.elapsedRealtime(), summary, ticking) {
        value = SystemClock.elapsedRealtime()
        while (ticking) {
            // 亚秒阶段以较短间隔刷新，让毫秒显示在工具尚未返回时也能推进。
            val elapsed = summary.elapsedMillis(value)
            delay(if (elapsed != null && elapsed < 1_000L) 100L else 1_000L)
            value = SystemClock.elapsedRealtime()
        }
    }
    return summary.elapsedMillis(now)
}

/** 一条过程标题累计所有调用；单项工具行把空间留给名称和参数。 */
@Composable
internal fun toolTimingTitle(
    summary: ToolTimingSummary,
    thoughtCount: Int = 0,
    searchCount: Int = 0,
    toolCount: Int = summary.calls.size,
): String {
    val searches = if (searchCount > 0) stringResource(R.string.tool_timing_searches, searchCount) else null
    if (toolCount == 0) {
        // 搜索没有应用侧工具执行事件，独立显示计数，不推断其执行状态。
        val thoughts = if (thoughtCount > 0) stringResource(R.string.tool_timing_thoughts, thoughtCount) else null
        return if (thoughts == null && searches == null) stringResource(R.string.tool_result_block)
        else listOfNotNull(thoughts, searches).joinToString(" · ")
    }

    val millis = rememberToolElapsedMillis(summary)
    val status = stringResource(when {
        summary.ticking() -> R.string.tool_timing_running
        summary.editing -> R.string.tool_timing_editing
        summary.waiting -> R.string.tool_timing_waiting
        summary.stopped -> R.string.tool_timing_stopped
        summary.complete -> R.string.tool_timing_completed
        else -> R.string.tool_call_block
    })
    val title = if (thoughtCount > 0) {
        stringResource(R.string.tool_timing_combined, status, thoughtCount, toolCount)
    } else {
        stringResource(R.string.tool_timing_simple, status, toolCount)
    }
    return listOfNotNull(millis?.let(::formatElapsedDuration), title, searches).joinToString(" · ")
}
