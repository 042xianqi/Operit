package com.ai.assistance.operit.ui.features.conversation.workspace.editor.motion

import android.animation.ValueAnimator
import android.os.Looper
import android.os.SystemClock
import android.view.View

/**
 * 主线程维护的纵向边界位移，实际滚动偏移仍由编辑器限制在有效范围。
 * 宿主须将同一位移用于内容绘制、触摸反变换和光标/弹窗锚点，并在离屏时取消。
 */
internal class EditorEdgeBounceController(
    private val host: View,
    maxDisplacementPx: Float,
    private val animationsEnabled: () -> Boolean = { ValueAnimator.areAnimatorsEnabled() },
    private val onDisplacementChanged: (Float) -> Unit,
) {
    private val state = EditorEdgeBounceState(maxDisplacementPx)
    private var disposed = false
    private var framePosted = false
    private var returnStartPx = 0f
    private var returnStartTimeMs = 0L

    @Volatile
    var displacementPx = 0f
        private set

    private val returnFrame: Runnable = object : Runnable {
        override fun run() {
            checkMainThread()
            framePosted = false
            if (disposed) return
            if (!host.isAttachedToWindow || !animationsEnabled()) {
                cancel()
                return
            }
            val progress = (SystemClock.uptimeMillis() - returnStartTimeMs) / RETURN_DURATION_MS.toFloat()
            publish(editorEdgeBounceReturnDisplacement(returnStartPx, progress))
            if (progress < 1f) postReturnFrame()
        }
    }

    /** 新手势先中止旧回弹并归零，命中测试使用归零后的坐标。 */
    fun onTouchDown() = cancel()

    /** 正数表示向文件底部越界，负数表示向顶部越界。 */
    fun pull(unconsumedScrollY: Float) {
        checkMainThread()
        if (disposed) return
        stopReturnFrames()
        if (!animationsEnabled()) {
            state.reset()
            publish(0f)
            return
        }
        publish(state.pull(unconsumedScrollY))
    }

    /** 先消耗反向拖动，避免内容仍悬在边界外时文档已经开始滚动。 */
    fun consumeReverseScroll(scrollY: Float): Float {
        checkMainThread()
        if (disposed) return scrollY
        if (!animationsEnabled()) { cancel(); return scrollY }
        stopReturnFrames()
        val remaining = state.consumeReverseScroll(scrollY)
        publish(state.displacementPx)
        return remaining
    }

    /** 手指释放后归零；关闭系统动画时不保留任何位移。 */
    fun release() {
        checkMainThread()
        if (disposed) return
        stopReturnFrames()
        state.reset()
        if (!animationsEnabled() || displacementPx == 0f || !host.isAttachedToWindow) {
            publish(0f)
            return
        }
        returnStartPx = displacementPx
        returnStartTimeMs = SystemClock.uptimeMillis()
        postReturnFrame()
    }

    /** 用于取消手势、缩放、会话切换、视口重建和离屏。 */
    fun cancel() {
        checkMainThread()
        stopReturnFrames()
        state.reset()
        publish(0f)
    }

    fun dispose() {
        checkMainThread()
        if (disposed) return
        cancel()
        disposed = true
    }

    private fun postReturnFrame() {
        if (framePosted || disposed) return
        framePosted = true
        host.postOnAnimation(returnFrame)
    }

    private fun stopReturnFrames() {
        host.removeCallbacks(returnFrame)
        framePosted = false
    }

    private fun publish(value: Float) {
        if (displacementPx == value) return
        displacementPx = value
        onDisplacementChanged(value)
    }

    private fun checkMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "编辑器回弹必须在主线程更新" }
    }

    private companion object {
        const val RETURN_DURATION_MS = 220L
    }
}