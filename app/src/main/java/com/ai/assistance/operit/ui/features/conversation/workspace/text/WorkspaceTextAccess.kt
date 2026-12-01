package com.ai.assistance.operit.ui.features.conversation.workspace.text

import android.content.Context
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import com.ai.assistance.operit.core.tools.FileContentData
import com.ai.assistance.operit.core.tools.FileExistsData
import com.ai.assistance.operit.core.tools.permissions.PermissionCapabilityResolver
import com.ai.assistance.operit.core.tools.protocol.AITool
import com.ai.assistance.operit.core.tools.protocol.ToolParameter
import com.ai.assistance.operit.core.tools.runtime.AIToolHandler
import com.ai.assistance.operit.core.tools.system.shell.AndroidShellExecutor
import com.ai.assistance.operit.ui.features.conversation.workspace.browser.workspaceEnvironment
import com.ai.assistance.operit.ui.features.conversation.workspace.links.WorkspaceFileOpenException
import com.ai.assistance.operit.ui.features.conversation.workspace.links.WorkspaceFileOpenReason
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Android 文本直接打开；远程和授权目录继续使用原文件工具。 */
internal suspend fun readWorkspaceTextFile(context: Context, path: String, environment: String?): String = withContext(Dispatchers.IO) {
    val env = workspaceEnvironment(environment)
    if (env == "android") {
        require(path.startsWith('/') && '\u0000' !in path)
        val execution = currentCoroutineContext()
        // 可读性只用于提交前选择访问身份，避免普通共享存储也经高权限 Shell 中转。
        val privileged = !File(path).canRead() && PermissionCapabilityResolver.shellSnapshot(context).hasPrivilegedShell
        readAndroidWorkspaceText(path, privileged,
            readLocal = {
                readLocalWorkspaceTextFile(path) { execution.ensureActive() }
            },
            // Base64 与换行需要额外空间，不能使用终端普通输出的 256 KiB 截断上限。
            executeShell = { command -> AndroidShellExecutor.executeToolShellCommand(command, 30_000L, 16 * 1024 * 1024) },
            checkCancelled = { execution.ensureActive() },
        )
    } else {
        val handler = AIToolHandler.getInstance(context.applicationContext)
        val parameters = listOf(ToolParameter("path", path), ToolParameter("environment", env))
        val exists = handler.executeTool(AITool("file_exists", parameters))
        check(exists.success) { exists.error.orEmpty() }
        val info = exists.result
        check(info is FileExistsData)
        if (!info.exists) throw WorkspaceFileOpenException(WorkspaceFileOpenReason.MISSING)
        if (info.isDirectory) throw WorkspaceFileOpenException(WorkspaceFileOpenReason.DIRECTORY)
        if (info.size !in 0L..WORKSPACE_TEXT_PREVIEW_LIMIT_BYTES) throw WorkspaceFileOpenException(WorkspaceFileOpenReason.TOO_LARGE)
        val read = handler.executeTool(AITool("read_file_full", parameters + ToolParameter("text_only", "true")))
        check(read.success) { read.error.orEmpty() }
        val content = read.result
        check(content is FileContentData)
        content.content
    }
}

/** 打开成功后仅检查同一描述符，路径被移动也不会读到另一个文件。 */
internal fun readLocalWorkspaceTextFile(path: String, checkCancelled: () -> Unit = {}): String {
    checkCancelled()
    return try {
        val descriptor = Os.open(path, OsConstants.O_RDONLY or OsConstants.O_CLOEXEC or OsConstants.O_NONBLOCK, 0)
        try {
            val info = Os.fstat(descriptor)
            if (OsConstants.S_ISDIR(info.st_mode)) throw WorkspaceFileOpenException(WorkspaceFileOpenReason.DIRECTORY)
            if (!OsConstants.S_ISREG(info.st_mode)) throw WorkspaceFileOpenException(WorkspaceFileOpenReason.READ_FAILED)
            if (info.st_size > WORKSPACE_TEXT_PREVIEW_LIMIT_BYTES) throw WorkspaceFileOpenException(WorkspaceFileOpenReason.TOO_LARGE)
            FileInputStream(descriptor).use { input ->
                readWorkspaceTextInput(input, checkCancelled = checkCancelled)
            }
        } finally {
            // Android 的 FileInputStream(FileDescriptor) 不拥有原描述符，必须显式释放。
            Os.close(descriptor)
        }
    } catch (failure: ErrnoException) {
        val reason = when (failure.errno) {
            OsConstants.ENOENT, OsConstants.ENOTDIR -> WorkspaceFileOpenReason.MISSING
            OsConstants.EACCES, OsConstants.EPERM -> WorkspaceFileOpenReason.PERMISSION
            else -> WorkspaceFileOpenReason.READ_FAILED
        }
        throw WorkspaceFileOpenException(reason, failure.message).apply { initCause(failure) }
    }
}
