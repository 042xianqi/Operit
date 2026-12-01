package com.ai.assistance.operit.core.chat.protocol

internal object ToolCallMarkup {
    private val directName = Regex("[A-Za-z0-9_-]+")
    private val attributes = Regex("""\s+([^\s=<>/]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
    private val partialName = Regex(
        """\s+(?:n|na|nam|name(?:\s*=\s*(?:"([^"]*))?)?)\s*""",
        RegexOption.IGNORE_CASE,
    )

    fun findCalls(content: String): List<MatchResult> = buildList {
        scan(content) { add(it) }
    }

    fun findIncompleteCallStart(content: String): Int? = scan(content) {}

    fun removeCalls(content: String, matches: List<MatchResult>): String {
        if (matches.isEmpty()) return content
        return buildString(content.length) {
            var cursor = 0
            for (match in matches.sortedBy { it.range.first }) {
                val start = match.range.first
                val end = match.range.last + 1
                require(start >= cursor && end <= content.length) { "工具匹配范围必须有序且不重叠" }
                if (start > cursor) append(content, cursor, start)
                cursor = end
            }
            append(content, cursor, content.length)
        }
    }

    // 冒号目标会由 Provider 包装为代理；这里不改变原始目标或结果配对名称。
    private fun isCallableName(name: String): Boolean = ':' in name || directName.matches(name)

    private inline fun scan(content: String, onCall: (MatchResult) -> Unit): Int? {
        var cursor = 0
        while (cursor < content.length) {
            val boundary = MessageSectionCodec.findNextStructuralTag(content, cursor) ?: return null
            val start = boundary.range.first
            val tag = boundary.groupValues[1]
            val afterTag = boundary.range.last + 1
            if (!ChatMarkupRegex.isToolTagName(tag)) {
                // 未闭合的结构块也是外层容器，里面的工具不是正文调用。
                val end = MessageSectionCodec.findBlockEnd(content, start, tag)
                if (end < 0) return null
                cursor = end
                continue
            }

            // 畸形开头不能越过下一段 XML 去借用其属性或闭合符。
            val openingEnd = content.indexOfAny(charArrayOf('<', '>'), afterTag)
            val attrs = content.substring(afterTag, if (openingEnd < 0) content.length else openingEnd)
            val nameAttr = attributes.findAll(attrs).firstOrNull { it.groupValues[1].equals("name", ignoreCase = true) }
            val name = nameAttr?.let { it.groups[2]?.value ?: it.groups[3]?.value }.orEmpty()
            if (openingEnd < 0) {
                val tail = attrs.substring((nameAttr?.range?.last?.plus(1)) ?: 0)
                val partial = partialName.matchEntire(tail)
                val prefix = partial?.groupValues?.get(1).orEmpty().trimEnd()
                // 流末尾可能刚写完后缀标签名，尚未来得及输出名字属性。
                val cutAfterSuffixedTag = '_' in tag && attrs.isBlank()
                return start.takeIf {
                    cutAfterSuffixedTag || isCallableName(name) || (nameAttr == null && partial != null &&
                        (prefix.isEmpty() || isCallableName(prefix)))
                }
            }
            if (content[openingEnd] == '<') {
                cursor = openingEnd
                continue
            }
            cursor = openingEnd + 1
            if (!isCallableName(name) || content[openingEnd - 1] == '/') continue

            val end = MessageSectionCodec.findBlockEnd(content, start, tag)
            // 未闭合的外层不能借后一个调用的结束标签；参数正文中的工具源码仍归参数所有。
            if (end >= 0 && hasNestedCall(content, openingEnd + 1, end)) return start
            val match = if (end >= 0) ChatMarkupRegex.toolCallPattern.matchAt(content, start) else null
            if (match != null && match.range.last + 1 == end && match.groupValues[2] == name) {
                onCall(match)
                cursor = end
            } else if (end < 0) {
                // 合法工具的外层未闭合，参数中的正文和未写完的参数都归入这一调用。
                return start
            }
        }
        return null
    }

    private fun hasNestedCall(content: String, bodyStart: Int, end: Int): Boolean {
        var cursor = bodyStart
        while (cursor < end) {
            val boundary = MessageSectionCodec.findNextStructuralTag(content, cursor) ?: return false
            if (boundary.range.first >= end) return false
            val tag = boundary.groupValues[1]
            if (ChatMarkupRegex.isToolTagName(tag)) return true
            val blockEnd = MessageSectionCodec.findBlockEnd(content, boundary.range.first, tag)
            if (blockEnd < 0) return false
            cursor = blockEnd
        }
        return false
    }

}
