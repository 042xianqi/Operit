package com.ai.assistance.operit.ui.features.conversation.workspace.text

import com.ai.assistance.operit.core.tools.system.shell.AndroidShellExecutor
import com.ai.assistance.operit.ui.features.conversation.workspace.links.WorkspaceFileOpenException
import com.ai.assistance.operit.ui.features.conversation.workspace.links.WorkspaceFileOpenReason
import com.ai.assistance.operit.util.files.FileUtils
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Base64

/** 采样和正文共用一个输入流，实际读取上限不依赖目录列表中的旧大小。 */
internal fun readWorkspaceTextInput(
    input: InputStream,
    maxBytes: Int = WORKSPACE_TEXT_PREVIEW_LIMIT_BYTES.toInt(),
    checkCancelled: () -> Unit = {},
): String {
    require(maxBytes in 0 until Int.MAX_VALUE)
    val buffered = input.buffered()
    val sample = ByteArray(minOf(512, maxBytes + 1))
    buffered.mark(sample.size)
    var sampled = 0
    while (sampled < sample.size) {
        checkCancelled()
        val count = buffered.read(sample, sampled, sample.size - sampled)
        if (count < 0) break
        if (count == 0) continue
        sampled += count
    }
    if (sampled > maxBytes) throw WorkspaceFileOpenException(WorkspaceFileOpenReason.TOO_LARGE)
    if (!FileUtils.isTextLike(sample.copyOf(sampled))) {
        throw WorkspaceFileOpenException(WorkspaceFileOpenReason.NOT_TEXT)
    }
    buffered.reset()
    val output = ByteArrayOutputStream(minOf(8192, maxBytes))
    val buffer = ByteArray(8192)
    while (true) {
        checkCancelled()
        val count = buffered.read(buffer, 0, minOf(buffer.size, maxBytes - output.size() + 1))
        if (count < 0) break
        if (count == 0) continue
        if (output.size() + count > maxBytes) throw WorkspaceFileOpenException(WorkspaceFileOpenReason.TOO_LARGE)
        output.write(buffer, 0, count)
    }
    return output.toString(Charsets.UTF_8.name())
}

private const val WORKSPACE_TEXT_SHELL_END = "OPERIT_WORKSPACE_TEXT_COMPLETE"

/** 限量读取与编码在同一次高权限进程中完成，管道读取失败必须保留失败状态。 */
internal fun workspaceTextShellCommand(path: String, maxBytes: Int = WORKSPACE_TEXT_PREVIEW_LIMIT_BYTES.toInt()): String {
    require(path.startsWith('/') && '\u0000' !in path)
    require(maxBytes in 0 until Int.MAX_VALUE)
    val quoted = "'" + path.replace("'", "'\"'\"'") + "'"
    return """
        set -o pipefail
        if [ -d $quoted ]; then
            printf '%s\n' 'Path is a directory' >&2
            exit 21
        fi
        if [ -e $quoted ] && [ ! -f $quoted ]; then
            printf '%s\n' 'Path is not a regular file' >&2
            exit 22
        fi
        head -c ${maxBytes + 1} -- $quoted | base64
        operit_read_status=${'$'}?
        [ "${'$'}operit_read_status" -eq 0 ] || exit "${'$'}operit_read_status"
        printf '\n%s\n' '$WORKSPACE_TEXT_SHELL_END'
    """.trimIndent()
}

/** 提交读取前确定后端；真实打开失败不会重放为另一次文件读取。 */
internal suspend fun readAndroidWorkspaceText(
    path: String,
    privileged: Boolean,
    readLocal: () -> String,
    executeShell: suspend (String) -> AndroidShellExecutor.CommandResult,
    checkCancelled: () -> Unit = {},
): String {
    checkCancelled()
    if (!privileged) return readLocal()
    val result = executeShell(workspaceTextShellCommand(path))
    checkCancelled()
    if (!result.success) {
        if (result.exitCode == 21) throw WorkspaceFileOpenException(WorkspaceFileOpenReason.DIRECTORY, result.stderr)
        throw IOException(result.stderr.ifBlank { result.stdout.takeLast(4096).ifBlank { "File read failed: exit ${result.exitCode}" } })
    }
    // 编码消除 Shell 输出收集器对换行和尾部空白的影响。
    val output = result.stdout.trimEnd()
    val end = "\n$WORKSPACE_TEXT_SHELL_END"
    if (!output.endsWith(end)) throw IOException("Incomplete file read response")
    val bytes = Base64.getDecoder().decode(output.removeSuffix(end).filterNot { it.isWhitespace() })
    return bytes.inputStream().use { readWorkspaceTextInput(it, checkCancelled = checkCancelled) }
}
