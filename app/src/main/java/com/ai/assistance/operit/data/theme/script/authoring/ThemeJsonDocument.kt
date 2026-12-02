package com.ai.assistance.operit.data.theme.script.authoring

import com.ai.assistance.operit.data.theme.script.ThemeScriptContract
import kotlinx.serialization.json.*

/** 路径保留独立片段，含点号的目标 ID 不会被误当成嵌套字段。 */
typealias ThemeJsonPath = List<String>

fun ThemeJsonPath.display(): String = fold("$") { text, part ->
    if (part.isNotEmpty() && part.all(Char::isDigit)) "$text[$part]"
    else if (Regex("[A-Za-z_][A-Za-z0-9_]*").matches(part)) "$text.$part"
    else "$text[${JsonPrimitive(part)}]"
}

class ThemeContractException(val path: ThemeJsonPath, reason: String) : IllegalArgumentException("${path.display()}: $reason") {
    val reason: String = reason
}

class ThemeJsonSyntaxException(val offset: Int, val path: ThemeJsonPath, reason: String) : IllegalArgumentException(reason)

data class ThemeSourceDiagnostic(
    val file: String,
    val reason: String,
    val path: ThemeJsonPath = emptyList(),
    val start: Int? = null,
    val end: Int? = null,
    val line: Int? = null,
    val column: Int? = null,
)

/** 所有区间使用编辑器相同的 UTF-16 偏移；解析中断时仍保留光标前的结构供补全使用。 */
class ThemeJsonDocument private constructor(val text: String) {
    data class Node(val path: ThemeJsonPath, val start: Int, var end: Int, var value: JsonElement? = null)
    data class KeySlot(val parent: ThemeJsonPath, val start: Int, var end: Int, var name: String? = null, var hasColon: Boolean = false)
    val nodes = mutableListOf<Node>()
    val keys = mutableListOf<KeySlot>()
    var root: JsonElement? = null; private set
    var failure: ThemeJsonSyntaxException? = null; private set
    private var position = 0

    companion object {
        fun parse(text: String): ThemeJsonDocument = ThemeJsonDocument(text).apply {
            try {
                root = value(emptyList(), 0)
                whitespace()
                if (position != text.length) invalid(emptyList(), "Unexpected content after JSON value")
            } catch (problem: ThemeJsonSyntaxException) { failure = problem }
        }
    }

    fun diagnostic(file: String, problem: Exception): ThemeSourceDiagnostic {
        val path = when (problem) {
            is ThemeContractException -> problem.path
            is ThemeJsonSyntaxException -> problem.path
            else -> emptyList()
        }
        val exact = nodes.lastOrNull { it.path == path }
        val parent = nodes.filter { path.take(it.path.size) == it.path }.maxByOrNull { it.path.size }
        val key = keys.lastOrNull { it.parent + it.name.orEmpty() == path }
        val node = exact ?: parent
        val offset = when (problem) {
            is ThemeJsonSyntaxException -> problem.offset
            is ThemeContractException -> exact?.start ?: key?.start ?: parent?.start
            else -> null
        }
        val end = if (problem is ThemeJsonSyntaxException) offset?.plus(1)?.coerceAtMost(text.length) else if (problem is ThemeContractException) exact?.end ?: key?.end ?: node?.end else null
        val lineStarts = listOf(0) + Regex("\\r\\n|[\\r\\n]").findAll(text).map { it.range.last + 1 }.toList()
        val lineIndex = offset?.let { position -> lineStarts.indexOfLast { it <= position } }
        val line = lineIndex?.plus(1)
        val column = offset?.let { it - lineStarts[requireNotNull(lineIndex)] + 1 }
        return ThemeSourceDiagnostic(file, if (problem is ThemeContractException) problem.reason else problem.message.orEmpty(), path, offset, end, line, column)
    }

    fun requireRoot(): JsonElement {
        failure?.let { throw it }
        return requireNotNull(root)
    }

