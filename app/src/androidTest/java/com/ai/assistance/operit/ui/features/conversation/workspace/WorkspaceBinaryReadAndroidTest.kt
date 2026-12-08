package com.ai.assistance.operit.ui.features.conversation.workspace

import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.core.files.transfer.BinaryFileIo
import com.ai.assistance.operit.core.tools.BinaryFileContentData
import com.ai.assistance.operit.core.tools.builtin.filesystem.StandardFileSystemTools
import com.ai.assistance.operit.core.tools.protocol.AITool
import com.ai.assistance.operit.core.tools.protocol.ToolParameter
import java.io.File
import java.io.RandomAccessFile
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceBinaryReadAndroidTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val tools = StandardFileSystemTools(context)

    @Test
    fun androidPathAndContentUriReturnTheSameUnwrappedBase64() = runBlocking(Dispatchers.IO) {
        val file = File.createTempFile("binary-read-", ".bin", context.cacheDir)
        try {
            val bytes = ByteArray(16_385) { it.toByte() }
            file.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            for ((path, environment) in listOf(file.absolutePath to "android", uri.toString() to "repo:test")) {
                val result = tools.readFileBinary(readTool(path, environment))
                assertTrue(result.error, result.success)
                val content = result.result as BinaryFileContentData
                assertEquals(path, content.path)
                assertEquals(environment, content.env)
                assertEquals(bytes.size.toLong(), content.size)
                assertEquals(Base64.getEncoder().encodeToString(bytes), content.contentBase64)
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun fileAboveInlineLimitReturnsFailureAndCanStillBeStreamed() = runBlocking(Dispatchers.IO) {
        val file = File.createTempFile("binary-large-", ".bin", context.cacheDir)
        val copy = File.createTempFile("binary-copy-", ".bin", context.cacheDir)
        try {
            val size = BinaryFileIo.MAX_INLINE_BYTES + 1L
            RandomAccessFile(file, "rw").use { it.setLength(size) }
            val result = tools.readFileBinary(readTool(file.absolutePath, "android"))
            assertFalse(result.success)
            assertTrue(result.error.orEmpty().contains("limit"))
            tools.openBinaryInput(file.absolutePath, "android").use { source ->
                tools.writeBinaryFrom(copy.absolutePath, "android", source.stream)
            }
            assertEquals(size, copy.length())
        } finally {
            file.delete()
            copy.delete()
        }
    }

    private fun readTool(path: String, environment: String) = AITool(
        "read_file_binary", listOf(ToolParameter("path", path), ToolParameter("environment", environment)),
    )
}
