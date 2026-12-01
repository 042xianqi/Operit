package com.ai.assistance.operit.ui.theme.script

import com.ai.assistance.operit.core.tools.javascript.QuickJsNativeRuntime
import com.ai.assistance.operit.data.theme.script.forMode
import com.ai.assistance.operit.data.theme.script.ThemeScriptAppearance
import com.ai.assistance.operit.data.theme.script.ThemeScriptContext
import com.ai.assistance.operit.data.theme.script.ThemeScriptContract
import com.ai.assistance.operit.data.theme.script.ThemeResourceLimit
import com.ai.assistance.operit.data.theme.script.authoring.ThemeContractException
import com.ai.assistance.operit.data.theme.script.authoring.ThemeSourceDiagnostic
import com.ai.assistance.operit.data.resources.theme.ThemeScriptBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString

/** 独立实例只计算外观数据；工具引擎、Java 桥和异步作业不参与主题求值。 */
object ThemeScriptResolver {
    private fun runtime(): QuickJsNativeRuntime = QuickJsNativeRuntime.create(object : QuickJsNativeRuntime.HostBridge {
        override fun onCall(method: String, argsJson: String?): String? = error("Theme scripts do not expose native host calls")
    }).apply { setExecutionLimits(memoryBytes = 16L * 1024 * 1024, timeoutMs = 100) }

    /** 编辑时只编译 CommonJS 函数体，顶层语句与 render 均不会运行。 */
    fun checkSyntax(source: String, file: String) {
        ThemeResourceLimit.SourceBytes.check(source.toByteArray(Charsets.UTF_8).size.toLong(), resource = file)
        if (source.isBlank()) throw ThemeScriptFailure(ThemeSourceDiagnostic(file, "Theme script is empty", start = 0, end = source.length, line = 1, column = 1))
        val program = ThemeScriptProgram.commonJs(source, file)
        runtime().use { program.requireSuccess(it.compile(program.script, file), compiling = true) }
    }

    suspend fun resolve(bundle: ThemeScriptBundle, context: ThemeScriptContext): ThemeScriptAppearance =
        withContext(Dispatchers.Default) {
            runtime().use { runtime ->
                ThemeScriptContract.validate(bundle.manifest)
                ThemeResourceLimit.SourceBytes.check(bundle.source.toByteArray(Charsets.UTF_8).size.toLong(), resource = bundle.manifest.entry)
                val input = context.copy(appearance = bundle.manifest.appearance.forMode(context.mode))
                val encoded = ThemeScriptContract.json.encodeToString(input)
                val prefix = """
                    "use strict";
                    Object.defineProperty(globalThis, "NativeInterface", {
                      value: undefined, writable: false, configurable: false
                    });
                    globalThis.__okthemeRender = (function () {
                      const freezeObject = Object.freeze;
                      const isFrozen = Object.isFrozen;
                      const keys = Object.keys;
                      function freeze(value) {
                        if (value && typeof value === "object" && !isFrozen(value)) {
                          keys(value).forEach(function (key) { freeze(value[key]); });
                          freezeObject(value);
                        }
                        return value;
                      }
                      const input = freeze($encoded);
                      const module = { exports: {} };
                      (function (module, exports) {
                        "use strict";
                """.trimIndent() + "\n"
                val suffix = "\n" + """
                      })(module, module.exports);
                      const theme = module.exports;
                      if (!theme || theme.apiVersion !== 1 || typeof theme.render !== "function") {
                        throw new Error("Expected module.exports = { apiVersion: 1, render(context) }");
                      }
                      return function () {
                        const result = theme.render(input);
                        if (!result || typeof result !== "object" || typeof result.then === "function") {
                          throw new Error("Theme render must return a synchronous appearance object");
                        }
                        return result;
                      };
                    })();
                """.trimIndent()
                val program = ThemeScriptProgram(bundle.source, bundle.manifest.entry, prefix, suffix)
                program.requireSuccess(runtime.eval(program.script, bundle.manifest.entry))
                val result = runtime.callFunction("__okthemeRender", "[]", "oktheme.render")
                program.requireSuccess(result)
                try {
                    ThemeScriptContract.decodeResult(requireNotNull(result.valueJson), bundle.manifest).forMode(context.mode)
                } catch (failure: ThemeContractException) {
                    // 计算结果并非源码字面量，字段路径可确定，但不能杜撰返回值的源码行列。
                    throw ThemeScriptFailure(ThemeSourceDiagnostic("${bundle.manifest.entry} → render(context)", failure.reason, failure.path))
                }
            }
        }
}