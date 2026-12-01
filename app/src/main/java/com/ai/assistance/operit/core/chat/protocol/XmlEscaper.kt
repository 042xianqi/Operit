package com.ai.assistance.operit.core.chat.protocol

/**
 * XML 特殊字符转义与反转义的唯一真源。
 *
 * 反转义使用单遍正则扫描，避免链式 `.replace()` 因先后顺序失误把 `&amp;quot;` 二次解码成裸引号，
 * 从而破坏工具参数中的合法 JSON 字符串。
 */
object XmlEscaper {
    private val UNESCAPE_ENTITY_REGEX = Regex("&(lt|gt|quot|apos|amp);")

    fun escape(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    fun escapeAttribute(text: String): String = escape(text)

    fun escapeText(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
    }

    fun unescape(text: String, stripCdata: Boolean = false): String {
        var result = text
        if (stripCdata) {
            if (result.startsWith("<![CDATA[") && result.endsWith("]]>")) {
                result = result.substring(9, result.length - 3)
            }
            if (result.endsWith("]]>")) {
                result = result.substring(0, result.length - 3)
            }
            if (result.startsWith("<![CDATA[")) {
                result = result.substring(9)
            }
        }
        return UNESCAPE_ENTITY_REGEX.replace(result) { match ->
            when (match.groupValues[1]) {
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "amp" -> "&"
                else -> match.value
            }
        }
    }
}
