package com.ai.assistance.operit.ui.theme.script.text

import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.CharacterStyle
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.buildAnnotatedString
import com.ai.assistance.operit.data.theme.script.MessageTextDecoration
import com.ai.assistance.operit.data.theme.script.ThemeGradient
import com.ai.assistance.operit.ui.theme.script.brush
import com.ai.assistance.operit.ui.theme.script.shader

internal data class MessageTextGradientRange(val start: Int, val end: Int, val gradient: ThemeGradient)

internal fun List<MessageTextDecoration>.gradientRanges(): List<MessageTextGradientRange> = buildList {
    var previousMatch: Int? = null
    for (decoration in this@gradientRanges) {
        val gradient = decoration.style.colorGradient ?: continue
        val last = lastOrNull()
        // 底色或字形的覆盖可能拆开样式范围，但不应重启同一次命中的渐变。
        if (last?.end == decoration.start && previousMatch == decoration.gradientMatch && last.gradient == gradient) {
            this[lastIndex] = last.copy(end = decoration.end)
        } else {
            add(MessageTextGradientRange(decoration.start, decoration.end, gradient))
        }
        previousMatch = decoration.gradientMatch
    }
}

private inline fun forEachGradientLine(
    range: MessageTextGradientRange,
    lineForOffset: (Int) -> Int,
    lineStart: (Int) -> Int,
    visibleEnd: (Int) -> Int,
    lineRect: (Int) -> Rect,
    selection: (Int, Int) -> Path,
    drawRange: (Int, Int, Rect) -> Unit,
) {
    val clip = Path()
    val bounds = RectF()
    for (line in lineForOffset(range.start)..lineForOffset(range.end - 1)) {
        val start = maxOf(range.start, lineStart(line))
        val end = minOf(range.end, visibleEnd(line))
        if (start >= end) continue
        val rect = lineRect(line)
        if (rect.isEmpty) continue
        val path = selection(start, end)
        // 选区用的是双向文本的实际坐标；结束点在下一行时，裁掉框选延伸到行尾的空白。
        clip.rewind()
        clip.addRect(rect.left, rect.top, rect.right, rect.bottom, Path.Direction.CW)
        if (!path.op(clip, Path.Op.INTERSECT)) continue
        path.computeBounds(bounds, true)
        if (!bounds.isEmpty) drawRange(start, end, Rect(bounds.left, rect.top, bounds.right, rect.bottom))
    }
}

private fun TextLayoutResult.forEachGradientLine(
    range: MessageTextGradientRange,
    drawRange: (Int, Int, Rect) -> Unit,
) = forEachGradientLine(
    range, ::getLineForOffset, ::getLineStart, { getLineEnd(it, visibleEnd = true) },
    { Rect(getLineLeft(it), getLineTop(it), getLineRight(it), getLineBottom(it)) },
    { start, end -> getPathForRange(start, end).asAndroidPath() }, drawRange,
)

/** 排版标记不改度量。逐行着色只装在原始布局的填充副本上。 */
internal class MessageTextGradientSpan(val gradient: ThemeGradient) : CharacterStyle() {
    override fun updateDrawState(paint: TextPaint) = Unit
}

private class MessageTextShaderSpan(private val shader: Shader) : CharacterStyle() {
    override fun updateDrawState(paint: TextPaint) {
        paint.color = android.graphics.Color.WHITE
        paint.shader = shader
    }
}

internal fun StaticLayout.gradientFillText(text: Spanned): CharSequence {
    val fill = SpannableString(text)
    for (span in text.getSpans(0, text.length, MessageTextGradientSpan::class.java)) {
        val range = MessageTextGradientRange(text.getSpanStart(span), text.getSpanEnd(span), span.gradient)
        fill.removeSpan(span)
        forEachGradientLine(
            range, ::getLineForOffset, ::getLineStart, ::getLineVisibleEnd,
            { Rect(getLineLeft(it), getLineTop(it).toFloat(), getLineRight(it), getLineBottom(it).toFloat()) },
            { start, end -> Path().apply { getSelectionPath(start, end, this) } },
        ) { start, end, bounds ->
            val shader = span.gradient.shader(bounds.size, bounds.topLeft)
            fill.setSpan(MessageTextShaderSpan(shader), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
    return fill
}

internal fun TextMeasurer.measureGradientLayer(
    fill: AnnotatedString,
    layout: TextLayoutResult,
    gradients: List<MessageTextGradientRange>,
): TextLayoutResult {
    val gradientText = buildAnnotatedString {
        append(fill)
        // 渐变层只画命中的字形和线条；普通填充、底色与选择仍由原 Text 绘制。
        addStyle(SpanStyle(color = Color.Transparent, background = Color.Transparent), 0, fill.length)
        for (range in gradients) {
            layout.forEachGradientLine(range) { start, end, bounds ->
                addStyle(SpanStyle(brush = range.gradient.brush(bounds.size, bounds.topLeft)), start, end)
            }
        }
    }
    return measureMessageLayer(gradientText, layout)
}

internal fun TextMeasurer.measureMessageLayer(text: AnnotatedString, layout: TextLayoutResult): TextLayoutResult {
    val input = layout.layoutInput
    return measure(text, style = input.style.copy(shadow = Shadow.None, background = Color.Transparent),
        overflow = input.overflow, maxLines = input.maxLines, softWrap = input.softWrap, density = input.density,
        layoutDirection = input.layoutDirection, fontFamilyResolver = input.fontFamilyResolver, constraints = input.constraints)
}
