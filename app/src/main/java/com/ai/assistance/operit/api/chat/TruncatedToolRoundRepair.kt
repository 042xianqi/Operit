package com.ai.assistance.operit.api.chat

import com.ai.assistance.operit.core.chat.protocol.ChatMarkupRegex
import com.ai.assistance.operit.core.chat.protocol.ToolCallMarkup

internal data class TruncatedToolRoundRecovery(
    val repairedContent: String,
    val appendedSuffix: String,
    val invalidatedToolNames: List<String>
)

internal object TruncatedToolRoundRepair {
    private val completeTagPattern =
        Regex("</?([A-Za-z][A-Za-z0-9_]*)\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val partialTagNamePattern = Regex("^</?([A-Za-z0-9_]*)")

    fun detectAndRepair(content: String): TruncatedToolRoundRecovery? {
        if (!content.contains("<tool", ignoreCase = true)) {
            return null
        }

        // 和执行、历史回放共用正文边界，避免把 Markdown 示例当成截断调用。
        val candidateStart = ToolCallMarkup.findIncompleteCallStart(content) ?: return null
        val fragment = content.substring(candidateStart)
        val tagName = checkNotNull(ChatMarkupRegex.extractOpeningTagName(fragment))
        val appendedSuffix = buildTruncatedToolRepairSuffix(fragment, tagName)
        if (appendedSuffix.isEmpty()) {
            return null
        }
        val repairedContent = content + appendedSuffix
        val invalidatedToolNames =
            buildList {
                ToolCallMarkup.findCalls(content)
                    .mapNotNull { match ->
                        match.groupValues.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }
                    }
                    .forEach { add(it) }
                extractXmlAttributeValue(fragment, "name")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { add(it) }
            }
                .distinct()
                .toList()

        return TruncatedToolRoundRecovery(
            repairedContent = repairedContent,
            appendedSuffix = appendedSuffix,
            invalidatedToolNames = invalidatedToolNames
        )
    }

    private fun buildTruncatedToolRepairSuffix(fragment: String, toolTagName: String): String {
        val openingTagEnd = fragment.indexOf('>')
        if (openingTagEnd < 0) {
            return completePartialOpenTag(fragment, toolTagName, defaultNameValue = "truncated_tool_call") +
                "</$toolTagName>"
        }

        val body = fragment.substring(openingTagEnd + 1)
        var openParamCount = 0

        completeTagPattern.findAll(body).forEach { match ->
            val tagText = match.value
            val tagName = match.groupValues[1]
            val isClosing = tagText.startsWith("</")

            when {
                tagName.equals("param", ignoreCase = true) -> {
                    if (isClosing) {
                        if (openParamCount > 0) {
                            openParamCount--
                        }
                    } else if (!tagText.endsWith("/>")) {
                        openParamCount++
                    }
                }

                tagName.equals(toolTagName, ignoreCase = true) && isClosing -> {
                    return ""
                }
            }
        }

        val suffix = StringBuilder()
        val trailingPartialTag = extractTrailingPartialTag(fragment)
        var toolClosedBySuffix = false

        if (trailingPartialTag != null) {
            when {
                isPartialClosingTagFor(trailingPartialTag, "param") -> {
                    suffix.append(completePartialClosingTag(trailingPartialTag, "param"))
                    if (openParamCount > 0) {
                        openParamCount--
                    }
                }

                isPartialOpeningTagFor(trailingPartialTag, "param") -> {
                    val completedTagNameSuffix = completePartialTagName(trailingPartialTag, "param")
                    suffix.append(
                        completePartialOpenTag(
                            trailingPartialTag + completedTagNameSuffix,
                            "param",
                            defaultNameValue = "_truncated_fragment"
                        )
                    )
                    suffix.insert(0, completedTagNameSuffix)
                    openParamCount++
                }

                isPartialClosingTagFor(trailingPartialTag, toolTagName) -> {
                    suffix.append(completePartialClosingTag(trailingPartialTag, toolTagName))
                    toolClosedBySuffix = true
                }

                isPartialOpeningTagFor(trailingPartialTag, toolTagName) -> {
                    val completedTagNameSuffix =
                        completePartialTagName(trailingPartialTag, toolTagName)
                    suffix.append(
                        completePartialOpenTag(
                            trailingPartialTag + completedTagNameSuffix,
                            toolTagName,
                            defaultNameValue = "truncated_tool_call"
                        )
                    )
                    suffix.insert(0, completedTagNameSuffix)
                }

                trailingPartialTag == "<" -> {
                    suffix.append("!-- truncated -->")
                }
            }
        }

        repeat(openParamCount) {
            suffix.append("</param>")
        }
        if (!toolClosedBySuffix) {
            suffix.append("</$toolTagName>")
        }
        return suffix.toString()
    }

