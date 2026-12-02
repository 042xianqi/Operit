package com.ai.assistance.operit.ui.features.conversation.workspace.editor.textmate

import com.ai.assistance.operit.ui.features.conversation.workspace.editor.EditorTextSnapshot
import java.util.concurrent.atomic.AtomicReference

/** 合并同一文档修订的请求，避免重复的输入法通知取消正在分词或等待发布的结果。 */
internal class EditorTextMateRequests {
    internal class Request(val text: EditorTextSnapshot, val language: String, val fileName: String) {
        fun matches(text: EditorTextSnapshot, language: String, fileName: String): Boolean =
            this.text.owner === text.owner && this.text.version == text.version &&
                this.language.equals(language, ignoreCase = true) && this.fileName == fileName
    }

    private val latest = AtomicReference<Request?>()

    fun request(text: EditorTextSnapshot, language: String, fileName: String): Request? {
        while (true) {
            val previous = latest.get()
            if (previous?.matches(text, language, fileName) == true) return null
            val request = Request(text, language, fileName)
            if (latest.compareAndSet(previous, request)) return request
        }
    }

    fun isCurrent(request: Request): Boolean = latest.get() === request

    /** 配置重载、语言切换和释放必须同时撤销已发布与待发布请求的身份。 */
    fun invalidate() { latest.set(null) }

    /** 失败结果不占用成功请求的去重身份，允许同版本明确重试。 */
    fun failed(request: Request) { latest.compareAndSet(request, null) }
}
