package com.ai.assistance.operit.ui.theme.script.text

import android.graphics.Paint
import android.text.SpannableString
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.ClickableSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ReplacementSpan
import android.text.style.StrikethroughSpan
import android.text.style.UnderlineSpan
import android.util.LruCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

private data class StrokeLayoutKey(val layout: StaticLayout, val width: Float, val color: Int)
private val strokeLayouts = LruCache<StrokeLayoutKey, StaticLayout>(32)
private data class BackgroundLayouts(val background: StaticLayout, val fill: StaticLayout)
private val backgroundLayouts = LruCache<StaticLayout, BackgroundLayouts>(16)
private val gradientLayouts = LruCache<StaticLayout, StaticLayout>(16)

/** 行内图片保留测量位置，文字轮廓这一遍不重复绘制图片。 */
private class OutlinePlaceholder(private val original: ReplacementSpan) : ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int =
        original.getSize(paint, text, start, end, fm)
    override fun draw(canvas: android.graphics.Canvas, text: CharSequence, start: Int, end: Int,
        x: Float, top: Int, y: Int, bottom: Int, paint: Paint) = Unit
}

private fun strokePaint(original: Paint, widthPx: Float): TextPaint =
    TextPaint(original).apply {
        style = Paint.Style.STROKE
        strokeWidth = widthPx * 2f
        strokeJoin = Paint.Join.ROUND
        clearShadowLayer()
        color = android.graphics.Color.BLACK
        colorFilter = null
    }

/** 字体与字号 span 继续参与排版，最后只固定轮廓这一遍的绘制方式。 */
private class OutlineStyleSpan(private val widthPx: Float, private val colorArgb: Int) : CharacterStyle() {
    override fun updateDrawState(paint: TextPaint) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = widthPx * 2f
        paint.strokeJoin = Paint.Join.ROUND
        paint.clearShadowLayer()
        paint.color = if (widthPx > 0f) colorArgb else android.graphics.Color.TRANSPARENT
        paint.colorFilter = null
    }
}

/** 原生轮廓与 Compose 使用同一种整层着色，原文字颜色在随后填充时保留。 */
private inline fun nativeOutline(
    canvas: android.graphics.Canvas,
    stroke: ResolvedThemeTextStroke,
    bounds: android.graphics.RectF,
    draw: () -> Unit,
) {
    val checkpoint = canvas.saveLayer(bounds, stroke.nativeTintPaint)
    try { draw() } finally { canvas.restoreToCount(checkpoint) }
}

