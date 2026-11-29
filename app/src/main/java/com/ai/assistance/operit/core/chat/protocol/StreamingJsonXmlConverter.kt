package com.ai.assistance.operit.core.chat.protocol

/**
 * 流式 JSON 到 XML 的转换器
 * 专门用于将 Tool Call 的 arguments JSON 流增量转换为 XML 格式
 * 例如: {"arg1": "val"} -> <param name="arg1">val</param>
 */
class StreamingJsonXmlConverter {

    /**
     * XML 流事件
     */
    sealed class Event {
        data class Tag(val text: String) : Event()
        data class Content(val text: String) : Event()
    }

    private enum class State {
        WAIT_BRACE,      // 等待起始 {
        WAIT_KEY_QUOTE,  // 等待 Key 的起始 "
        READ_KEY,        // 读取 Key 内容
        WAIT_COLON,      // 等待 :
        WAIT_VALUE,      // 等待 Value
        READ_STRING,     // 读取 String Value
        READ_PRIMITIVE,  // 读取 Primitive Value
        ESCAPE,          // 转义字符处理
        UNICODE_ESCAPE,  // Unicode 转义
        WAIT_COMMA       // 等待 , 或 }
    }

    private var state = State.WAIT_BRACE
    private val buffer = StringBuilder()
    private var unicodeCount = 0
    private var primitiveNestingDepth = 0
    private var primitiveInString = false
    private var primitiveEscape = false
    private var keyEscape = false
    private var readingComplexValue = false
    private var hasOpenParam = false

    private fun resetPrimitiveTracking() {
        primitiveNestingDepth = 0
        primitiveInString = false
        primitiveEscape = false
        readingComplexValue = false
    }

    /** 同一输入块的连续正文只分发一次，标签仍保留为独立有序事件。 */
    private inner class EventBuffer {
        private val events = mutableListOf<Event>()
        private val content = StringBuilder()

        fun content(value: Char) { content.append(value) }
        fun content(value: CharSequence) { content.append(value) }

        fun tag(value: String) {
            flushContent()
            events.add(Event.Tag(value))
        }

        fun finish(): List<Event> {
            flushContent()
            return events
        }

        private fun flushContent() {
            if (content.isEmpty()) return
            events.add(Event.Content(XmlEscaper.escape(content.toString())))
            content.setLength(0)
        }
    }

    private fun emitPrimitiveParam(events: EventBuffer) {
        events.content(buffer)
        events.tag("</param>")
        hasOpenParam = false
        buffer.setLength(0)
        resetPrimitiveTracking()
    }

    private fun canFinalizePrimitiveOnFlush(): Boolean {
        if (state != State.READ_PRIMITIVE || buffer.isEmpty()) return false
        if (!readingComplexValue) return true
        return primitiveNestingDepth == 0 && !primitiveInString && !primitiveEscape
    }

    /**
     * 当前是否存在未闭合的 <param>。
     * 若为 true，说明参数内容仍可能是半截，调用方不应补 </tool>。
     */
    fun hasUnfinishedParam(): Boolean = hasOpenParam

