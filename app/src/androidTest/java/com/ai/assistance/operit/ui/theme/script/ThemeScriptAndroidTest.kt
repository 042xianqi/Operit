package com.ai.assistance.operit.ui.theme.script

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.URLSpan
import android.text.style.ForegroundColorSpan
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import com.ai.assistance.operit.core.tools.javascript.QuickJsNativeRuntime
import com.ai.assistance.operit.data.theme.script.MarkdownTextKind
import com.ai.assistance.operit.data.theme.script.MessageTextBlock
import com.ai.assistance.operit.data.theme.script.MessageTextType
import com.ai.assistance.operit.data.theme.script.ThemeScriptContext
import com.ai.assistance.operit.data.theme.script.ThemeAppearanceShape
import com.ai.assistance.operit.data.theme.script.ThemeAppearanceText
import com.ai.assistance.operit.data.theme.script.ThemeScriptDefaults
import com.ai.assistance.operit.data.theme.script.ThemeScriptSurface
import com.ai.assistance.operit.data.theme.script.ThemeScriptManifest
import com.ai.assistance.operit.data.theme.script.ThemeScriptSettings
import com.ai.assistance.operit.data.theme.script.ThemeTextDecorators
import com.ai.assistance.operit.data.resources.theme.ThemeScriptBundle
import com.ai.assistance.operit.data.resources.theme.ThemeScriptBundleStore
import com.ai.assistance.operit.ui.common.markdown.buildMarkdownInlineSpannableFromText
import com.ai.assistance.operit.ui.common.markdown.messageDecoratorBlock
import com.ai.assistance.operit.ui.theme.script.text.decorateNativeMessageText
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** 这些用例需要 Android 原生 QuickJS 库，需单独编译并在设备上执行。 */
@RunWith(AndroidJUnit4::class)
class ThemeScriptAndroidTest {
    private val manifest = ThemeScriptManifest(1, "assets/main.js")
    private val input = ThemeScriptContext(
        mode = "dark", viewport = com.ai.assistance.operit.data.theme.script.ThemeScriptViewport.fromPixels(1080, 1920, 3f, 1f), colors = mapOf("primary" to "#FF336699"),
        settings = ThemeScriptSettings(emptyMap(), emptyMap(), emptyMap(), emptyMap()),
    )
    private fun bundle(source: String) = ThemeScriptBundle(manifest, source, emptyMap())
    private fun rejects(source: String) = runBlocking {
        try {
            ThemeScriptResolver.resolve(bundle(source), input)
            fail("应拒绝脚本")
        } catch (_: IllegalStateException) {
        } catch (_: IllegalArgumentException) { }
    }

