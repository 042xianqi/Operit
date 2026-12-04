package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.data.preferences.ThemePreferenceValues
import com.ai.assistance.operit.data.preferences.UserPreferencesManager
import com.ai.assistance.operit.data.preferences.layout.ChatLayoutSettings
import com.ai.assistance.operit.ui.features.management.settings.screens.theme.ThemeEditorSession
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ThemeStudioDraftStateTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun draftFile(key: String): File {
        val id = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(context.filesDir, "theme-studio/draft_$id.zip")
    }

    private fun withProject(key: String = "source-draft-${UUID.randomUUID()}", action: (ThemeStudioState, () -> ThemeStudioState) -> Unit) {
        val role = ThemeEditorSession(UserPreferencesManager.getInstance(context),
            ThemePreferenceValues.defaultVisual().withString("input_style", "classic"), "", ChatLayoutSettings())
        fun reopen(): ThemeStudioState = ThemeStudioState(context, role, key, "草稿测试").also {
            runBlocking { it.load() }
            assertNotNull(it.error, it.project)
        }
        try { action(reopen(), ::reopen) }
        finally {
            role.dispose()
            draftFile(key).delete()
        }
    }

    @Test fun invalidJsonCanBeSavedReopenedAndEditedWithoutUpdatingTheProject() = withProject { state, reopen ->
        val original = state.bundle
        val text = "{\n  \"未完成👋\": "
        state.setSource(text)
        assertTrue(state.hasChanges)
        assertTrue(runBlocking { state.saveProjectDraft() })
        assertSame(original, state.bundle)
        assertTrue(state.sourceDirty)
        assertFalse(state.sourceChecked)
        assertFalse(state.hasChanges)
        val restored = reopen()
        assertEquals(text, restored.sourceText)
        assertTrue(restored.sourceDirty)
        assertFalse(restored.hasChanges)
        assertFalse(restored.synchronizeSource())
        assertEquals(original.manifest, restored.bundle.manifest)
        restored.setSource(text + "1")
        assertTrue(restored.hasChanges)
        restored.setSource(text)
        assertFalse(restored.hasChanges)
    }

    @Test fun unfinishedManifestAndJavascriptPreserveTheirOwnFileAndPendingState() {
        for ((file, text) in listOf("manifest.json" to "{\"entry\":", "assets/main.js" to "module.exports = { render(")) {
            withProject { state, reopen ->
                assertTrue(state.selectFile(file))
                val original = state.bundle
                state.setSource(text)
                assertTrue(runBlocking { state.saveProjectDraft() })
                assertSame(original, state.bundle)
                val restored = reopen()
                assertEquals(file, restored.sourceFile)
                assertEquals(text, restored.sourceText)
                assertTrue(restored.sourceDirty)
                assertFalse(restored.hasChanges)
                assertEquals(original.source, restored.bundle.source)
            }
        }
    }

    @Test fun savingValidSourceAlsoWaitsForExplicitSynchronization() = withProject { state, reopen ->
        val original = state.bundle
        val raw = "{\"apiVersion\":1,\"surfaces\":{\"composer\":{\"fillColor\":\"#123456\"}}}"
        state.setSource(raw)
        assertTrue(runBlocking { state.saveProjectDraft() })
        assertSame(original, state.bundle)
        assertFalse(state.sourceChecked)
        assertTrue(state.sourceDirty)
        assertTrue(state.synchronizeSource())
        assertFalse(state.sourceDirty)
        assertTrue(state.hasChanges)
        assertNotEquals(original.manifest.appearance, state.bundle.manifest.appearance)
        assertTrue(runBlocking { state.saveProjectDraft() })
        assertFalse(state.hasChanges)
        val restored = reopen()
        assertEquals(raw, restored.sourceText)
        assertFalse(restored.sourceDirty)
        assertEquals(state.bundle.manifest, restored.bundle.manifest)
    }

    @Test fun navigationDoesNotMarkChangesAndDesignEditsDoNotRestoreStaleManifestText() = withProject { state, reopen ->
        assertFalse(state.hasChanges)
        assertTrue(state.selectFile("manifest.json"))
        assertFalse(state.hasChanges)
        val original = state.sourceText
        assertTrue(state.edit { current -> current.copy(manifest = current.manifest.copy(studio = current.manifest.studio.copy(name = "更新后的工程"))) })
        assertEquals(original, state.sourceText)
        assertTrue(runBlocking { state.saveProjectDraft() })
        assertFalse(state.hasChanges)
        val restored = reopen()
        assertEquals("manifest.json", restored.sourceFile)
        assertTrue(restored.sourceText.contains("更新后的工程"))
        assertFalse(restored.sourceDirty)
        assertFalse(restored.hasChanges)
    }

    @Test fun errorThenImmediateCorrectionUsesTheSavedJavascriptRevisionWithoutLeavingSource() = withProject { state, reopen ->
        state.enterWorkspace(StudioWorkspace.Source)
        assertTrue(state.selectFile(state.bundle.manifest.entry))
        val original = state.bundle
        val corrected = "module.exports = { render() { return {}; } };"
        runBlocking { withTimeout(30_000) {
            state.setSource("module.exports = { render(")
            // 保存先取得当前稿的检查，再让常规编辑器检查发布错误。
            val invalidSave = async(start = CoroutineStart.UNDISPATCHED) { state.saveProjectDraftWithFeedback() }
            state.checkSource()
            assertEquals(ThemeStudioDraftSaveResult.SavedWithSourceIssue, invalidSave.await())
            assertEquals(ThemeStudioDraftSaveResult.SavedWithSourceIssue, state.saveProjectDraftWithFeedback())
            state.setSource(corrected)
            val correctedSave = async(start = CoroutineStart.UNDISPATCHED) { state.saveProjectDraftWithFeedback() }
            state.checkSource()
            assertEquals(ThemeStudioDraftSaveResult.Saved, correctedSave.await())
            assertEquals(ThemeStudioDraftSaveResult.Saved, state.saveProjectDraftWithFeedback())
        } }
        assertEquals(StudioWorkspace.Source, state.workspace)
        assertSame(original, state.bundle)
        assertTrue(state.sourceDirty)
        assertFalse(state.hasChanges)
        assertEquals(corrected, reopen().sourceText)
    }

    @Test fun newerErrorCannotChangeTheNoticeOrBytesOfAnEarlierSave() = withProject { state, reopen ->
        state.enterWorkspace(StudioWorkspace.Source)
        val first = "{ \"apiVersion\": 1 }"
        state.setSource(first)
        runBlocking { withTimeout(30_000) {
            val saved = async(start = CoroutineStart.UNDISPATCHED) { state.saveProjectDraftWithFeedback() }
            state.setSource("{")
            state.checkSource()
            assertNotNull(state.sourceDiagnostic)
            assertEquals(ThemeStudioDraftSaveResult.Saved, saved.await())
            assertTrue(state.hasChanges)
            assertEquals(first, reopen().sourceText)
            assertEquals(ThemeStudioDraftSaveResult.SavedWithSourceIssue, state.saveProjectDraftWithFeedback())
        } }
    }

    @Test fun overlappingSavesWriteBothRequestsInOrderWithTheirOwnVerdicts() = withProject { state, reopen ->
        val corrected = """{"apiVersion":1,"surfaces":{}}"""
        runBlocking {
            withTimeout(30_000) {
                state.setSource("{")
                state.checkSource()
                val first = async(start = CoroutineStart.UNDISPATCHED) { state.saveProjectDraftWithFeedback() }
                state.setSource(corrected)
                val second = async(start = CoroutineStart.UNDISPATCHED) { state.saveProjectDraftWithFeedback() }
                state.checkSource()
                assertEquals(ThemeStudioDraftSaveResult.SavedWithSourceIssue, first.await())
                assertEquals(ThemeStudioDraftSaveResult.Saved, second.await())
            }
        }
        assertFalse(state.hasChanges)
        assertTrue(state.sourceDirty)
        assertEquals(corrected, reopen().sourceText)
    }

    @Test fun failedWriteReturnsTheStorageReasonWhileTheSourceCheckIsPending() {
        val key = "source-draft-write-error-${UUID.randomUUID()}"
        withProject(key) { state, _ ->
            val target = draftFile(key)
            assertTrue(target.mkdirs())
            val sentinel = File(target, "occupied").apply { writeText("保留") }
            try {
                state.enterWorkspace(StudioWorkspace.Source)
                state.setSource("{")
                val result = runBlocking { withTimeout(30_000) { state.saveProjectDraftWithFeedback() } }
                assertTrue(result is ThemeStudioDraftSaveResult.WriteFailed)
                assertEquals(state.error, (result as ThemeStudioDraftSaveResult.WriteFailed).reason)
                assertTrue(state.hasChanges)
                assertFalse(state.sourceChecked)
                assertEquals("保留", sentinel.readText())
            } finally { sentinel.delete() }
        }
    }

    @Test fun returningToInitialSourceClearsBothPendingAndSavedDraftChanges() = withProject { state, _ ->
        val original = state.sourceText
        state.setSource(original + " ")
        assertTrue(state.sourceDirty)
        assertTrue(state.hasChanges)
        state.setSource(original)
        assertFalse(state.sourceDirty)
        assertFalse(state.hasChanges)
    }

    @Test fun returningToSavedSynchronizedFormattingDoesNotLeaveAPendingFlag() = withProject { state, _ ->
        val raw = "{ \"apiVersion\" : 1, \"surfaces\" : {} }\n"
        state.setSource(raw)
        assertTrue(state.synchronizeSource())
        assertTrue(runBlocking { state.saveProjectDraft() })
        state.setSource(raw + " ")
        assertTrue(state.hasChanges)
        assertTrue(state.sourceDirty)
        state.setSource(raw)
        assertFalse(state.sourceDirty)
        assertFalse(state.hasChanges)
    }

    @Test fun synchronizedFormattingSurvivesSavingFromAnotherFile() = withProject { state, reopen ->
        val raw = "{ \"apiVersion\" : 1, \"surfaces\" : {} }\n"
        state.setSource(raw)
        assertTrue(state.synchronizeSource())
        assertTrue(state.selectFile(state.bundle.manifest.entry))
        assertTrue(runBlocking { state.saveProjectDraft() })
        val restored = reopen()
        assertTrue(restored.selectFile("theme.json"))
        assertEquals(raw, restored.sourceText)
        assertFalse(restored.sourceDirty)
        assertFalse(restored.hasChanges)
    }
}
