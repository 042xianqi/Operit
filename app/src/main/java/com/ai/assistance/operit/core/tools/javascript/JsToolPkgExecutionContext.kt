package com.ai.assistance.operit.core.tools.javascript

import java.util.regex.Pattern

internal class JsToolPkgExecutionContext {
    private companion object {
        const val SNIPPET_CHARS = 2200
        const val CONTEXT_LINES = 6
    }

    data class LogSnapshot(
        val pluginTag: String,
        val functionName: String,
        val codeSnippet: String
    )

    private val resolverLock = Any()

    @Volatile
    private var temporaryTextResolver: ((String, String) -> String?)? = null

    fun capture(script: String, functionName: String, params: Map<String, Any?>): LogSnapshot {
        return LogSnapshot(
            pluginTag = resolvePluginTag(functionName, params),
            functionName = functionName.trim(),
            codeSnippet = buildSnippet(script, functionName)
        )
    }

    fun hasActivePluginIdForLogs(snapshot: LogSnapshot?): Boolean {
        return snapshot?.pluginTag?.isNotBlank() == true
    }

    fun withPluginTag(snapshot: LogSnapshot?, message: String): String {
        val tag = compactTag(snapshot?.pluginTag)
        return if (message.startsWith("[$tag] ")) message else "[$tag] $message"
    }

    fun withCodeContext(snapshot: LogSnapshot?, message: String): String {
        val functionName = snapshot?.functionName.orEmpty()
        val codeSnippet = snapshot?.codeSnippet.orEmpty()
        if (functionName.isBlank() && codeSnippet.isBlank()) {
            return message
        }
        return buildString {
            append(message)
            if (functionName.isNotBlank()) {
                append("\nExecution Function: ").append(functionName)
            }
            if (codeSnippet.isNotBlank()) {
                append("\nCode Context:\n").append(codeSnippet)
            }
        }
    }

    fun <T> withTemporaryTextResourceResolver(
        resolver: (String, String) -> String?,
        block: () -> T
    ): T {
        synchronized(resolverLock) {
            val previous = temporaryTextResolver
            temporaryTextResolver = resolver
            return try {
                block()
            } finally {
                temporaryTextResolver = previous
            }
        }
    }

    fun resolveTemporaryTextResource(
        packageNameOrSubpackageId: String,
        resourcePath: String,
        onResolverFailure: (Exception) -> Unit
    ): String? {
        val resolver = temporaryTextResolver ?: return null
        return try {
            resolver(packageNameOrSubpackageId, resourcePath)
        } catch (e: Exception) {
            onResolverFailure(e)
            null
        }
    }

    fun hasTemporaryTextResourceResolver(): Boolean = temporaryTextResolver != null

    private fun resolvePluginTag(functionName: String, params: Map<String, Any?>): String {
        firstNonBlank(
            params["__operit_plugin_id"],
            params["pluginId"],
            params["hookId"]
        )?.let { return it }

        val packageName =
            firstNonBlank(
                params["toolPkgId"],
                params["__operit_ui_package_name"],
                params["__operit_ui_toolpkg_id"],
                params["packageName"]
            )
        val normalizedFunction = functionName.trim().ifBlank { "runtime" }
        return if (packageName.isNullOrBlank()) {
            normalizedFunction
        } else {
            "$normalizedFunction:$packageName"
        }
    }

    private fun buildSnippet(script: String, functionName: String): String {
        if (script.isBlank()) return ""

        val name = Pattern.quote(functionName.trim())
        val declaration = Pattern.compile(
            """\b(?:function\s+$name\s*\(|$name\s*:\s*function\b|$name\s*=\s*(?:async\s*)?\(|$name\s*=\s*(?:async\s+)?function\b|(?:module\.)?exports\.$name\b)"""
        ).matcher(script)
        // 在原字符串上匹配每行，只保留锚点前几行的起始位置。
        val recentStarts = IntArray(CONTEXT_LINES + 1)
        var start = 0
        var line = 1
        var anchor = 0
        var excerptStart = 0
        var excerptFirstLine = 1
        while (true) {
            recentStarts[(line - 1) % recentStarts.size] = start
            val end = lineEnd(script, start)
            if (declaration.region(start, end).find()) {
                anchor = line
                excerptFirstLine = (line - CONTEXT_LINES).coerceAtLeast(1)
                excerptStart = recentStarts[(excerptFirstLine - 1) % recentStarts.size]
                break
            }
            if (end == script.length) break
            start = nextLineStart(script, end)
            line++
        }

        return buildString {
            if (anchor > 0) append("anchorLine=").append(anchor).append('\n')
            var offset = excerptStart
            val lastLine = (anchor.coerceAtLeast(1) + CONTEXT_LINES)
            for (number in excerptFirstLine..lastLine) {
                val end = lineEnd(script, offset)
                append(number.toString().padStart(4, ' ')).append(" | ")
                // 压缩后的入口可能只有一行，按剩余空间复制，避免先构造整行。
                val copiedChars = (SNIPPET_CHARS - length).coerceIn(0, end - offset)
                append(script, offset, offset + copiedChars)
                if (length >= SNIPPET_CHARS || end == script.length) break
                append('\n')
                offset = nextLineStart(script, end)
            }
            if (length > SNIPPET_CHARS) setLength(SNIPPET_CHARS)
        }.trimEnd()
    }

    private fun lineEnd(script: String, start: Int): Int {
        var end = start
        while (end < script.length && script[end] != '\r' && script[end] != '\n') end++
        return end
    }

    private fun nextLineStart(script: String, end: Int): Int {
        val start = end + 1
        return if (script[end] == '\r' && start < script.length && script[start] == '\n') start + 1 else start
    }

    private fun compactTag(raw: String?): String {
        val value = raw?.trim().orEmpty()
        if (value.isBlank()) {
            return "runtime"
        }
        return value
            .substringAfterLast('/')
            .substringAfterLast('.')
            .removeSuffix("_bundle")
            .removeSuffix(".toolpkg")
            .ifBlank { value }
    }

    private fun firstNonBlank(vararg values: Any?): String? {
        return values
            .asSequence()
            .mapNotNull { it?.toString()?.trim() }
            .firstOrNull { it.isNotBlank() }
    }
}
