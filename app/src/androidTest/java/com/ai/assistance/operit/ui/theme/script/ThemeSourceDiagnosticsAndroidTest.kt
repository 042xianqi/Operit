package com.ai.assistance.operit.ui.theme.script

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ai.assistance.operit.core.tools.javascript.QuickJsNativeRuntime
import com.ai.assistance.operit.data.resources.theme.ThemeScriptBundle
import com.ai.assistance.operit.data.theme.script.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ThemeSourceDiagnosticsAndroidTest {
    private val manifest = ThemeScriptManifest(1, "assets/主题 main.js")
    private val input = ThemeScriptContext(mode = "dark", viewport = com.ai.assistance.operit.data.theme.script.ThemeScriptViewport.fromPixels(1080, 1920, 3f, 1f), colors = emptyMap(), settings = ThemeScriptSettings(emptyMap(), emptyMap(), emptyMap(), emptyMap()))
    private fun bundle(source: String) = ThemeScriptBundle(manifest, source, emptyMap())
    private fun failure(action: () -> Unit): ThemeScriptFailure {
        try { action() } catch (failure: ThemeScriptFailure) { return failure }
        throw AssertionError("应返回真实引擎诊断")
    }

    @Test(timeout = 10000) fun compileOnlyNeverRunsTopLevelStatementsOrHostCalls() {
        var calls = 0
        QuickJsNativeRuntime.create(object : QuickJsNativeRuntime.HostBridge {
            override fun onCall(method: String, argsJson: String?): String? { calls++; return null }
        }).use { runtime ->
            runtime.setExecutionLimits(16L * 1024 * 1024, 100)
            assertTrue(runtime.compile("globalThis.executed = true; NativeInterface.call(\"probe\", \"[]\"); while(true){}", "check.js").success)
            assertEquals(0, calls)
            assertEquals("\"undefined\"", runtime.eval("typeof executed").valueJson)
            assertFalse(runtime.compile("const = ;", "bad.js").success)
            assertEquals("42", runtime.eval("6 * 7").valueJson)
        }
        ThemeScriptResolver.checkSyntax("throw new Error('must not run'); while(true){}", manifest.entry)
    }

    @Test fun syntaxErrorsMapToUserLinesIncludingCrLfAndSupplementaryText() {
        val source = "// 中文😀\r\nconst ok = 1;\r\nconst broken = ;\r\n"
        val diagnostic = failure { ThemeScriptResolver.checkSyntax(source, manifest.entry) }.diagnostic
        assertEquals(manifest.entry, diagnostic.file)
        assertEquals(3, diagnostic.line)
        assertEquals(source.indexOf("const broken"), diagnostic.start)
        assertTrue(diagnostic.reason.contains("SyntaxError"))
    }

    @Test fun unfinishedBlockCommentWithChineseReturnsADiagnosticAndCanBeClosed() {
        val source = "\"use strict\";\n\n/* " + "主题编辑😀".repeat(80)
        val diagnostic = failure { ThemeScriptResolver.checkSyntax(source, manifest.entry) }.diagnostic
        assertEquals(manifest.entry, diagnostic.file)
        assertEquals(3, diagnostic.line)
        assertTrue(diagnostic.reason.contains("unexpected end of comment"))
        ThemeScriptResolver.checkSyntax(source + "*/\nmodule.exports = {};", manifest.entry)
    }

    @Test fun diagnosticPreviewKeepsCompleteUtf8Characters() {
        val file = "assets/主题😀.js"
        QuickJsNativeRuntime.create(object : QuickJsNativeRuntime.HostBridge {
            override fun onCall(method: String, argsJson: String?): String? = error("编译不应调用宿主")
        }).use { runtime ->
            for (character in listOf("é", "文", "😀")) {
                val prefix = "/*  "
                val source = prefix + character.repeat(160)
                val result = runtime.compile(source, file)
                assertFalse(result.success)
                assertTrue(result.errorMessage.orEmpty().contains("unexpected end of comment"))
                val details = JSONObject(requireNotNull(result.errorDetailsJson))
                val kept = (240 - prefix.length - "...".length) / character.toByteArray().size
                assertEquals(prefix + character.repeat(kept) + "...", details.getString("scriptPreview"))
                assertEquals(file, details.getString("evalFileName"))
            }
        }
    }

    @Test fun unicodeAndNullCodeUnitsSurviveHostCallsAndErrors() {
        val text = "正文😀\u0000结尾"
        val reply = "回复🎉\u0000保留"
        val functionName = "回显😀\u0000函数"
        val methodName = "回显😀\u0000宿主"
        QuickJsNativeRuntime.create(object : QuickJsNativeRuntime.HostBridge {
            override fun onCall(method: String, argsJson: String?): String {
                assertEquals(methodName, method)
                assertEquals(text, JSONArray(requireNotNull(argsJson)).getString(0))
                return reply
            }
        }).use { runtime ->
            val definition = """
                globalThis[${JSONObject.quote(functionName)}] = function(value) {
                    return NativeInterface.__call(${JSONObject.quote(methodName)}, JSON.stringify([value]));
                };
            """.trimIndent()
            assertTrue(runtime.eval(definition, manifest.entry).success)
            val value = runtime.callFunction(functionName, JSONArray().put(text).toString(), manifest.entry)
            assertTrue(value.errorMessage, value.success)
            assertEquals(reply, JSONArray("[${value.valueJson}]").getString(0))

            val error = runtime.eval("throw new Error(${JSONObject.quote(text)});", manifest.entry)
            assertFalse(error.success)
            assertEquals("Error: $text", error.errorMessage)
        }
    }

    @Test fun moduleAndRenderExceptionsMapTheirOwnFrames() = runBlocking {
        val topLevel = "// 第一行\nthrow new Error('module failed');\nmodule.exports = {};"
        val moduleFailure = failure { runBlocking { ThemeScriptResolver.resolve(bundle(topLevel), input) } }.diagnostic
        assertEquals(2, moduleFailure.line)
        assertEquals(topLevel.indexOf("throw"), moduleFailure.start)
        val render = "module.exports = { apiVersion:1, render(context) {\n  const value = 1;\n  throw new Error('render failed');\n}};"
        val renderFailure = failure { runBlocking { ThemeScriptResolver.resolve(bundle(render), input) } }.diagnostic
        assertEquals(3, renderFailure.line)
        assertEquals(render.indexOf("  throw"), renderFailure.start)
    }

    @Test fun generatedAppearanceReportsPathWithoutInventingSourceCoordinates() = runBlocking {
        val source = "module.exports={apiVersion:1,render(){return {apiVersion:1,surfaces:{composer:{strokeWidth:30}}}}};"
        val diagnostic = failure { runBlocking { ThemeScriptResolver.resolve(bundle(source), input) } }.diagnostic
        assertEquals(listOf("surfaces", "composer", "strokeWidth"), diagnostic.path)
        assertNull(diagnostic.start)
        assertNull(diagnostic.line)
        assertTrue(diagnostic.reason.contains("0..16"))
        assertTrue(diagnostic.file.endsWith("render(context)"))
    }

    @Test fun generatedDecoratorReportsItsRuleAndField() = runBlocking {
        val source = """
            module.exports = {
                apiVersion: 1, render(context) { return context.appearance; },
                message: { textDecorators() {
                    return [{ name: "dialogue", type: "aiMessage", match: /a(?=b)/, style: { color: "#123456" } }];
                } }
            };
        """.trimIndent()
        val diagnostic = failure { runBlocking { ThemeScriptResolver.resolve(bundle(source), input) } }.diagnostic
        assertEquals(listOf("dialogue", "match"), diagnostic.path)
        assertNull(diagnostic.line)
        assertTrue(diagnostic.file.endsWith("message.textDecorators(context)"))
    }

    @Test fun compileProductsAreReleasedAndDoNotAccumulateRuntimeState() {
        QuickJsNativeRuntime.create(object : QuickJsNativeRuntime.HostBridge {
            override fun onCall(method: String, argsJson: String?): String? = error("不允许原生调用")
        }).use { runtime ->
            runtime.setExecutionLimits(16L * 1024 * 1024, 100)
            repeat(200) { assertTrue(runtime.compile("function render() { return '" + "x".repeat(1000) + "'; }", "check.js").success) }
            assertEquals("\"undefined\"", runtime.eval("typeof render").valueJson)
            assertEquals("42", runtime.eval("42").valueJson)
        }
    }
}
