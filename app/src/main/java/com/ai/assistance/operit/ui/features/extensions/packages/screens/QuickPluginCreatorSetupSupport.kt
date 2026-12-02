package com.ai.assistance.operit.ui.features.extensions.packages.screens

import android.content.Context
import android.os.Environment
import com.ai.assistance.operit.R
import com.ai.assistance.operit.core.tools.StringResultData
import com.ai.assistance.operit.core.tools.commands.PlatformCommandExecutor
import com.ai.assistance.operit.core.tools.protocol.ToolResult
import com.ai.assistance.operit.core.tools.runtime.AIToolHandler
import com.ai.assistance.operit.util.AssetCopyUtils
import com.ai.assistance.operit.util.logging.AppLogger
import java.io.File

internal fun runQuickPluginCreatorSetup(context: Context, toolHandler: AIToolHandler): ToolResult {
    return try {
        // 安装器与 APK 同版本，避免候选宿主重新下载稳定分支中的旧安装逻辑。
        val scriptFile = File(Environment.getExternalStorageDirectory(), QUICK_PLUGIN_CREATOR_INSTALL_PATH)
        AssetCopyUtils.copyAssetToFile(context, QUICK_PLUGIN_CREATOR_INSTALL_ASSET, scriptFile, overwrite = true)
        quickPluginCreatorSetupResult(
            result = toolHandler.executeTool(quickPluginCreatorSetupTool(scriptFile.absolutePath)),
            successMessage = context.getString(R.string.quick_plugin_creator_setup_success),
            failureMessage = context.getString(R.string.quick_plugin_creator_setup_failed),
        )
    } catch (error: Exception) {
        AppLogger.e("QuickPluginCreatorSetup", "包创作技能安装失败", error)
        ToolResult(
            toolName = PlatformCommandExecutor.TOOL_NAME,
            success = false,
            result = StringResultData(""),
            error = error.message ?: error.javaClass.simpleName,
        )
    }
}
