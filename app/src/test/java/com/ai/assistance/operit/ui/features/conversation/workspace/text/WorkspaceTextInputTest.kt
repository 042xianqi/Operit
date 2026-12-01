package com.ai.assistance.operit.ui.features.conversation.workspace.text

import com.ai.assistance.operit.core.tools.system.shell.AndroidShellExecutor.CommandResult
import com.ai.assistance.operit.ui.features.conversation.workspace.links.WorkspaceFileOpenException
import com.ai.assistance.operit.ui.features.conversation.workspace.links.WorkspaceFileOpenReason
import com.ai.assistance.operit.ui.features.conversation.workspace.links.workspaceFileOpenReason
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class WorkspaceTextInputTest {
    @Test
    fun localReadRunsOnceWithoutSubmittingShellCommands() = runBlocking {
        var localCalls = 0
        var shellCalls = 0
        val source = "\n中文😀\r\n  tail\t \n\n"
        val output = readAndroidWorkspaceText("/sdcard/example.txt", false,
            readLocal = { localCalls++; readWorkspaceTextInput(source.byteInputStream()) },
            executeShell = { shellCalls++; error("可直接读取的文件不能调用 Shell") },
        )
        assertEquals(source, output)
        assertEquals(1, localCalls)
        assertEquals(0, shellCalls)
    }

    @Test
    fun failedLocalReadIsNotReplayedThroughAnotherBackend() = runBlocking {
        val failure = IOException("Permission denied")
        try {
            readAndroidWorkspaceText("/sdcard/example.txt", false,
                readLocal = { throw failure }, executeShell = { error("失败不能切换身份重放") })
            fail("读取失败应保留原异常")
        } catch (actual: IOException) {
            assertSame(failure, actual)
        }
    }

    @Test
    fun samplingAndBodyWorkWithShortReadsAndPreserveWhitespace() {
        val source = "\n中文😀\r\n  tab\t \n\n"
        val input = object : ByteArrayInputStream(source.toByteArray()) {
            override fun read(bytes: ByteArray, offset: Int, length: Int): Int =
                super.read(bytes, offset, minOf(length, 1))
        }
        assertEquals(source, input.use { readWorkspaceTextInput(it) })
    }

    @Test
    fun emptyAndExactByteLimitAreAcceptedAndTheNextByteIsRejected() {
        for (length in listOf(0, 1, 4096)) {
            val text = "a".repeat(length)
            assertEquals(text, readWorkspaceTextInput(text.byteInputStream(), 4096))
        }
        expectReason(WorkspaceFileOpenReason.TOO_LARGE) {
            readWorkspaceTextInput("a".repeat(4097).byteInputStream(), 4096)
        }
        // 多字节文本按字节限制，不能用字符数代替文件大小。
        assertEquals("中文", readWorkspaceTextInput("中文".byteInputStream(), 6))
        expectReason(WorkspaceFileOpenReason.TOO_LARGE) {
            readWorkspaceTextInput("中文".byteInputStream(), 5)
        }
    }

    @Test
    fun binarySamplesAreRejected() {
        expectReason(WorkspaceFileOpenReason.NOT_TEXT) {
            readWorkspaceTextInput(ByteArray(512).inputStream())
        }
    }

    @Test
    fun cancellationInterruptsTheRead() {
        val failure = CancellationException("已取消")
        try {
            readWorkspaceTextInput("source".byteInputStream(), checkCancelled = { throw failure })
            fail("取消不能变成成功结果")
        } catch (actual: CancellationException) {
            assertSame(failure, actual)
        }
    }

    @Test
    fun privilegedReadUsesOneCommandAndQuotesTheWholeFileName() = runBlocking {
        requireBash()
        val directory = Files.createTempDirectory("workspace-text-shell").toFile()
        try {
            val file = File(directory, "quote's \$(touch unexpected) ; 中文.txt")
            val text = "\n首行\r\n'\"\\\t \n\n"
            file.writeText(text)
            var calls = 0
            val result = readAndroidWorkspaceText(file.path, true,
                readLocal = { error("后端已确定，不能重复读取") },
                executeShell = { command -> calls++; execute(command, directory) },
            )
            assertEquals(text, result)
            assertEquals(1, calls)
            assertFalse(File(directory, "unexpected").exists())
            file.writeText("")
            assertEquals("", readAndroidWorkspaceText(file.path, true,
                readLocal = { error("不能本地重读") }, executeShell = { execute(it) }))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun privilegedDeletionReturnsMissingInsteadOfAnEmptySuccessfulDocument() = runBlocking {
        requireBash()
        val file = Files.createTempFile("workspace-deleted", ".txt").toFile()
        assertTrue(file.delete())
        try {
            readAndroidWorkspaceText(file.path, true,
                readLocal = { error("不能重读缺失文件") }, executeShell = { execute(it) })
            fail("不存在的文件不能读成空文档")
        } catch (failure: IOException) {
            assertEquals(WorkspaceFileOpenReason.MISSING, workspaceFileOpenReason(failure))
        }
    }

    @Test
    fun privilegedDirectoryAndOversizedFileReturnSpecificFailures() = runBlocking {
        requireBash()
        val directory = Files.createTempDirectory("workspace-large-text").toFile()
        try {
            val dirResult = execute(workspaceTextShellCommand(directory.path))
            assertEquals(21, dirResult.exitCode)
            val file = File(directory, "large.txt")
            file.writeText("a".repeat(WORKSPACE_TEXT_PREVIEW_LIMIT_BYTES.toInt() + 1))
            try {
                readAndroidWorkspaceText(file.path, true,
                    readLocal = { error("不能重复读取超限文件") }, executeShell = { execute(it) })
                fail("实际字节上限不能被绕过")
            } catch (failure: WorkspaceFileOpenException) {
                assertEquals(WorkspaceFileOpenReason.TOO_LARGE, failure.reason)
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun truncatedShellOutputIsNeverAccepted() = runBlocking {
        try {
            readAndroidWorkspaceText("/sdcard/example.txt", true,
                readLocal = { error("不能切换后端") },
                executeShell = { CommandResult(true, "c291cmNl", exitCode = 0) })
            fail("缺失完成标记的输出不能当成全文")
        } catch (failure: IOException) {
            assertTrue(failure.message.orEmpty().contains("Incomplete"))
        }
    }

    private fun expectReason(reason: WorkspaceFileOpenReason, read: () -> Unit) {
        try {
            read()
            fail("应该返回 $reason")
        } catch (failure: WorkspaceFileOpenException) {
            assertEquals(reason, failure.reason)
        }
    }

    private fun requireBash() {
        assumeTrue(File("/bin/bash").canExecute())
    }

    private fun execute(command: String, directory: File? = null): CommandResult {
        // 合并管道模拟 Root 的输出收集，失败诊断必须保留在返回结果中。
        val process = ProcessBuilder("/bin/bash", "-c", command).directory(directory).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        val exit = process.waitFor()
        return CommandResult(exit == 0, output, exitCode = exit)
    }
}
