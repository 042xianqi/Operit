package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import kotlin.math.min

/** 以最后一次真实位移计时，加载和布局刷新不会唤醒指示条。 */
internal class EditorScrollIndicator {
    companion object {
        const val IDLE_DELAY_MILLIS = 2_000L
        const val FADE_DURATION_MILLIS = 300L
    }

    @Volatile private var lastScrollUptimeMillis = -1L

    fun onScroll(uptimeMillis: Long) {
        lastScrollUptimeMillis = uptimeMillis
    }

    fun reset() {
        lastScrollUptimeMillis = -1L
    }

    fun alphaAt(uptimeMillis: Long): Float {
        val lastScroll = lastScrollUptimeMillis
        if (lastScroll < 0L) return 0f
        val fadingMillis = uptimeMillis - lastScroll - IDLE_DELAY_MILLIS
        return (1f - fadingMillis.toFloat() / FADE_DURATION_MILLIS).coerceIn(0f, 1f)
    }
}

internal data class EditorScrollThumb(val top: Float, val height: Float)

/** 可视高度占完整显示高度的比例决定条长，软换行也计入文档高度。 */
internal fun editorScrollThumb(
    viewportHeight: Float,
    contentHeight: Float,
    scrollOffset: Float,
    density: Float,
): EditorScrollThumb? {
    val inset = density * 4f
    val track = viewportHeight - inset * 2f
    val scrollRange = contentHeight - viewportHeight
    if (track <= 0f || scrollRange <= 0f) return null

    // 超长文档仍保留可见下限，同时让更多文件长度区间保持不同的条长。
    val thumbHeight = (track * viewportHeight / contentHeight).coerceIn(min(density * 12f, track), track)
    val fraction = (scrollOffset / scrollRange).coerceIn(0f, 1f)
    return EditorScrollThumb(inset + (track - thumbHeight) * fraction, thumbHeight)
}
