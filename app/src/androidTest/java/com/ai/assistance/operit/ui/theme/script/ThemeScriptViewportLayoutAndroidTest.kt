package com.ai.assistance.operit.ui.theme.script

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ai.assistance.operit.data.preferences.ThemePreferenceSnapshot
import com.ai.assistance.operit.data.preferences.ThemePreferenceValues
import com.ai.assistance.operit.data.resources.theme.ThemeScriptBundle
import com.ai.assistance.operit.data.theme.script.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class ThemeScriptViewportLayoutAndroidTest {
    @get:Rule val compose = createComposeRule()

    @Test fun constrainedContainerAndInsetsDetermineAvailableDpBeforeContent() {
        val observed = AtomicReference<ThemeScriptViewport?>()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.2f)) {
                Box(Modifier.size(240.dp, 300.dp)) {
                    ThemeScriptViewportBox(Modifier.fillMaxSize(), WindowInsets(left = 8, top = 12, right = 16, bottom = 24)) { viewport ->
                        SideEffect { observed.set(viewport) }
                        Spacer(Modifier.size(10.dp))
                    }
                }
            }
        }
        compose.waitForIdle()
        val viewport = requireNotNull(observed.get())
        assertEquals(216f, viewport.widthDp, 0f)
        assertEquals(264f, viewport.heightDp, 0f)
        assertEquals(1.2f, viewport.fontScale, 0f)
    }

    @Test fun resizeAndSystemDensityChangesReplaceTheEnvironmentSnapshot() {
        val width = mutableStateOf(240.dp)
        val density = mutableStateOf(Density(1f, 1f))
        val observed = AtomicReference<ThemeScriptViewport?>()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides density.value) {
                ThemeScriptViewportBox(Modifier.size(width.value, 240.dp)) { viewport -> SideEffect { observed.set(viewport) } }
            }
        }
        compose.waitForIdle()
        assertEquals(240f, requireNotNull(observed.get()).widthDp, 0f)
        compose.runOnIdle { width.value = 260.dp; density.value = Density(1.1f, 1.4f) }
        compose.waitForIdle()
        val viewport = requireNotNull(observed.get())
        assertEquals(260f, viewport.widthDp, 1f)
        assertEquals(240f, viewport.heightDp, 1f)
        assertEquals(1.1f, viewport.density, 0f)
        assertEquals(1.4f, viewport.fontScale, 0f)
    }

    @Test fun displayScalingAndContentHeightDoNotChangeLogicalViewport() {
        val scale = mutableFloatStateOf(0.5f)
        val height = mutableStateOf(40.dp)
        val observed = AtomicReference<ThemeScriptViewport?>()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                ThemeScriptViewportBox(Modifier.size(240.dp, 300.dp).graphicsLayer { scaleX = scale.floatValue; scaleY = scale.floatValue }) { viewport ->
                    SideEffect { observed.set(viewport) }
                    Spacer(Modifier.height(height.value))
                }
            }
        }
        compose.waitForIdle()
        val original = requireNotNull(observed.get())
        compose.runOnIdle { scale.floatValue = 0.8f; height.value = 200.dp }
        compose.waitForIdle()
        assertEquals(original, observed.get())
        assertEquals(300f, original.heightDp, 0f)
    }

    @Test fun hostReusesResultOnOrdinaryRecompositionAndReevaluatesOnResize() {
        val width = mutableStateOf(240.dp)
        val pulse = mutableIntStateOf(0)
        val observed = AtomicReference<ThemeScriptState?>()
        val snapshot = ThemePreferenceSnapshot(source = "viewport-test", values = ThemePreferenceValues.defaultVisual())
        val project = ThemeScriptBundle(ThemeScriptManifest(1, "assets/main.js"), """
            module.exports={apiVersion:1,render(context){return {apiVersion:1,surfaces:{input:{
              placeholder:context.viewport.widthDp + ":" + Math.random()
            }}}}};
        """.trimIndent(), emptyMap())
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                MaterialTheme {
                    ThemeScriptViewportBox(Modifier.size(width.value, 240.dp)) { viewport ->
                        val revision = pulse.intValue
                        ThemeScriptHost(snapshot.copy(source = "viewport-test-$revision"), draft = project, viewport = viewport) {
                            val state = LocalThemeScriptState.current
                            SideEffect { observed.set(state) }
                            Spacer(Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
        compose.waitUntil(10000) { observed.get() is ThemeScriptState.Ready }
        val first = requireNotNull(observed.get() as? ThemeScriptState.Ready)
        val token = first.appearance.surfaces.getValue("input").placeholder
        assertTrue(requireNotNull(token).startsWith("240:"))
        compose.runOnIdle { pulse.intValue++ }
        compose.waitForIdle()
        assertSame(first, observed.get())
        compose.runOnIdle { width.value = 260.dp }
        compose.waitUntil(10000) { (observed.get() as? ThemeScriptState.Ready)?.appearance?.surfaces?.get("input")?.placeholder?.startsWith("260:") == true }
        assertNotEquals(token, (observed.get() as ThemeScriptState.Ready).appearance.surfaces.getValue("input").placeholder)
    }
}