package com.ai.assistance.operit.ui.features.conversation.workspace.editor.motion

/** 调度由宿主主线程提供，闪烁只发布光标可见性，不触发词法或选区通知。 */
internal class EditorCaretBlinkController(
    private val schedule: (Runnable, Long) -> Unit,
    private val cancel: (Runnable) -> Unit,
    private val onVisibilityChanged: () -> Unit,
) {
    @Volatile
    var visible: Boolean = false
        private set

    private var active = false
    private var disposed = false
    private val tick = object : Runnable {
        override fun run() {
            if (!active || disposed) return
            publish(!visible)
            schedule(this, HALF_PERIOD_MS)
        }
    }

    fun update(active: Boolean, restart: Boolean = false) {
        if (disposed || (this.active == active && !restart)) return
        cancel(tick)
        this.active = active
        publish(active)
        if (active) schedule(tick, HALF_PERIOD_MS)
    }

    fun dispose() {
        if (disposed) return
        update(false)
        disposed = true
    }

    private fun publish(value: Boolean) {
        if (visible == value) return
        visible = value
        onVisibilityChanged()
    }

    private companion object {
        const val HALF_PERIOD_MS = 500L
    }
}
