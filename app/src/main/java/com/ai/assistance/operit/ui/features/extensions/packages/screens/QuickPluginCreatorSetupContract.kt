package com.ai.assistance.operit.ui.features.extensions.packages.screens

import com.ai.assistance.operit.core.tools.SandboxScriptExecutionResultData
import com.ai.assistance.operit.core.tools.StringResultData
import com.ai.assistance.operit.core.tools.commands.PlatformCommandExecutor
import com.ai.assistance.operit.core.tools.protocol.AITool
import com.ai.assistance.operit.core.tools.protocol.ToolParameter
import com.ai.assistance.operit.core.tools.protocol.ToolResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

internal const val QUICK_PLUGIN_CREATOR_INSTALL_ASSET = "sandboxpackage-dev/scripts/install_or_update.js"
internal const val QUICK_PLUGIN_CREATOR_INSTALL_PATH = "Download/Operit/skills/SandboxPackage_DEV/scripts/install_or_update.js"
internal const val QUICK_PLUGIN_CREATOR_INSTALL_WAIT_MS = 600_000L

/** 安装是宿主内部操作，沿用结构化命令，不再依赖包中已移除的枚举工具。 */
internal fun quickPluginCreatorSetupTool(scriptPath: String): AITool {
    val body = buildJsonObject {
        put("source_path", scriptPath)
        put("script_label", "SandboxPackage_DEV installer")
        put("wait_ms", QUICK_PLUGIN_CREATOR_INSTALL_WAIT_MS)
    }
    val args = buildJsonArray { add("script"); add("run"); add(body.toString()) }
    return AITool(PlatformCommandExecutor.TOOL_NAME, listOf(ToolParameter("args", args.toString())))
}

/** 脚本完成不等于安装完成；失败回执、缺失回执和未校验的资料均不能显示成功。 */
internal fun quickPluginCreatorSetupResult(
    result: ToolResult,
    successMessage: String,
    failureMessage: String,
): ToolResult {
    fun failure(message: String) = result.copy(success = false, error = message)
    if (!result.success) return result
    val execution = result.result as? SandboxScriptExecutionResultData
        ?: return failure("$failureMessage: invalid script execution result")
    if (!execution.success) return failure(execution.error ?: failureMessage)
    val receipt = execution.result as? JsonObject
        ?: return failure("$failureMessage: missing installation receipt")
    if ((receipt["success"] as? JsonPrimitive)?.booleanOrNull != true) {
        return failure((receipt["message"] as? JsonPrimitive)?.contentOrNull ?: failureMessage)
    }
    val data = receipt["data"] as? JsonObject
        ?: return failure("$failureMessage: missing installation details")
    val count = (data["documentation_count"] as? JsonPrimitive)?.intOrNull
    val verified = (data["documentation_verified_count"] as? JsonPrimitive)?.intOrNull
    if (count == null || count <= 0 || verified != count ||
        (data["installation_verified"] as? JsonPrimitive)?.booleanOrNull != true ||
        (data["skill_name"] as? JsonPrimitive)?.contentOrNull != "SandboxPackage_DEV"
    ) return failure("$failureMessage: incomplete installation verification")
    return result.copy(success = true, result = StringResultData(successMessage), error = null)
}
