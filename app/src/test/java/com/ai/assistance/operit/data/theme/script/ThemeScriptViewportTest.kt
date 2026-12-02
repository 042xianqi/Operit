package com.ai.assistance.operit.data.theme.script

import androidx.compose.material3.lightColorScheme
import com.ai.assistance.operit.data.preferences.ThemePreferenceValues
import com.ai.assistance.operit.data.theme.script.authoring.ThemeSourceCapabilities
import com.ai.assistance.operit.ui.theme.script.themeScriptContext
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ThemeScriptViewportTest {
    private fun rejects(action: () -> Unit) {
        try { action() } catch (_: IllegalArgumentException) { return }
        throw AssertionError("应拒绝无效环境")
    }

    @Test fun convertsActualPixelsToDpWithoutApplyingFontScale() {
        val viewport = ThemeScriptViewport.fromPixels(1080, 1920, 3f, 1.4f)
        assertEquals(360f, viewport.widthDp, 0f)
        assertEquals(640f, viewport.heightDp, 0f)
        assertEquals(3f, viewport.density, 0f)
        assertEquals(1.4f, viewport.fontScale, 0f)
        assertEquals("compact", viewport.widthSizeClass)
    }

    @Test fun widthClassificationUsesExactDpBoundaries() {
        val cases = listOf(2399 to "compact", 2400 to "medium", 3359 to "medium", 3360 to "expanded")
        cases.forEach { (pixels, expected) ->
            assertEquals(expected, ThemeScriptViewport.fromPixels(pixels, 800, 4f, 1f).widthSizeClass)
        }
        assertEquals("expanded", ThemeScriptViewport.fromPixels(1920, 1080, 2f, 1f).widthSizeClass)
    }

    @Test fun preservesFractionalDpAndZeroSizedContainers() {
        val fractional = ThemeScriptViewport.fromPixels(1001, 1501, 2.5f, 1f)
        assertEquals(400.4f, fractional.widthDp, 0.0001f)
        assertEquals(600.4f, fractional.heightDp, 0.0001f)
        val zero = ThemeScriptViewport.fromPixels(0, 0, 3f, 1f)
        assertEquals(0f, zero.widthDp, 0f)
        assertEquals(0f, zero.heightDp, 0f)
    }

    @Test fun rejectsInvalidGeometryDensityAndFontScale() {
        rejects { ThemeScriptViewport.fromPixels(-1, 800, 2f, 1f) }
        rejects { ThemeScriptViewport.fromPixels(800, -1, 2f, 1f) }
        for (invalid in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            rejects { ThemeScriptViewport.fromPixels(800, 1200, invalid, 1f) }
            rejects { ThemeScriptViewport.fromPixels(800, 1200, 2f, invalid) }
        }
        rejects { ThemeScriptViewport(Float.NaN, 300f, 2f, 1f) }
        rejects { ThemeScriptViewport(300f, Float.POSITIVE_INFINITY, 2f, 1f) }
        rejects { ThemeScriptViewport(300f, 400f, 2f, 1f, widthSizeClass = "expanded") }
    }

    @Test fun snapshotEqualityChangesOnlyWhenEnvironmentChanges() {
        val original = ThemeScriptViewport.fromPixels(1080, 1920, 3f, 1f)
        assertEquals(original, ThemeScriptViewport.fromPixels(1080, 1920, 3f, 1f))
        assertNotEquals(original, ThemeScriptViewport.fromPixels(1080, 1920, 3f, 1.25f))
        assertNotEquals(original, ThemeScriptViewport.fromPixels(1080, 1800, 3f, 1f))
        assertNotEquals(original, ThemeScriptViewport.fromPixels(1080, 1920, 2.5f, 1f))
    }

    @Test fun serializedInputContainsAllFiveReadOnlyFields() {
        val viewport = ThemeScriptViewport.fromPixels(1600, 1200, 2f, 1.2f)
        val json = ThemeScriptContract.json.encodeToJsonElement(ThemeScriptViewport.serializer(), viewport).jsonObject
        assertEquals(setOf("widthDp", "heightDp", "widthSizeClass", "density", "fontScale"), json.keys)
        assertEquals("medium", json.getValue("widthSizeClass").jsonPrimitive.content)
        assertEquals(viewport, ThemeScriptContract.json.decodeFromJsonElement(ThemeScriptViewport.serializer(), json))
        val capabilities = ThemeSourceCapabilities.fields().filter { it.id.startsWith("context.viewport.") }
        assertEquals(5, capabilities.size)
        assertTrue(capabilities.all { "readonly" in it.detail })
        assertTrue(capabilities.first { it.id.endsWith("widthSizeClass") }.detail.contains("expanded"))
    }

    @Test fun themeFontPreferenceDoesNotReplaceSystemFontScale() {
        val viewport = ThemeScriptViewport.fromPixels(1080, 1920, 3f, 1.3f)
        val values = ThemePreferenceValues.defaultVisual().withFloat("font_scale", 1.8f)
        val context = themeScriptContext(values, lightColorScheme(), false, viewport)
        assertSame(viewport, context.viewport)
        assertEquals(1.3f, context.viewport.fontScale, 0f)
        assertEquals(1.8f, requireNotNull(context.settings.floats["font_scale"]), 0f)
    }
}