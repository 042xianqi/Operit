package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio.source

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeSourceColorsTest {
    @Test
    fun everySourceColorHasReadableContrastInBothModes() {
        for (dark in listOf(false, true)) {
            val colors = themeSourceColors(dark)
            val foregrounds = listOf(colors.text, colors.lineNumber, colors.string, colors.keyword,
                colors.value, colors.function, colors.comment, colors.cursor)
            for (foreground in foregrounds) {
                val light = maxOf(foreground.luminance(), colors.background.luminance())
                val dim = minOf(foreground.luminance(), colors.background.luminance())
                val contrast = (light + 0.05f) / (dim + 0.05f)
                assertTrue("源码颜色对比度不足: dark=$dark color=$foreground contrast=$contrast", contrast >= 4.5f)
                assertEquals(1f, foreground.alpha, 0f)
            }
        }
    }

    @Test
    fun darkSourceUsesLightContextAndNumberTokensInsteadOfTheRoleSecondaryColor() {
        val colors = themeSourceColors(true)
        val source = AnnotatedString("module.exports = { apiVersion: 1, render(context) { return context.appearance; } };")
        val result = themeSourceTransformation(false, colors).filter(source)
        for (word in listOf("module", "exports", "1", "context")) {
            val start = source.text.indexOf(word)
            assertTrue(result.text.spanStyles.any { it.start == start && it.end == start + word.length && it.item.color == colors.value })
        }
        assertTrue(colors.value.luminance() > colors.background.luminance())
        assertTrue(colors.text != Color.Black)
    }

    @Test
    fun syntaxColorsPreserveTextAndEveryUtf16Offset() {
        val sources = listOf(false to "// 中文🙂\r\nmodule.exports = { render(context) { return '你好🙂'; } };",
            true to "{\"说明\":\"中文🙂\",\"url\":\"https://example.test/a\"}\n")
        for (dark in listOf(false, true)) {
            for ((json, text) in sources) {
                val result = themeSourceTransformation(json, themeSourceColors(dark)).filter(AnnotatedString(text))
                assertEquals(text, result.text.text)
                for (offset in 0..text.length) {
                    assertEquals(offset, result.offsetMapping.originalToTransformed(offset))
                    assertEquals(offset, result.offsetMapping.transformedToOriginal(offset))
                }
            }
        }
    }
}
