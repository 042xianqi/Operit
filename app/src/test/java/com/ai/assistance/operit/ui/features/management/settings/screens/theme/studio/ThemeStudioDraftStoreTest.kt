package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio

import com.ai.assistance.operit.data.resources.theme.ThemeScriptBundle
import com.ai.assistance.operit.data.resources.theme.ThemeScriptBundleStore
import com.ai.assistance.operit.data.theme.script.ThemeScriptManifest
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ThemeStudioDraftStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val bundle = ThemeScriptBundle(
        ThemeScriptManifest(1, "assets/main.js"),
        "module.exports = {apiVersion: 1, render(context) { return context.appearance; }};",
        emptyMap(),
    )

    @Test fun unfinishedJsonAndJavascriptRoundTripWithoutChangingTheProject() {
        val file = File(folder.root, "draft.zip")
        val sources = mapOf(
            "theme.json" to ThemeStudioSourceBuffer("{}", "{\r\n  \"未完成👋\": ", true),
            "manifest.json" to ThemeStudioSourceBuffer("{}", "{\"entry\":\"assets/main.js\",", true),
            bundle.manifest.entry to ThemeStudioSourceBuffer(bundle.source, "module.exports = { render(", true),
        )
        ThemeStudioDraftStore.write(file, ThemeStudioDraft(bundle, bundle.manifest.entry, sources))
        val restored = ThemeStudioDraftStore.read(file)
        assertEquals(bundle, restored.bundle)
        assertEquals(bundle.manifest.entry, restored.sourceFile)
        assertEquals(sources, restored.sources)
        assertEquals(setOf("draft.zip"), folder.root.listFiles()!!.map { it.name }.toSet())
    }

    @Test fun anEmptySourceBufferRemainsAnEmptyPendingDraft() {
        val file = File(folder.root, "empty.zip")
        val source = ThemeStudioSourceBuffer(bundle.source, "", true)
        ThemeStudioDraftStore.write(file, ThemeStudioDraft(bundle, bundle.manifest.entry, mapOf(bundle.manifest.entry to source)))
        assertEquals(source, ThemeStudioDraftStore.read(file).sources.getValue(bundle.manifest.entry))
        assertEquals(bundle.source, ThemeStudioDraftStore.read(file).bundle.source)
    }

    @Test fun savingAgainReplacesBothTheSourceAndItsPendingState() {
        val file = File(folder.root, "draft.zip")
        ThemeStudioDraftStore.write(file, ThemeStudioDraft(bundle, sources = mapOf("theme.json" to ThemeStudioSourceBuffer("{}", "{", true))))
        val formatted = ThemeStudioSourceBuffer("{}", "{\n}\n")
        ThemeStudioDraftStore.write(file, ThemeStudioDraft(bundle, sources = mapOf("theme.json" to formatted)))
        assertEquals(mapOf("theme.json" to formatted), ThemeStudioDraftStore.read(file).sources)
    }

    @Test fun failedWritesKeepThePreviousCompleteDraft() {
        val file = File(folder.root, "draft.zip")
        val draft = ThemeStudioDraft(bundle, sources = mapOf("theme.json" to ThemeStudioSourceBuffer("{}", "{", true)))
        ThemeStudioDraftStore.write(file, draft)
        val original = file.readBytes()
        assertThrows(IllegalArgumentException::class.java) {
            ThemeStudioDraftStore.write(file, draft.copy(bundle = bundle.copy(source = "")))
        }
        assertArrayEquals(original, file.readBytes())
        assertEquals(draft, ThemeStudioDraftStore.read(file))
        assertEquals(setOf("draft.zip"), folder.root.listFiles()!!.map { it.name }.toSet())
    }

    @Test fun existingProjectOnlyDraftsRemainReadable() {
        val file = ThemeScriptBundleStore.create(folder.root, bundle)
        val restored = ThemeStudioDraftStore.read(file)
        assertEquals(bundle, restored.bundle)
        assertEquals("theme.json", restored.sourceFile)
        assertTrue(restored.sources.isEmpty())
    }
}