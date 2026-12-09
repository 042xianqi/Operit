package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering

/**
 * 折叠态思考预览的增量文本清洗器，1:1 对齐 Operit2 `ThinkingPreviewBuffer`
 * （`ThinkingPreviewBuffer.dart`，241 行）。
 *
 * 设计要点（全部来自 O2 源码实证）：
 * - 容量固定 1000 个 UTF-16 单元，超出后环形淘汰（O(1) 移动 head，不切片字符串）
 * - 增量处理：只解析新增的 code unit，避免每帧 O(n²)
 * - 快照可能回滚（前缀不匹配时整体重置）
 * - 三级清洗：
 *   1. `_TagCleaner`：剥离 `<tag>`（未闭合的标签仍然显示，避免闪断）
 *   2. `LinePrefixCleaner`：剥离行首 Markdown 标记 `# * > - 1.` 等
 *   3. 已闭合的 ``` 代码块压成 ` [代码] `
 * - 空白折叠：连续空白压成单空格，且行尾空白不立即丢弃（保留待定区）
 */
internal class ThinkingPreviewBuffer {

    companion object {
        /** 与 O2 `ThinkingPreviewBuffer.capacity` 一致。 */
        const val CAPACITY = 1000

        private val CODE_PLACEHOLDER = " [代码] ".toCharArray()
    }

    private var source: String = ""
    private var tags = TagCleaner()
    private var fenceStart: TagCleaner? = null
    private var insideFence: Boolean = false
    private var ticks: Int = 0

    /** 已保留窗口在清洗后文本中的起始位置（供滚动补偿用）。 */
    val textOffset: Int
        get() = tags.textOffset

    /** 当前预览文本（最近 CAPACITY 个单元清洗后的结果）。 */
    val preview: String
        get() = tags.text

    /**
     * 用最新快照更新。快照若不是旧文本的前缀（回滚），整体重建。
     * 返回清洗后的预览文本。
     */
    fun update(text: String): String {
        if (text == source) return tags.text
        var start = source.length
        if (!text.startsWith(source)) {
            // 快照被替换或回滚：重置全部状态（对齐 O2 :28-34）
            tags = TagCleaner()
            fenceStart = null
            insideFence = false
            ticks = 0
            start = 0
        }
        var index = start
        while (index < text.length) {
            append(text[index])
            index++
        }
        source = text
        return tags.text
    }

    private fun append(unit: Char) {
        // 反引号围栏识别（对齐 O2 `_append`，:42-68）
        if (unit != '`') {
            ticks = 0
            if (!insideFence) fenceStart = null
            tags.append(unit)
            return
        }
        if (!insideFence && ticks == 0) fenceStart = tags.copy()
        ticks++
        if (ticks == 3) {
            ticks = 0
            if (insideFence) {
                // 围栏闭合：回滚到开围栏之前的状态，再插入 [代码] 占位
                fenceStart?.let { tags = it }
                fenceStart = null
                insideFence = false
                for (c in CODE_PLACEHOLDER) tags.append(c)
                return
            }
            insideFence = true
        }
        tags.append(unit)
    }

    /** 剥离 `<...>`（未闭合的标签暂时原样显示），对齐 O2 `_TagCleaner`。 */
    private class TagCleaner {
        private var pending = StringBuilder()
        private var inTag = false
        private var line = LinePrefixCleaner()

        val textOffset: Int
            get() = line.preview.textOffset

        val text: String
            get() = line.preview.text

        fun append(unit: Char) {
            if (inTag) {
                pending.append(unit)
                if (unit == '>') {
                    // 完整标签，直接丢弃
                    inTag = false
                    pending = StringBuilder()
                }
                return
            }
            if (unit == '<') {
                inTag = true
                pending = StringBuilder().append(unit)
                return
            }
            line.append(unit)
        }

        fun copy(): TagCleaner =
            TagCleaner().also {
                it.pending = StringBuilder(pending)
                it.inTag = inTag
                it.line = line.copy()
            }
    }

    /** 剥离行首 Markdown 标记，对齐 O2 `_LineCleaner`。 */
    private class LinePrefixCleaner {
        private var atLineStart = true
        private var markerRun = StringBuilder()
        private val body = PreviewText()

        val preview: PreviewText
            get() = body

        fun append(unit: Char) {
            if (atLineStart) {
                if (isMarker(unit)) {
                    markerRun.append(unit)
                    return
                }
                // 行首标记串结束；若下一个是空白则整段丢弃
                if (isWhitespace(unit)) {
                    markerRun = StringBuilder()
                    atLineStart = false
                    return
                }
                // 不是标记后的空白，说明是普通正文，回吐标记串
                for (c in markerRun) body.append(c)
                markerRun = StringBuilder()
                atLineStart = false
            }
            body.append(unit)
            if (unit == '\n' || unit == '\r' || unit == '\u2028' || unit == '\u2029') {
                atLineStart = true
            }
        }

        fun copy(): LinePrefixCleaner =
            LinePrefixCleaner().also {
                it.atLineStart = atLineStart
                it.markerRun = StringBuilder(markerRun)
                it.body.reset(body)
            }

        private fun isMarker(c: Char): Boolean =
            c == '#' || c == '*' || c == '>' || c == '-' || c == '.' || (c in '0'..'9')

        private fun isWhitespace(c: Char): Boolean =
            c == ' ' || (c in '\t'..'\r') || c == '\u00a0' || c == '\u1680' ||
                (c in '\u2000'..'\u200a') || c == '\u2028' || c == '\u2029' ||
                c == '\u202f' || c == '\u205f' || c == '\u3000' || c == '\ufeff'
    }

    /** 空白折叠 + 环形缓冲，对齐 O2 `_PreviewText` / `_CodeUnitRing`。 */
    private class PreviewText {
        private val ring = CharArray(CAPACITY)
        private var head = 0
        private var length = 0

        /** 已处理过的总单元数（含被淘汰的），用于 offset 计算。 */
        var totalLength = 0
            private set

        /** 待定尾部（可能是行尾空白，暂不丢弃可见文本）。 */
        private var pendingSpace = false

        val textOffset: Int
            get() = totalLength - length

        val text: String
            get() {
                if (length == 0) return ""
                if (head + length <= CAPACITY) return String(ring, head, length)
                val sb = StringBuilder(length)
                sb.append(ring, head, CAPACITY - head)
                sb.append(ring, 0, length - (CAPACITY - head))
                return sb.toString()
            }

        fun reset(other: PreviewText) {
            other.ring.copyInto(ring)
            head = other.head
            length = other.length
            totalLength = other.totalLength
            pendingSpace = other.pendingSpace
        }

        fun append(unit: Char) {
            if (isWhitespace(unit)) {
                pendingSpace = true
                return
            }
            if (pendingSpace && length > 0) {
                push(' ')
            }
            pendingSpace = false
            push(unit)
        }

        private fun push(unit: Char) {
            totalLength++
            if (length == CAPACITY) {
                ring[head] = unit
                head = (head + 1) % CAPACITY
            } else {
                ring[(head + length) % CAPACITY] = unit
                length++
            }
        }

        private fun isWhitespace(c: Char): Boolean =
            c == ' ' || (c in '\t'..'\r') || c == '\u00a0' || c == '\u1680' ||
                (c in '\u2000'..'\u200a') || c == '\u2028' || c == '\u2029' ||
                c == '\u202f' || c == '\u205f' || c == '\u3000' || c == '\ufeff'
    }
}