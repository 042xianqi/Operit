package com.ai.assistance.operit.ui.features.conversation.workspace

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceBackupStreamAndroidTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val backups = WorkspaceBackupManager(context)

    @Test
    fun restoresLegacyFlatObjectAsRawBytes() = runBlocking {
        withWorkspace { workspace ->
            val expected = ByteArray(256 * 1024 + 1) { (it * 37).toByte() }
            val hash = sha256(expected)
            val fixture = seedRestore(workspace, hash)
            workspace.resolve(".backup/objects/$hash").writeBytes(expected)

            backups.syncState(workspace.path, 10L)

            assertArrayEquals(expected, fixture.target.readBytes())
            assertFalse(fixture.currentOnly.exists())
            assertFalse(fixture.restorePoint.exists())
            assertTrue(fixture.currentState.readText().contains(hash))
        }
    }

    @Test
    fun missingObjectPreservesWorkspaceAndRestorePoint() = runBlocking {
        withWorkspace { workspace ->
            val fixture = seedRestore(workspace, sha256(byteArrayOf(1, 2, 3)))
            val failure = runCatching { backups.syncState(workspace.path, 10L) }.exceptionOrNull()

            assertTrue(failure is FileNotFoundException)
            assertRestoreStillAvailable(fixture)
        }
    }

    @Test
    fun corruptObjectPreservesWorkspaceAndCleansStagingFile() = runBlocking {
        withWorkspace { workspace ->
            val hash = sha256(byteArrayOf(1, 2, 3))
            val fixture = seedRestore(workspace, hash)
            workspace.resolve(".backup/objects/${hash.take(2)}").mkdirs()
            workspace.resolve(".backup/objects/${hash.take(2)}/$hash").writeBytes(byteArrayOf(1, 2))
            val before = restoreTempFiles()

            val failure = runCatching { backups.syncState(workspace.path, 10L) }.exceptionOrNull()

            assertTrue(failure is IOException)
            assertTrue(failure?.message.orEmpty().contains("checksum"))
            assertRestoreStillAvailable(fixture)
            assertEquals(before, restoreTempFiles())
        }
    }

    private data class RestoreFixture(
        val target: File,
        val currentOnly: File,
        val currentState: File,
        val restorePoint: File,
        val originalState: String,
    )

    private fun seedRestore(workspace: File, targetHash: String): RestoreFixture {
        val target = workspace.resolve("sample.txt").apply { writeText("current") }
        val currentOnly = workspace.resolve("current-only.txt").apply { writeText("keep until restored") }
        workspace.resolve(".backup/objects").mkdirs()
        val chat = workspace.resolve(".backup/chats/__default__").apply { mkdirs() }
        val state = """{"timestamp":30,"files":{"sample.txt":"${sha256(target.readBytes())}","current-only.txt":"${sha256(currentOnly.readBytes())}"}}"""
        val currentState = chat.resolve("current_state.json").apply { writeText(state) }
        val restorePoint = chat.resolve("20.json").apply {
            writeText("""{"timestamp":20,"files":{"sample.txt":"$targetHash"}}""")
        }
        return RestoreFixture(target, currentOnly, currentState, restorePoint, state)
    }

    private fun assertRestoreStillAvailable(fixture: RestoreFixture) {
        assertEquals("current", fixture.target.readText())
        assertEquals("keep until restored", fixture.currentOnly.readText())
        assertEquals(fixture.originalState, fixture.currentState.readText())
        assertTrue(fixture.restorePoint.isFile)
    }

    private fun restoreTempFiles(): Set<String> {
        val files = context.cacheDir.list()
        assertNotNull(files)
        return checkNotNull(files).filter { it.startsWith("workspace-restore-") }.toSet()
    }

    private suspend fun withWorkspace(test: suspend (File) -> Unit) {
        val workspace = File.createTempFile("backup-stream-", ".dir", context.cacheDir)
        try {
            assertTrue(workspace.delete() && workspace.mkdir())
            test(workspace)
        } finally {
            workspace.deleteRecursively()
        }
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }
}