    private fun whitespace() { while (position < text.length && text[position] in " \t\r\n") position++ }
    private fun invalid(path: ThemeJsonPath, reason: String): Nothing = throw ThemeJsonSyntaxException(position, path, reason)
    private fun accept(char: Char): Boolean {
        whitespace()
        if (position < text.length && text[position] == char) { position++; return true }
        return false
    }
    private fun expect(char: Char, path: ThemeJsonPath) { if (!accept(char)) invalid(path, "Expected '$char'") }

    private fun string(path: ThemeJsonPath): String {
        val start = position
        if (position >= text.length || text[position] != '"') invalid(path, "Expected a quoted string")
        position++
        while (position < text.length) {
            when (val char = text[position++]) {
                '"' -> return ThemeScriptContract.json.parseToJsonElement(text.substring(start, position)).jsonPrimitive.content
                '\\' -> {
                    if (position == text.length) invalid(path, "Unterminated JSON escape")
                    when (text[position++]) {
                        '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> Unit
                        'u' -> repeat(4) {
                            if (position == text.length) invalid(path, "Expected four hexadecimal digits after \\u")
                            if (text[position] !in "0123456789abcdefABCDEF") invalid(path, "Expected a hexadecimal digit in Unicode escape")
                            position++
                        }
                        else -> { position--; invalid(path, "Invalid JSON escape; expected \", \\, /, b, f, n, r, t or u") }
                    }
                }
                else -> if (char < ' ') { position--; invalid(path, "Control characters must be escaped in JSON strings") }
            }
        }
        invalid(path, "Unterminated JSON string")
    }

    private fun value(path: ThemeJsonPath, depth: Int): JsonElement {
        whitespace()
        val node = Node(path, position, position)
        nodes.add(node)
        if (depth >= ThemeScriptContract.MAX_JSON_DEPTH && position < text.length && text[position] in "{[") invalid(path, "Theme JSON is nested too deeply; maximum is ${ThemeScriptContract.MAX_JSON_DEPTH} levels")
        if (position == text.length) invalid(path, "Expected a JSON value")
        val result = try { when (text[position]) {
            '{' -> {
                position++
                val entries = linkedMapOf<String, JsonElement>()
                if (!accept('}')) {
                    do {
                        whitespace()
                        val slot = KeySlot(path, position, position)
                        keys.add(slot)
                        val name = try { string(path) } finally { slot.end = position }
                        slot.name = name; slot.end = position
                        if (name in entries) throw ThemeJsonSyntaxException(slot.start, path + name, "Duplicate JSON field '$name'")
                        expect(':', path + name); slot.hasColon = true
                        entries[name] = value(path + name, depth + 1)
                        whitespace()
                        if (position < text.length && text[position] == '}') break
                        expect(',', path)
                    } while (true)
                    expect('}', path)
                } else {
                    keys.add(KeySlot(path, node.start + 1, position - 1))
                }
                JsonObject(entries)
            }
            '[' -> {
                position++
                val values = mutableListOf<JsonElement>()
                if (!accept(']')) {
                    do {
                        values.add(value(path + values.size.toString(), depth + 1))
                        whitespace()
                        if (position < text.length && text[position] == ']') break
                        expect(',', path)
                    } while (true)
                    expect(']', path)
                }
                JsonArray(values)
            }
            '"' -> JsonPrimitive(string(path))
            else -> {
                val start = position
                while (position < text.length && text[position] !in " \t\r\n,]}") position++
                val token = text.substring(start, position)
                when {
                    token == "true" -> JsonPrimitive(true)
                    token == "false" -> JsonPrimitive(false)
                    token == "null" -> JsonNull
                    Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?").matches(token) -> ThemeScriptContract.json.parseToJsonElement(token)
                    else -> { node.end = position; position = start; invalid(path, "Expected a JSON string, number, object, array, true, false or null") }
                }
            }
        }
        } finally { node.end = maxOf(node.end, position) }
        node.end = position; node.value = result
        return result
    }
}
