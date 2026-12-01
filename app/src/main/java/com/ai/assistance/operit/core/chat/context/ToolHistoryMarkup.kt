package com.ai.assistance.operit.core.chat.context

import com.ai.assistance.operit.core.chat.protocol.ChatMarkupRegex
import com.ai.assistance.operit.core.chat.protocol.MessageSectionCodec
import com.ai.assistance.operit.data.model.MessageSection

/** 历史拆分先读取完整正文中的代码边界，避免示例被提升为工具消息。 */
internal fun splitHistoryXmlTags(content: String): List<List<String>> =
    MessageSectionCodec.parse(content).map { section ->
        val raw = MessageSectionCodec.render(listOf(section))
        val tagName =
            if (section is MessageSection.Text) {
                "text"
            } else {
                requireNotNull(ChatMarkupRegex.extractOpeningTagName(raw))
            }
        listOf(tagName, raw)
    }