    /**
     * 处理 JSON 块并返回 XML 事件列表
     */
    fun feed(chunk: String): List<Event> {
        val events = EventBuffer()

        for (c in chunk) {
            when (state) {
                State.WAIT_BRACE -> if (c == '{') state = State.WAIT_KEY_QUOTE
                State.WAIT_KEY_QUOTE -> {
                    if (c == '"') {
                        state = State.READ_KEY
                        keyEscape = false
                        buffer.setLength(0)
                    } else if (c == '}') {
                        // 对象结束
                        state = State.WAIT_BRACE
                    }
                }
                State.READ_KEY -> {
                    if (keyEscape) {
                        buffer.append(c)
                        keyEscape = false
                    } else {
                        when (c) {
                            '\\' -> keyEscape = true
                            '"' -> {
                                events.tag("\n  <param name=\"${buffer}\">")
                                hasOpenParam = true
                                state = State.WAIT_COLON
                            }
                            else -> buffer.append(c)
                        }
                    }
                }
                State.WAIT_COLON -> if (c == ':') state = State.WAIT_VALUE
                State.WAIT_VALUE -> {
                    if (!c.isWhitespace()) {
                        if (c == '"') {
                            state = State.READ_STRING
                        } else {
                            state = State.READ_PRIMITIVE
                            buffer.setLength(0)
                            buffer.append(c)
                            readingComplexValue = c == '[' || c == '{'
                            primitiveNestingDepth = if (readingComplexValue) 1 else 0
                            primitiveInString = false
                            primitiveEscape = false
                        }
                    }
                }
                State.READ_STRING -> {
                    if (c == '"') {
                        state = State.WAIT_COMMA
                        events.tag("</param>")
                        hasOpenParam = false
                    } else if (c == '\\') {
                        state = State.ESCAPE
                    } else {
                        events.content(c)
                    }
                }
                State.ESCAPE -> {
                    if (c == 'u') {
                        state = State.UNICODE_ESCAPE
                        unicodeCount = 0
                        buffer.setLength(0)
                    } else {
                        val unescaped = when (c) {
                            'n' -> "\n"
                            'r' -> "\r"
                            't' -> "\t"
                            'b' -> "\b"
                            'f' -> "\u000c"
                            '\"' -> "\""
                            '\\' -> "\\"
                            '/' -> "/"
                            // 保留非标准 JSON 转义的反斜杠（如正则或 shell 中的 \x27 / \$），避免静默吞掉转义符。
                            else -> "\\$c"
                        }
                        events.content(unescaped)
                        state = State.READ_STRING
                    }
                }
                State.UNICODE_ESCAPE -> {
                    buffer.append(c)
                    unicodeCount++
                    if (unicodeCount == 4) {
                        val parsedCode = buffer.toString().toIntOrNull(16)
                        if (parsedCode != null) {
                            events.content(parsedCode.toChar())
                        } else {
                            events.content("\\u$buffer")
                        }
                        state = State.READ_STRING
                    }
                }
                State.READ_PRIMITIVE -> {
                    if (readingComplexValue) {
                        if (primitiveInString) {
                            buffer.append(c)
                            if (primitiveEscape) {
                                primitiveEscape = false
                            } else if (c == '\\') {
                                primitiveEscape = true
                            } else if (c == '"') {
                                primitiveInString = false
                            }
                        } else {
                            when (c) {
                                '"' -> {
                                    primitiveInString = true
                                    buffer.append(c)
                                }

                                '[', '{' -> {
                                    primitiveNestingDepth++
                                    buffer.append(c)
                                }

                                ']', '}' -> {
                                    primitiveNestingDepth--
                                    buffer.append(c)

                                    if (primitiveNestingDepth == 0) {
                                        emitPrimitiveParam(events)
                                        state = State.WAIT_COMMA
                                    }
                                }

                                else -> buffer.append(c)
                            }
                        }
                    } else {
                        if (c == ',' || c == '}' || c.isWhitespace()) {
                            emitPrimitiveParam(events)

                            if (c == ',') state = State.WAIT_KEY_QUOTE
                            else if (c == '}') state = State.WAIT_BRACE
                            else state = State.WAIT_COMMA
                        } else {
                            buffer.append(c)
                        }
                    }
                }
                State.WAIT_COMMA -> {
                    if (c == ',') state = State.WAIT_KEY_QUOTE
                    else if (c == '}') state = State.WAIT_BRACE
                }
            }
        }
        return events.finish()
    }

    /**
     * 刷新缓冲区，处理剩余的原始值
     */
    fun flush(): List<Event> {
        val events = EventBuffer()
        if (canFinalizePrimitiveOnFlush()) {
            emitPrimitiveParam(events)
        }
        return events.finish()
    }
}