    private fun extractXmlAttributeValue(source: String, attributeName: String): String? {
        val pattern =
            Regex(
                "\\b${Regex.escape(attributeName)}\\s*=\\s*\"([^\"]*)\"",
                RegexOption.IGNORE_CASE
            )
        return pattern.find(source)?.groupValues?.getOrNull(1)
    }

    private fun extractTrailingPartialTag(fragment: String): String? {
        val lastOpen = fragment.lastIndexOf('<')
        val lastClose = fragment.lastIndexOf('>')
        if (lastOpen <= lastClose) {
            return null
        }
        return fragment.substring(lastOpen)
    }

    private fun completePartialOpenTag(
        partialTag: String,
        tagName: String,
        defaultNameValue: String
    ): String {
        val suffix = StringBuilder()
        val normalizedPartial = partialTag.lowercase()
        val normalizedTagName = tagName.lowercase()
        val tagPrefix = "<$normalizedTagName"
        val attrValueOpenPattern = Regex("\\bname\\s*=\\s*\"[^\"]*$", RegexOption.IGNORE_CASE)
        val attrEqPattern = Regex("\\bname\\s*=\\s*$", RegexOption.IGNORE_CASE)
        val defaultAttrPattern =
            Regex("^<${Regex.escape(tagName)}\\s*$", RegexOption.IGNORE_CASE)
        val partialNamePatterns =
            listOf(
                Regex("\\bn$", RegexOption.IGNORE_CASE) to "ame=\"\"",
                Regex("\\bna$", RegexOption.IGNORE_CASE) to "me=\"\"",
                Regex("\\bnam$", RegexOption.IGNORE_CASE) to "e=\"\"",
                Regex("\\bname$", RegexOption.IGNORE_CASE) to "=\"\""
            )
        val partialNameCompletion =
            partialNamePatterns.firstOrNull { it.first.containsMatchIn(partialTag) }?.second

        when {
            attrValueOpenPattern.containsMatchIn(partialTag) -> suffix.append("\"")
            attrEqPattern.containsMatchIn(partialTag) -> suffix.append("\"\"")
            partialNameCompletion != null -> suffix.append(partialNameCompletion)
            normalizedPartial == tagPrefix || defaultAttrPattern.matches(partialTag) -> {
                suffix.append(" name=\"")
                suffix.append(defaultNameValue)
                suffix.append("\"")
            }
        }

        if (((partialTag.length + suffix.length) > 0) &&
            ((partialTag + suffix.toString()).count { it == '"' } % 2 != 0)
        ) {
            suffix.append("\"")
        }
        if (!(partialTag + suffix.toString()).endsWith(">")) {
            suffix.append(">")
        }
        return suffix.toString()
    }

    private fun isPartialOpeningTagFor(partialTag: String, tagName: String): Boolean {
        if (!partialTag.startsWith("<") || partialTag.startsWith("</")) {
            return false
        }
        val currentName = partialTagNamePattern.find(partialTag)?.groupValues?.get(1).orEmpty()
        return currentName.isNotEmpty() && tagName.startsWith(currentName, ignoreCase = true)
    }

    private fun isPartialClosingTagFor(partialTag: String, tagName: String): Boolean {
        if (!partialTag.startsWith("</")) {
            return false
        }
        val currentName = partialTagNamePattern.find(partialTag)?.groupValues?.get(1).orEmpty()
        return currentName.isNotEmpty() && tagName.startsWith(currentName, ignoreCase = true)
    }

    private fun completePartialTagName(partialTag: String, tagName: String): String {
        val currentName = checkNotNull(partialTagNamePattern.find(partialTag)).groupValues[1]
        return tagName.substring(currentName.length)
    }

    private fun completePartialClosingTag(partialTag: String, tagName: String): String {
        return buildString {
            append(completePartialTagName(partialTag, tagName))
            append(">")
        }
    }
}
