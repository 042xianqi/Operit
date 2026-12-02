package com.ai.assistance.operit.ui.features.conversation.workspace.editor.motion

import kotlin.math.abs

/** 越界滚动量与内容位移方向相反，阻力随拖动距离增加。 */
internal class EditorEdgeBounceState(private val maxDisplacementPx: Float) {
    init { require(maxDisplacementPx.isFinite() && maxDisplacementPx > 0f) }

    private var pullPx = 0f
    var displacementPx = 0f
        private set

    fun pull(unconsumedScrollY: Float): Float {
        require(unconsumedScrollY.isFinite())
        pullPx = (pullPx - unconsumedScrollY).coerceIn(-maxDisplacementPx * 8f, maxDisplacementPx * 8f)
        displacementPx = maxDisplacementPx * (pullPx / (maxDisplacementPx + abs(pullPx)))
        return displacementPx
    }

    /** 反向拖动先收回弹性位移，返回仍可用于真实滚动的剩余手势量。 */
    fun consumeReverseScroll(scrollY: Float): Float {
        require(scrollY.isFinite())
        if (!((pullPx > 0f && scrollY > 0f) || (pullPx < 0f && scrollY < 0f))) return scrollY
        val consumed = if (scrollY > 0f) minOf(scrollY, pullPx) else maxOf(scrollY, pullPx)
        pullPx -= consumed
        displacementPx = maxDisplacementPx * (pullPx / (maxDisplacementPx + abs(pullPx)))
        return scrollY - consumed
    }

    fun reset() {
        pullPx = 0f
        displacementPx = 0f
    }
}

/** 固定时长的缓出归零曲线，不在绘制线程推进动画。 */
internal fun editorEdgeBounceReturnDisplacement(startPx: Float, progress: Float): Float {
    val remaining = 1f - progress.coerceIn(0f, 1f)
    return startPx * remaining * remaining * remaining
}
