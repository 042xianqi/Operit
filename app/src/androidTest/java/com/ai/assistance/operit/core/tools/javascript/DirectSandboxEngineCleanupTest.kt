package com.ai.assistance.operit.core.tools.javascript

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.core.tools.SandboxScriptExecutionResultData
import com.ai.assistance.operit.core.tools.builtin.settings.StandardSoftwareSettingsModifyTools
import com.ai.assistance.operit.core.tools.protocol.AITool
import com.ai.assistance.operit.core.tools.protocol.ToolParameter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DirectSandboxEngineCleanupTest {
    @Test(timeout = 30_000)
    fun repeatedDirectExecutionsReleaseEngineAndTimerThreads() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val tools = StandardSoftwareSettingsModifyTools(context)
        val existing = engineThreads().toSet()
        repeat(3) {
            val result = tools.executeSandboxScriptDirect(
                AITool(
                    name = "execute_sandbox_script",
                    parameters = listOf(
                        ToolParameter("source_code", "setInterval(function() {}, 60000); return 123;"),
                        ToolParameter("wait_ms", "5000")
                    )
                )
            )
            assertTrue(result.error, result.success)
            val payload = result.result as SandboxScriptExecutionResultData
            assertEquals("123", payload.result.toString())
        }
        val newThreads = engineThreads().filterNot(existing::contains)
        newThreads.forEach { it.join(1000) }
        assertTrue("沙箱退出后仍有引擎线程 ${newThreads.filter { it.isAlive }.map { it.name }}", newThreads.none { it.isAlive })
    }

    private fun engineThreads(): List<Thread> = Thread.getAllStackTraces().keys.filter {
        it.name in setOf("OperitQuickJsEngine", "OperitQuickJsRuntime", "QuickJsNativeTimer")
    }
}
