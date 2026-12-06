package com.ai.assistance.operit.ui.features.management.settings.sections

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.R
import com.ai.assistance.operit.data.config.model.ApiProviderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ApiProviderPickerAndroidTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun phoneGridWrapsFullNamesAndReducesColumnsForLargeText() {
        val fontScale = mutableStateOf(1f)
        val groups = providerSelectionGroups(context, emptyList())
        val (first, second) = groups.first().providers
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale.value)) {
                    ApiProviderPicker(
                        groups = groups,
                        selectedProviderTypeId = second.id,
                        onProviderSelected = {},
                        modifier = Modifier.width(300.dp).height(380.dp),
                    )
                }
            }
        }

        val firstTile = compose.onNodeWithText(first.displayName).assertIsDisplayed()
        val secondTile = compose.onNodeWithText(second.displayName).assertIsDisplayed().assertIsSelected()
        assertEquals(firstTile.getUnclippedBoundsInRoot().top, secondTile.getUnclippedBoundsInRoot().top)
        assertTrue(firstTile.getUnclippedBoundsInRoot().right <= secondTile.getUnclippedBoundsInRoot().left)
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(second.displayName, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action -> action(layouts) }
        assertEquals(second.displayName, layouts.single().layoutInput.text.text)
        assertFalse(layouts.single().hasVisualOverflow)
        assertTrue(layouts.single().lineCount > 1)

        compose.runOnIdle { fontScale.value = 1.4f }
        assertTrue(firstTile.getUnclippedBoundsInRoot().bottom <= secondTile.getUnclippedBoundsInRoot().top)
    }

    @Test
    fun matchingPluginAppearsUnderItsOwnSectionAndReturnsItsOriginalId() {
        val plugin = ProviderSelectionOption("fixture.test-provider", "测试插件供应商")
        val groups = providerSelectionGroups(context, listOf(plugin))
        val pluginSection = groups.single { it.titleResId == R.string.provider_section_plugin }
        assertEquals(listOf(plugin), pluginSection.providers)
        assertEquals(
            ApiProviderType.entries.map { it.name }.sorted(),
            groups.filter { it != pluginSection }.flatMap { it.providers }.map { it.id }.sorted(),
        )
        var picked: String? = null
        compose.setContent {
            MaterialTheme {
                ApiProviderPicker(
                    groups = groups,
                    selectedProviderTypeId = ApiProviderType.OPENAI_GENERIC.name,
                    onProviderSelected = { picked = it },
                    modifier = Modifier.width(300.dp).height(380.dp),
                )
            }
        }
        val search = compose.onNode(hasSetTextAction())
        val firstBuiltIn = groups.first().providers.first().displayName
        val pluginHeading = context.getString(R.string.provider_section_plugin)
        search.performTextReplacement("  FIXTURE.TEST-PROVIDER  ")
        compose.onNodeWithText(firstBuiltIn).assertDoesNotExist()
        compose.onNodeWithText(pluginHeading).assertIsDisplayed()
        compose.onNodeWithText(plugin.displayName).performClick()
        compose.runOnIdle { assertEquals(plugin.id, picked) }

        search.performTextReplacement("fixture-no-matching-provider")
        compose.onNodeWithText(context.getString(R.string.provider_search_empty)).assertIsDisplayed()
        compose.onNodeWithText(pluginHeading).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.clear)).performClick()
        compose.onNodeWithText(firstBuiltIn).assertIsDisplayed()
    }
}
