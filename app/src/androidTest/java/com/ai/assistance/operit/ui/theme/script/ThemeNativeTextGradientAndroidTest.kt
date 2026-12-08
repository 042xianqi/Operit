package com.ai.assistance.operit.ui.theme.script

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.URLSpan
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ai.assistance.operit.data.theme.script.MessageTextDecoration
import com.ai.assistance.operit.data.theme.script.ThemeGradient
import com.ai.assistance.operit.data.theme.script.ThemeGradientPoint
import com.ai.assistance.operit.data.theme.script.ThemeGradientStop
import com.ai.assistance.operit.data.theme.script.ThemeTextDecoratorStyle
import com.ai.assistance.operit.data.theme.script.ThemeTextStroke
import com.ai.assistance.operit.ui.theme.script.text.decorateNativeMessageText
import com.ai.assistance.operit.ui.theme.script.text.drawThemeTextLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ThemeNativeTextGradientAndroidTest {
    @Test
    fun wrappedLinksRestartTheGradientWithoutTintingTheBackground() {
        val text = SpannableString("HHHHHHHH")
        val link = URLSpan("https://example.com")
        text.setSpan(link, 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val gradient = ThemeGradient(
            stops = listOf(ThemeGradientStop(0f, "#FF0000"), ThemeGradientStop(1f, "#0000FF")),
            end = ThemeGradientPoint(1f, 0f),
        )
        val style = ThemeTextDecoratorStyle(
            colorGradient = gradient, backgroundColor = "#00FF00", underline = true,
            stroke = ThemeTextStroke(width = 1f, color = "#000000"),
        )
        val density = Density(1f)
        val decorated = decorateNativeMessageText(text, listOf(MessageTextDecoration(0, text.length, style)), emptyMap(), density)
        val basePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 32f
            typeface = Typeface.MONOSPACE
            color = AndroidColor.BLACK
        }
        val width = basePaint.measureText("HHHH").toInt() + 2
        fun layout(value: CharSequence) = StaticLayout.Builder.obtain(value, 0, value.length, basePaint, width)
            .setIncludePad(false).build()
        val original = layout(text)
        val rendered = layout(decorated)
        assertEquals(2, rendered.lineCount)
        assertEquals(original.height, rendered.height)
        assertEquals(original.getLineEnd(0), rendered.getLineEnd(0))
        assertSame(link, (rendered.text as Spanned).getSpans(0, text.length, URLSpan::class.java).single())

        val bitmap = Bitmap.createBitmap(width, rendered.height, Bitmap.Config.ARGB_8888)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap.asImageBitmap()), Size(width.toFloat(), bitmap.height.toFloat())) {
            drawThemeTextLayout(rendered, drawContext.canvas.nativeCanvas, textStroke = null)
        }
        for (line in 0 until rendered.lineCount) {
            var red = 0
            var blue = 0
            var greenBackground = 0
            for (y in rendered.getLineTop(line) until rendered.getLineBottom(line)) {
                for (x in 0 until width) {
                    val color = bitmap.getPixel(x, y)
                    if (color == AndroidColor.GREEN) greenBackground++
                    if (AndroidColor.alpha(color) < 128 || AndroidColor.green(color) > 110) continue
                    if (x < width / 2 && AndroidColor.red(color) - AndroidColor.blue(color) > 72) red++
                    if (x >= width / 2 && AndroidColor.blue(color) - AndroidColor.red(color) > 72) blue++
                }
            }
            assertTrue("第 $line 行应分别从红色和蓝色端点取色：$red / $blue", red > 10 && blue > 10)
            assertTrue("第 $line 行底色不应被着色器覆盖", greenBackground > 10)
        }
    }
}
