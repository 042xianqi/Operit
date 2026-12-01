package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.R
import com.ai.assistance.operit.data.preferences.ThemePreferenceValues
import com.ai.assistance.operit.data.preferences.UserPreferencesManager
import com.ai.assistance.operit.data.preferences.layout.ChatLayoutSettings
import com.ai.assistance.operit.ui.features.management.settings.screens.theme.ThemeEditorSession
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ThemeStudioSourceInteractionTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun studio(): ThemeStudioState {
        val session = ThemeEditorSession(UserPreferencesManager.getInstance(context), ThemePreferenceValues.defaultVisual().withString("input_style", "classic"), "", ChatLayoutSettings())
        return ThemeStudioState(context, session, "source-test-${UUID.randomUUID()}", "测试").also { state ->
            runBlocking { state.load() }
            state.enterWorkspace(StudioWorkspace.Source)
            check(state.project != null)
            compose.setContent { MaterialTheme { StudioSource(state, com.ai.assistance.operit.data.theme.script.ThemeScriptViewport.fromPixels(1080, 1920, 3f, 1f), {}) } }
        }
    }

    @Test fun diagnosticNavigationKeepsInvalidDraftAndDoesNotCommitAppearance() {
        val state = studio()
        val original = state.bundle
        val text = "{\n\"apiVersion\":1,\n\"surfaces\":{\"composer\":{\"strokeWidth\":30}}\n}"
        compose.onNodeWithTag("theme-source-editor").performTextReplacement(text)
        compose.waitUntil(10000) { state.sourceDiagnostic?.path == listOf("surfaces", "composer", "strokeWidth") }
        compose.onNodeWithText(context.getString(R.string.studio_source_locate)).performClick()
        compose.onNodeWithTag("theme-source-editor").assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.TextSelectionRange, TextRange(text.indexOf("30"), text.indexOf("30") + 2)))
        compose.runOnIdle {
            assertFalse(state.synchronizeSource())
            assertEquals(text, state.sourceText)
            assertTrue(state.sourceDirty)
            assertEquals(original, state.bundle)
        }
    }

    @Test fun choosingCompletionCanBeUndoneAndRedoneWithoutSynchronizingTheProject() {
        val state = studio()
        val text = """{"apiVersion":1,"surfaces":{"composer":{"fi"}}}"""
        compose.onNodeWithTag("theme-source-editor").performTextReplacement(text)
        compose.onNodeWithTag("theme-source-editor").performTextInputSelection(TextRange(text.indexOf("fi") + 2))
        compose.onNodeWithText(context.getString(R.string.studio_source_complete)).performClick()
        compose.onNodeWithText("fillColor").performClick()
        compose.runOnIdle { assertTrue(state.sourceText.contains("\"fillColor\": null")); assertTrue(state.sourceDirty) }
        compose.onNodeWithContentDescription(context.getString(R.string.undo)).performClick()
        compose.runOnIdle { assertEquals(text, state.sourceText) }
        compose.onNodeWithContentDescription(context.getString(R.string.redo)).performClick()
        compose.runOnIdle { assertTrue(state.sourceText.contains("\"fillColor\": null")) }
    }

    @Test fun capabilitiesSearchFindsInstalledFieldRangesAndLeavesTheDraftIntact() {
        val state = studio()
        val original = state.sourceText
        compose.onNodeWithText(context.getString(R.string.studio_capabilities)).performClick()
        compose.onNodeWithTag("theme-capability-search").performTextInput("strokeWidth")
        compose.onNodeWithTag("theme-capability-results").performScrollToNode(hasText("manifest.appearance.surfaces.*.strokeWidth"))
        compose.onNodeWithText("manifest.appearance.surfaces.*.strokeWidth").assertExists()
        compose.onNodeWithText(context.getString(R.string.studio_source_close)).performClick()
        compose.runOnIdle { assertEquals(original, state.sourceText); assertFalse(state.sourceDirty) }
    }
}