    @Test
    fun bundledExampleRendersWithNativeEngine() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = context.assets.open("theme-script/example.js").bufferedReader().use { it.readText() }
        val result = ThemeScriptResolver.resolve(bundle(source), input)
        assertEquals(input.appearance, result.appearance)
        assertSame(ThemeTextDecorators.Empty, result.textDecorators)
    }

    @Test
    fun nativePresetsRetainVisualDataAndDeclaredAssets() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (id in listOf("forest", "paper")) {
            val preset = ThemeScriptBundleStore.readPreset(context.assets, id)
            val images = ThemeScriptAssets.prepare(preset)
            val appearance = ThemeScriptResolver.resolve(preset, input.copy(appearance = preset.manifest.appearance)).appearance
            ThemeScriptAssets.validateAppearance(appearance, images)
            assertEquals(preset.manifest.appearance, appearance)
            assertEquals(36, appearance.palette.light.size)
            assertEquals(36, appearance.palette.dark.size)
            assertTrue(appearance.icons.keys.containsAll(setOf("composer.send", "composer.stop", "composer.microphone")))
        }
    }

    @Test
    fun nineSliceRequiresBitmapAndAVisibleCenterAfterPixelRounding() {
        val bitmap = ThemeScriptImage.Bitmap(androidx.compose.ui.graphics.ImageBitmap(16, 16))
        val vector = ThemeScriptImage.Vector(android.graphics.Picture())
        fun appearance(edge: Float) = com.ai.assistance.operit.data.theme.script.ThemeScriptAppearance(
            1, mapOf("assistantMessage" to com.ai.assistance.operit.data.theme.script.ThemeScriptSurface(
                layers = listOf(com.ai.assistance.operit.data.theme.script.ThemeScriptLayer(
                    "nineSlice", asset = "badge",
                    slices = com.ai.assistance.operit.data.theme.script.ThemeScriptInsets(edge, edge, edge, edge),
                )),
            )),
        )
        ThemeScriptAssets.validateAppearance(appearance(4f), mapOf("badge" to bitmap))
        try {
            ThemeScriptAssets.validateAppearance(appearance(7.6f), mapOf("badge" to bitmap))
            fail("切片取整后必须留下中心像素")
        } catch (_: IllegalArgumentException) { }
        try {
            ThemeScriptAssets.validateAppearance(appearance(4f), mapOf("badge" to vector))
            fail("九宫格必须使用位图")
        } catch (failure: com.ai.assistance.operit.data.theme.script.authoring.ThemeContractException) {
            assertEquals(listOf("surfaces", "assistantMessage", "layers", "0", "asset"), failure.path)
        }
    }

    @Test
    fun contextIsFrozenAndNativeBridgeIsAbsent() = runBlocking {
        val result = ThemeScriptResolver.resolve(bundle("""
            module.exports = { apiVersion: 1, render(context) {
                if (!Object.isFrozen(context) || !Object.isFrozen(context.settings.strings) || !Object.isFrozen(context.appearance) ||
                    typeof NativeInterface !== "undefined" || typeof Tools !== "undefined" ||
                    typeof require !== "undefined" || typeof fetch !== "undefined") throw new Error("隔离约束不成立");
                return { apiVersion: 1 };
            }};
        """.trimIndent()), input)
        assertTrue(result.appearance.surfaces.isEmpty())
    }

    @Test
    fun appliesQuickJsRulesToNativeMarkdownAndProtectsInlineCode() = runBlocking {
        val source = """
            const textDecorators = (context) => {
                if (!Object.isFrozen(context) || "messages" in context) throw new Error("上下文不符合协议");
                return [
                    { name:"aside", type:"aiMessage", match:{ markdown:"emphasis" }, style:{ fontStyle:"italic" } },
                    { name:"quotes", type:"aiMessage", match:/“[^”]+”/g,
                      style:{ color: context.mode === "dark" ? "#90CAF9" : "#1B4A8D" } },
                    { name:"user", type:"userMessage", match:/“[^”]+”/, style:{ weight:700 } }
                ];
            };
            module.exports = { apiVersion:1, render(context) { return context.appearance; }, message:{ textDecorators } };
        """.trimIndent()
        val result = ThemeScriptResolver.resolve(bundle(source), input)
        val markdown = buildMarkdownInlineSpannableFromText("*旁白 “对话”* 和 `“代码”`", Color.Black, Color.Blue)
        val block = messageDecoratorBlock(markdown)
        val decorations = result.textDecorators.match(MessageTextType.Ai, block)
        assertEquals("旁白 “对话” 和 “代码”", block.text)
        assertEquals(listOf("旁白 ", "“对话”"), decorations.map { block.text.substring(it.start, it.end) })
        assertEquals("italic", decorations[1].style.fontStyle)
        val decorated = decorateNativeMessageText(markdown, decorations, emptyMap(), Density(1f)) as Spanned
        val color = decorated.getSpans(0, decorated.length, ForegroundColorSpan::class.java)
            .single { it.foregroundColor == android.graphics.Color.rgb(144, 202, 249) }
        assertEquals("“对话”", decorated.subSequence(decorated.getSpanStart(color), decorated.getSpanEnd(color)).toString())
        assertEquals(700, result.textDecorators.match(MessageTextType.User, MessageTextBlock("“用户”")).single().style.weight)
    }

    @Test
    fun combinesQuickJsMarkdownSelectorsAndPreservesNativeLinks() = runBlocking {
        val source = """
            module.exports = {
                apiVersion: 1,
                render(context) { return context.appearance; },
                message: { textDecorators() { return [
                    { name:"either", type:"aiMessage", match:{ anyOf:[{ markdown:"heading" },{ markdown:"strikethrough" }] },
                      style:{ color:"#123456" } },
                    { name:"deleted", type:"aiMessage", match:{ allOf:[{ markdown:"heading", level:2 },{ markdown:"strikethrough" }] },
                      style:{ strikethrough:false, backgroundColor:"#FF33AA22" } },
                    { name:"link", type:"aiMessage", match:{ markdown:"link" }, style:{ underline:false } },
                    { name:"underline", type:"aiMessage", match:{ markdown:"underline" }, style:{ backgroundColor:"#FF654321" } },
                ]; } },
            };
        """.trimIndent()
        val rules = ThemeScriptResolver.resolve(bundle(source), input).textDecorators
        val text = buildMarkdownInlineSpannableFromText(
            "标题 ~~删除~~ [链接](https://example.com) __标注__ `代码`", Color.Black, Color.Blue,
        )
        val block = messageDecoratorBlock(text, headingLevel = 2)
        assertEquals("标题 删除 链接 标注 代码", block.text)
        fun fragment(kind: MarkdownTextKind): String = block.markdown.getValue(kind).single().let {
            block.text.substring(it.start, it.end)
        }
        assertEquals("链接", fragment(MarkdownTextKind.Link))
        assertEquals("标注", fragment(MarkdownTextKind.Underline))
        val decorations = rules.match(MessageTextType.Ai, block)
        val decorated = decorateNativeMessageText(text, decorations, emptyMap(), Density(1f)) as Spanned
        fun paintAt(word: String): TextPaint {
            val offset = block.text.indexOf(word)
            return TextPaint().apply {
                decorated.getSpans(offset, offset + 1, CharacterStyle::class.java).forEach { it.updateDrawState(this) }
            }
        }
        assertEquals(0xFF123456.toInt(), paintAt("标题").color)
        assertEquals(0xFF33AA22.toInt(), paintAt("删除").bgColor)
        assertFalse(paintAt("删除").isStrikeThruText)
        assertEquals(0xFF654321.toInt(), paintAt("标注").bgColor)
        assertTrue(paintAt("标注").isUnderlineText)
        assertFalse(paintAt("链接").isUnderlineText)
        assertEquals("https://example.com", decorated.getSpans(0, decorated.length, URLSpan::class.java).single().url)
        assertTrue(decorations.none { it.end > block.text.indexOf("代码") })
    }

    @Test(timeout = 10000)
    fun stopsInfiniteModuleAndRenderAndMemoryExhaustion() {
        rejects("while (true) {}")
        rejects("module.exports = {apiVersion:1,render(){while(true){}}}")
        rejects("module.exports = {apiVersion:1,render(){return new Array(8000000).fill(1)}}")
    }

    @Test
    fun rejectsPromisesAndUnsupportedModules() {
        rejects("module.exports = {apiVersion:1,async render(){return {apiVersion:1}}}")
        rejects("module.exports = {apiVersion:2,render(){return {apiVersion:1}}}")
        rejects("module.exports = {apiVersion:1,render(){return {apiVersion:1,surfaces:{toolbar:{}}}}}")
    }

    @Test(timeout = 10000)
    fun executionBudgetResetsAndOtherInstancesRemainUsable() {
        val bridge = object : QuickJsNativeRuntime.HostBridge {
            override fun onCall(method: String, argsJson: String?): String? = error("不允许原生调用")
        }
        QuickJsNativeRuntime.create(bridge).use { limited ->
            limited.setExecutionLimits(16L * 1024 * 1024, 100)
            assertFalse(limited.eval("while(true){}").success)
            assertTrue(limited.eval("42").success)
            assertFalse(limited.eval("new Array(8000000).fill(1)").success)
        }
        QuickJsNativeRuntime.create(bridge).use { ordinary ->
            assertEquals("42", ordinary.eval("6 * 7").valueJson)
        }
    }

    @Test(timeout = 30000)
    fun repeatedAppearanceEditsSurviveNativeRuntimeCleanup() = runBlocking {
        val shapes = listOf(
            ThemeAppearanceShape("rounded", 16f),
            ThemeAppearanceShape("cut", 16f),
            ThemeAppearanceShape("rounded", 0f),
        )
        val colors = listOf("#FF112233", "#80335577", "#FF00AA88")
        // 较长上下文和反复销毁实例覆盖释放路径，不能只验证最终外观字段。
        val settings = input.settings.copy(strings = mapOf("system_font_name" to "sans-serif".repeat(256)))
        repeat(18) { index ->
            val surface = ThemeScriptSurface(
                shape = shapes[index % shapes.size], contentColor = colors[index % colors.size],
                textStyle = ThemeAppearanceText(color = colors[(index + 1) % colors.size]),
            )
            val appearance = input.appearance.copy(surfaces = mapOf("assistantMessage" to surface))
            val project = bundle(ThemeScriptDefaults.SOURCE).copy(manifest = manifest.copy(appearance = appearance))
            val resolved = ThemeScriptResolver.resolve(project, input.copy(appearance = appearance, settings = settings)).appearance
            assertEquals(surface, resolved.surfaces["assistantMessage"])
        }
    }

    @Test
    fun rejectsSvgExternalContentAndAcceptsStaticVectors() {
        val vectorManifest = manifest.copy(assets = mapOf("badge" to "assets/badge.svg"))
        fun vector(text: String) = ThemeScriptBundle(vectorManifest, "module.exports={}", mapOf("assets/badge.svg" to text.toByteArray()))
        val safe = vector("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 10 10"><rect width="10" height="10" fill="#112233"/></svg>""")
        ThemeScriptBundleStore.validate(safe)
        assertEquals(setOf("badge"), ThemeScriptAssets.prepare(safe).keys)
        listOf(
            """<svg><image href="https://example.invalid/image.png"/></svg>""",
            """<svg><rect onload="run()"/></svg>""",
            """<!DOCTYPE svg [<!ENTITY x SYSTEM "file:///private">]><svg/>""",
            """<svg><path fill="url(https://example.invalid/paint)"/></svg>""",
        ).forEach { text ->
            try { ThemeScriptBundleStore.validate(vector(text)); fail("应拒绝外部 SVG 内容") }
            catch (_: IllegalArgumentException) { }
        }
    }
}
