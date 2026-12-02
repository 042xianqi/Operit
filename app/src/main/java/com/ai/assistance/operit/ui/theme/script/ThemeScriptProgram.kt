package com.ai.assistance.operit.ui.theme.script

import com.ai.assistance.operit.core.tools.javascript.QuickJsNativeRuntime
import com.ai.assistance.operit.data.theme.script.authoring.ThemeSourceDiagnostic
import kotlinx.serialization.json.*

class ThemeScriptFailure(val diagnostic: ThemeSourceDiagnostic) : IllegalStateException(buildString {
    append(diagnostic.file)
    diagnostic.line?.let { append(':').append(it) }
    diagnostic.column?.let { append(':').append(it) }
    append(": ").append(diagnostic.reason)
})

/** 包装前缀与用户源码独立拼接，行号依据实际前缀计算，不使用猜测的固定偏移。 */
internal class ThemeScriptProgram(val source: String, val file: String, private val prefix: String, suffix: String) {
    val script = prefix + source + suffix
    private val prefixLines = prefix.count { it == '\n' }
    private val lineStarts = listOf(0) + Regex("\\r\\n|[\\r\\n\\u2028\\u2029]").findAll(source).map { it.range.last + 1 }.toList()

    fun requireSuccess(result: QuickJsNativeRuntime.EvalResult, compiling: Boolean = false) {
        if (result.success) return
        val frames = Regex("(?:^|[\\s(])${Regex.escape(file)}:(\\d+)(?::(\\d+))?").findAll(result.errorStack.orEmpty())
        val frame = frames.firstOrNull { match ->
            val line = match.groupValues[1].toIntOrNull()?.minus(prefixLines)
            line != null && line in 1..(lineStarts.size + if (compiling) 1 else 0)
        }
        val details = result.errorDetailsJson?.let { Json.parseToJsonElement(it).jsonObject }
        val engineLine = frame?.groupValues?.get(1)?.toIntOrNull()
            ?: details?.takeIf { it["exceptionFileName"]?.jsonPrimitive?.contentOrNull == file }?.get("exceptionLineNumber")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
        val relativeLine = engineLine?.minus(prefixLines)
        val atEnd = compiling && relativeLine == lineStarts.size + 1
        val line = if (atEnd) lineStarts.size else relativeLine?.takeIf { it in 1..lineStarts.size }
        // 引擎没有列号时只定位整行，返回对象校验和包装器错误不冒充用户源码位置。
        val column = frame?.groupValues?.get(2)?.toIntOrNull()?.takeIf { line != null && it > 0 }
        val start = if (atEnd) source.length else line?.let { lineStarts[it - 1] }
        val end = line?.let { if (it < lineStarts.size) lineStarts[it] else source.length }
        throw ThemeScriptFailure(ThemeSourceDiagnostic(file, result.errorMessage.orEmpty().take(4096), start = start, end = end, line = line, column = column))
    }

    companion object {
        fun commonJs(source: String, file: String) = ThemeScriptProgram(source, file, "(function(module, exports) {\n\"use strict\";\n", "\n});")
    }
}