private fun outlineLayout(layout: StaticLayout, widthPx: Float, colorArgb: Int = android.graphics.Color.BLACK): StaticLayout {
    val key = StrokeLayoutKey(layout, widthPx, colorArgb)
    strokeLayouts.get(key)?.let { return it }
    val text = SpannableString(layout.text)
    val localOutlines = text.getSpans(0, text.length, MessageTextOutlineSpan::class.java)
    text.getSpans(0, text.length, Any::class.java).forEach { span ->
        when (span) {
            is ForegroundColorSpan, is ClickableSpan, is BackgroundColorSpan, is UnderlineSpan, is StrikethroughSpan, is MessageTextLinesSpan -> text.removeSpan(span)
            is ReplacementSpan -> {
                val start = text.getSpanStart(span)
                val end = text.getSpanEnd(span)
                val flags = text.getSpanFlags(span)
                text.removeSpan(span)
                text.setSpan(OutlinePlaceholder(span), start, end, flags)
            }
        }
    }
    if (text.isNotEmpty()) text.setSpan(OutlineStyleSpan(widthPx, colorArgb), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    for (span in localOutlines) {
        val start = text.getSpanStart(span)
        val end = text.getSpanEnd(span)
        text.removeSpan(span)
        text.setSpan(OutlineStyleSpan(span.widthPx, span.colorArgb), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return layout.withText(text, strokePaint(layout.paint, widthPx)).also { strokeLayouts.put(key, it) }
}

private fun StaticLayout.withText(text: CharSequence, paint: TextPaint): StaticLayout =
    StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
        .setAlignment(alignment)
        .setLineSpacing(spacingAdd, spacingMultiplier)
        .setIncludePad(false)
        .build()

/** 底色先画，避免不透明底色盖住文字轮廓。布局度量和原始链接范围继续由原布局持有。 */
private fun layeredBackground(layout: StaticLayout, text: Spanned): BackgroundLayouts? {
    if (text.nextSpanTransition(0, text.length + 1, BackgroundColorSpan::class.java) > text.length) return null
    backgroundLayouts.get(layout)?.let { return it }
    val fill = SpannableString(text)
    val background = SpannableString(text)
    for (span in text.getSpans(0, text.length, CharacterStyle::class.java)) {
        when (span) {
            is BackgroundColorSpan -> fill.removeSpan(span)
            is ForegroundColorSpan, is ClickableSpan, is UnderlineSpan, is StrikethroughSpan, is MessageTextLinesSpan -> background.removeSpan(span)
            is ReplacementSpan -> {
                background.removeSpan(span)
                background.setSpan(OutlinePlaceholder(span), text.getSpanStart(span), text.getSpanEnd(span), text.getSpanFlags(span))
            }
        }
    }
    val paint = TextPaint(layout.paint).apply {
        color = android.graphics.Color.TRANSPARENT
        isUnderlineText = false
        isStrikeThruText = false
        clearShadowLayer()
    }
    return BackgroundLayouts(layout.withText(background, paint), layout.withText(fill, layout.paint)).also {
        backgroundLayouts.put(layout, it)
    }
}

/** 使用原有布局坐标双遍绘制，流式裁剪和链接命中继续由原渲染器持有。 */
fun DrawScope.drawThemeTextLayout(layout: StaticLayout, canvas: android.graphics.Canvas, textStroke: ResolvedThemeTextStroke?) {
    val text = layout.text as? Spanned
    val hasLocalOutline = text != null && text.isNotEmpty() &&
        (text.nextSpanTransition(0, text.length + 1, MessageTextOutlineSpan::class.java) <= text.length)
    val hasGradients = text != null &&
        text.nextSpanTransition(0, text.length + 1, MessageTextGradientSpan::class.java) <= text.length
    // 原生文字的背景和字形共用 Paint；先独立绘制底色，避免文字 Shader 给底色上色。
    val layers = if (text != null && (hasLocalOutline || textStroke != null || hasGradients)) layeredBackground(layout, text) else null
    layers?.background?.draw(canvas)
    if (hasLocalOutline) {
        outlineLayout(layout, textStroke?.widthDp?.dp?.toPx() ?: 0f, textStroke?.color?.let { it.toArgb() } ?: 0).draw(canvas)
    } else if (textStroke != null) {
        val width = textStroke.widthDp.dp.toPx()
        nativeOutline(canvas, textStroke, android.graphics.RectF(-width, -width, layout.width + width, layout.height + width)) {
            outlineLayout(layout, width).draw(canvas)
        }
    }
    val fill = layers?.fill ?: layout
    val coloredFill = if (hasGradients) {
        gradientLayouts.get(fill) ?: fill.withText(fill.gradientFillText(fill.text as Spanned), fill.paint).also {
            gradientLayouts.put(fill, it)
        }
    } else fill
    coloredFill.draw(canvas)
}

fun drawThemeNativeText(canvas: android.graphics.Canvas, text: String, x: Float, y: Float, paint: Paint,
    textStroke: ResolvedThemeTextStroke?, density: Float) =
    drawThemeNativeText(canvas, text, 0, text.length, x, y, paint, textStroke, density)

fun drawThemeNativeText(canvas: android.graphics.Canvas, text: String, start: Int, end: Int, x: Float, y: Float, paint: Paint,
    textStroke: ResolvedThemeTextStroke?, density: Float) {
    if (textStroke != null && start < end) {
        val width = textStroke.widthDp * density
        val glyphs = android.graphics.Rect()
        paint.getTextBounds(text, start, end, glyphs)
        val advance = paint.measureText(text, start, end)
        val alignedX = x - when (paint.textAlign) {
            Paint.Align.CENTER -> advance / 2f
            Paint.Align.RIGHT -> advance
            else -> 0f
        }
        val bounds = android.graphics.RectF(alignedX + glyphs.left - width, y + glyphs.top - width,
            alignedX + glyphs.right + width, y + glyphs.bottom + width)
        nativeOutline(canvas, textStroke, bounds) {
            canvas.drawText(text, start, end, x, y, strokePaint(paint, width))
        }
    }
    canvas.drawText(text, start, end, x, y, paint)
}

/** 工具行等 Compose Canvas 文本使用同一份排版结果，文字填充与轮廓分别着色。 */
fun DrawScope.drawThemeText(
    textLayoutResult: TextLayoutResult,
    color: Color = Color.Unspecified,
    topLeft: Offset = Offset.Zero,
    alpha: Float = Float.NaN,
    shadow: Shadow? = null,
    textDecoration: TextDecoration? = null,
    drawStyle: DrawStyle? = null,
    textStroke: ResolvedThemeTextStroke? = null,
) {
    if (textStroke != null) drawThemeTextStroke(textLayoutResult, textStroke, topLeft, alpha)
    drawText(textLayoutResult, color = color, topLeft = topLeft, alpha = alpha, shadow = shadow,
        textDecoration = textDecoration, drawStyle = drawStyle)
}

/** 颜色过滤统一轮廓色，避免富文本自身颜色覆盖独立描边色。 */
internal fun DrawScope.drawThemeTextStroke(
    layout: TextLayoutResult,
    stroke: ResolvedThemeTextStroke,
    topLeft: Offset = Offset.Zero,
    alpha: Float = Float.NaN,
) {
    val width = stroke.widthDp.dp.toPx()
    drawContext.canvas.saveLayer(Rect(-width, -width, size.width + width, size.height + width), stroke.tintPaint)
    drawText(layout, color = Color.Black, topLeft = topLeft, alpha = alpha,
        drawStyle = Stroke(width * 2f, join = StrokeJoin.Round))
    drawContext.canvas.restore()
}
