package com.ai.assistance.operit.ui.theme.script

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ai.assistance.operit.data.resources.theme.ThemeScriptBundle
import com.ai.assistance.operit.data.theme.script.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ThemeScriptViewportAndroidTest {
    private val manifest = ThemeScriptManifest(1, "assets/main.js")
    private fun input(viewport: ThemeScriptViewport) = ThemeScriptContext(
        mode = "light", colors = emptyMap(), settings = ThemeScriptSettings(emptyMap(), emptyMap(), emptyMap(), emptyMap()), viewport = viewport,
    )
    private fun bundle(source: String) = ThemeScriptBundle(manifest, source, emptyMap())

    @Test fun runtimeReceivesActualValuesAndFrozenDescriptors() = runBlocking {
        val source = """
            module.exports = {apiVersion:1, render(context) {
              const viewport = context.viewport;
              if (!Object.isFrozen(context) || !Object.isFrozen(viewport)) throw new Error("viewport is not frozen");
              if (viewport.widthDp !== 800 || viewport.heightDp !== 600 || viewport.widthSizeClass !== "medium" ||
                  Math.abs(viewport.fontScale - 1.25) > 0.00001 || viewport.density !== 2) throw new Error("wrong viewport");
              Object.keys(viewport).forEach(function(key) {
                const descriptor = Object.getOwnPropertyDescriptor(viewport, key);
                if (descriptor.writable || descriptor.configurable) throw new Error("writable viewport field");
              });
              return {apiVersion:1};
            }};
        """.trimIndent()
        val result = ThemeScriptResolver.resolve(bundle(source), input(ThemeScriptViewport.fromPixels(1600, 1200, 2f, 1.25f)))
        assertTrue(result.appearance.surfaces.isEmpty())
    }

    @Test fun assignmentReplacementDeletionAndRedefinitionAreRejectedAtRuntime() = runBlocking {
        val viewport = ThemeScriptViewport.fromPixels(1080, 1920, 3f, 1f)
        val operations = listOf(
            "context.viewport.widthDp = 10;", "context.viewport.heightDp = 10;",
            "context.viewport.widthSizeClass = 'expanded';", "context.viewport.density = 1;", "context.viewport.fontScale = 2;",
            "context.viewport = {};", "delete context.viewport.widthDp;", "context.viewport.extra = 1;",
            "Object.defineProperty(context.viewport, 'widthDp', {value: 10});",
            "Object.setPrototypeOf(context.viewport, {});",
        )
        for (operation in operations) {
            val source = "module.exports={apiVersion:1,render(context){\n$operation\nreturn {apiVersion:1};}};"
            try {
                ThemeScriptResolver.resolve(bundle(source), input(viewport))
                fail("只读写入不应成功: $operation")
            } catch (failure: ThemeScriptFailure) {
                assertTrue(failure.diagnostic.reason.contains("TypeError"))
                assertEquals(2, failure.diagnostic.line)
            }
        }
    }

    @Test fun cloningEnvironmentDoesNotModifyTheHostOrTheNextExecution() = runBlocking {
        val viewport = ThemeScriptViewport.fromPixels(1600, 1200, 2f, 1f)
        val source = """
            module.exports={apiVersion:1,render(context){
              const copy = Object.assign({}, context.viewport);
              copy.widthDp = 1;
              if (context.viewport.widthDp !== 800) throw new Error("host was changed");
              return context.appearance;
            }};
        """.trimIndent()
        repeat(2) { assertEquals(ThemeScriptAppearance(1), ThemeScriptResolver.resolve(bundle(source), input(viewport)).appearance) }
        assertEquals(800f, viewport.widthDp, 0f)
    }

    @Test fun viewportBranchesPreserveExistingAppearanceAndTrackNewSnapshots() = runBlocking {
        val source = """
            module.exports={apiVersion:1,render(context){
              const base = context.appearance;
              return Object.assign({}, base, {surfaces:Object.assign({},base.surfaces,{
                input:Object.assign({},base.surfaces.input,{placeholder:context.viewport.widthSizeClass}),
                composer:Object.assign({},base.surfaces.composer,{minHeight:context.viewport.fontScale > 1 ? 64 : 48})
              })});
            }};
        """.trimIndent()
        val base = ThemeScriptAppearance(1, mapOf("button" to ThemeScriptSurface(fillColor = "#123456")))
        for ((width, expected) in listOf(360 to "compact", 600 to "medium", 840 to "expanded")) {
            val context = input(ThemeScriptViewport.fromPixels(width * 2, 1200, 2f, 1.5f)).copy(appearance = base)
            val project = bundle(source).copy(manifest = manifest.copy(appearance = base))
            val result = ThemeScriptResolver.resolve(project, context).appearance
            assertEquals(expected, result.surfaces.getValue("input").placeholder)
            assertEquals(64f, result.surfaces.getValue("composer").minHeight, 0f)
            assertEquals(base.surfaces.getValue("button"), result.surfaces.getValue("button"))
        }
    }
}
