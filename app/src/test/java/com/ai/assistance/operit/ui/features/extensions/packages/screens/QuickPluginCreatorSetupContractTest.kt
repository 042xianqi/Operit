package com.ai.assistance.operit.ui.features.extensions.packages.screens

import com.ai.assistance.operit.core.tools.SandboxScriptExecutionResultData
import com.ai.assistance.operit.core.tools.StringResultData
import com.ai.assistance.operit.core.tools.commands.PlatformCommandRegistry
import com.ai.assistance.operit.core.tools.commands.PlatformCommandRequest
import com.ai.assistance.operit.core.tools.protocol.ToolResult
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class QuickPluginCreatorSetupContractTest {
    private fun execution(receipt: JsonElement?, success: Boolean = true, error: String? = null) = ToolResult(
        "execute_sandbox_script_direct", true,
        SandboxScriptExecutionResultData(success, "/test/install.js", "script", startedAtMs = 0, finishedAtMs = 1,
            durationMs = 1, result = receipt, error = error),
    )
    private fun receipt(count: Int = 47, verified: Int = count, complete: Boolean = true, skill: String = "SandboxPackage_DEV") = buildJsonObject {
        put("success", true)
        putJsonObject("data") {
            put("skill_name", skill)
            put("documentation_count", count)
            put("documentation_verified_count", verified)
            put("installation_verified", complete)
        }
    }
    private fun normalize(result: ToolResult) = quickPluginCreatorSetupResult(result, "已安装", "安装失败")

    @Test fun commandUsesCurrentHostRouteAndPreservesTheWholeSourcePath() {
        val path = "/sdcard/Download/含 空格/脚本\".js"
        val tool = quickPluginCreatorSetupTool(path)
        assertEquals("execute_cli_command", tool.name)
        val request = PlatformCommandRegistry.parse(PlatformCommandRegistry.parseArgsJson(tool.parameters.single().value))
            as PlatformCommandRequest.Invoke
        assertEquals("execute_sandbox_script_direct", request.toolName)
        assertEquals(path, request.parameters["source_path"])
        assertEquals("600000", request.parameters["wait_ms"])
    }

    @Test fun preservesHostToolFailure() {
        val failure = ToolResult("execute_cli_command", false, StringResultData(""), "permission denied")
        assertSame(failure, normalize(failure))
    }

    @Test fun runtimeFailureCannotBecomeInstallationSuccess() {
        val result = normalize(execution(null, success = false, error = "timeout"))
        assertFalse(result.success)
        assertEquals("timeout", result.error)
    }

    @Test fun normalScriptCompletionWithFailedBusinessReceiptRemainsAFailure() {
        val result = normalize(execution(buildJsonObject { put("success", false); put("message", "HTTP 404: module.md") }))
        assertFalse(result.success)
        assertEquals("HTTP 404: module.md", result.error)
    }

    @Test fun rejectsMissingInvalidOrUnverifiedReceipts() {
        val invalid = listOf(null, JsonPrimitive("done"), buildJsonObject { put("success", true) },
            receipt(count = 0), receipt(verified = 46), receipt(complete = false), receipt(skill = "Other"))
        invalid.forEach { assertFalse(normalize(execution(it)).success) }
        assertFalse(normalize(ToolResult("execute_cli_command", true, StringResultData("done"))).success)
    }

    @Test fun acceptsVerifiedInstallationAndUsesTheLocalizedSuccessMessage() {
        val result = normalize(execution(receipt()))
        assertTrue(result.success)
        assertEquals("已安装", (result.result as StringResultData).value)
        assertNull(result.error)
    }
}
