package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering

/**
 * 结构化消息 part 的协议序列化，对齐 Operit2 `StructuredMessagePartRenderer`
 * （`StructuredMessagePartRenderer.dart`，272 行）的**核心语义**。
 *
 * O2 的机制（源码实证，:155-250）：
 * 1. 先把 part 列表按 `sequence` 稳定排序
 * 2. Markdown part 直接拼正文
 * 3. thinking/toolCall/toolResult/status 四种结构化 part **重新序列化为 XML**，
 *    交给既有的 XML 渲染器处理（复用 `CustomXmlRenderer` 的完整能力）
 * 4. toolCall 若 `content` 非空则直接用 content（已是序列化好的 XML）；
 *    否则用 `toolName + toolCallId + attributes` 重建 `<tool><param .../></tool>`
 * 5. attributes 的 key 排序后再输出，保证序列化结果稳定（diff 友好、缓存命中）
 *
 * Kong 侧价值：让消息可以走"结构化 part 流"，而不是只有一大段字符串，
 * 从而支持增量 part 更新与稳定的 key。
 */
internal object StructuredMessagePartRenderer {

    /** part 类型，对齐 O2 `MessagePartKind`。 */
    enum class Kind {
        MARKDOWN,
        THINKING,
        TOOL_CALL,
        TOOL_RESULT,
        STATUS,
    }

    /**
     * 一个结构化 part。
     *
     * @param sequence 顺序号（排序用，必须稳定）
     * @param content 已序列化内容或原始正文
     * @param toolName 工具名（toolCall / toolResult 用）
     * @param toolCallId 调用 id（toolCall / toolResult 用）
     * @param attributes 参数表（toolCall 的参数、toolResult/status 的属性）
     */
    data class Part(
        val sequence: Int,
        val kind: Kind,
        val content: String = "",
        val toolName: String? = null,
        val toolCallId: String? = null,
        val attributes: Map<String, String> = emptyMap(),
    )

    /**
     * 把 part 列表还原成一整段协议标记文本（供 CustomXmlRenderer 消费）。
     * 对齐 O2 `_assistantProtocolMarkupForParts`。
     */
    fun toProtocolMarkup(parts: List<Part>): String {
        if (parts.isEmpty()) return ""
        val ordered = parts.sortedBy { it.sequence }
        return buildString {
            for (part in ordered) {
                when (part.kind) {
                    Kind.MARKDOWN -> append(part.content)
                    Kind.THINKING -> append(structuredMarkup(part))
                    Kind.TOOL_CALL -> append(structuredMarkup(part))
                    Kind.TOOL_RESULT -> append(structuredMarkup(part))
                    Kind.STATUS -> append(structuredMarkup(part))
                }
            }
        }
    }

    /**
     * 单个非 Markdown part → XML，对齐 O2 `_structuredPartMarkup`。
     * Markdown part 调用本方法属于编程错误（O2 直接 throw StateError）。
     */
    fun structuredMarkup(part: Part): String =
        when (part.kind) {
            Kind.MARKDOWN ->
                throw IllegalStateException("Markdown parts must use the Markdown renderer.")
            Kind.THINKING -> "<think>${part.content}</think>"
            Kind.TOOL_CALL -> {
                // content 非空视为已序列化，直接透传（对齐 O2 :190-193）
                if (part.content.isNotEmpty()) {
                    part.content
                } else {
                    val name = requireNotNull(part.toolName) { "Tool-call parts require a name." }
                    val callId =
                        requireNotNull(part.toolCallId) { "Tool-call parts require a call id." }
                    buildString {
                        append("<tool name=\"").append(escapeAttr(name))
                        append("\" call_id=\"").append(escapeAttr(callId)).append("\">")
                        // attributes 的 key 排序后输出，保证序列化稳定
                        for (key in part.attributes.keys.sorted()) {
                            append("<param name=\"").append(escapeAttr(key)).append("\">")
                            append(part.attributes.getValue(key))
                            append("</param>")
                        }
                        append("</tool>")
                    }
                }
            }
            Kind.TOOL_RESULT ->
                buildString {
                    append("<tool_result")
                    part.toolName?.let { append(" name=\"").append(escapeAttr(it)).append("\"") }
                    part.toolCallId?.let { append(" call_id=\"").append(escapeAttr(it)).append("\"") }
                    appendAttributes(this, part.attributes)
                    append(">").append(part.content).append("</tool_result>")
                }
            Kind.STATUS ->
                buildString {
                    append("<status")
                    appendAttributes(this, part.attributes)
                    append(">").append(part.content).append("</status>")
                }
        }

    private fun appendAttributes(sb: StringBuilder, attributes: Map<String, String>) {
        if (attributes.isEmpty()) return
        for (key in attributes.keys.sorted()) {
            sb.append(" ").append(key).append("=\"").append(escapeAttr(attributes.getValue(key))).append("\"")
        }
    }

    /** 属性值转义，对齐 O2 `_escapeProtocolAttribute`。 */
    private fun escapeAttr(value: String): String =
        value
            .replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
}
