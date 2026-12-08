package com.ai.assistance.operit.ui.theme.script.text

import android.graphics.Typeface
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.CharacterStyle
import android.text.style.ForegroundColorSpan
import android.text.style.MetricAffectingSpan
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ai.assistance.operit.data.theme.script.MessageTextDecoration
import com.ai.assistance.operit.ui.theme.script.ThemeScriptImage
import com.ai.assistance.operit.ui.theme.script.themeColor

/** 供描边绘制识别的片段范围。零宽度在范围内关闭继承的轮廓。 */
internal class MessageTextOutlineSpan(val widthPx: Float, val colorArgb: Int) : CharacterStyle() {
    override fun updateDrawState(paint: TextPaint) = Unit
}

internal class MessageTextLinesSpan(private val underline: Boolean?, private val strikethrough: Boolean?) : CharacterStyle() {
    override fun updateDrawState(paint: TextPaint) {
        underline?.let { paint.isUnderlineText = it }
        strikethrough?.let { paint.isStrikeThruText = it }
    }
}

internal fun decorateNativeMessageText(
    text: CharSequence,
    decorations: List<MessageTextDecoration>,
    assets: Map<String, ThemeScriptImage>,
    density: Density,
): CharSequence {
    if (decorations.isEmpty()) return text
    val result = SpannableStringBuilder(text)
    val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
    for ((start, end, style) in decorations) {
        style.color?.let { result.setSpan(ForegroundColorSpan(themeColor(it).toArgb()), start, end, flags) }
        style.backgroundColor?.let { result.setSpan(BackgroundColorSpan(themeColor(it).toArgb()), start, end, flags) }
        if (style.underline != null || style.strikethrough != null) {
            result.setSpan(MessageTextLinesSpan(style.underline, style.strikethrough), start, end, flags)
        }
        val family = style.family
        val typeface = when {
            family == null -> null
            family.startsWith("asset:") -> (assets.getValue(family.removePrefix("asset:")) as ThemeScriptImage.Font).typeface
            family == "default" -> Typeface.DEFAULT
            else -> Typeface.create(family, Typeface.NORMAL)
        }
        val italic = style.fontStyle?.let { it == "italic" }
        if (typeface != null || style.weight != null || italic != null || style.scale != null || style.letterSpacing != null) {
            result.setSpan(MessageTextMetricsSpan(typeface, style.weight, italic, style.scale,
                style.letterSpacing?.let { with(density) { it.sp.toPx() } }), start, end, flags)
        }
        style.stroke?.let {
            result.setSpan(MessageTextOutlineSpan(with(density) { it.width.dp.toPx() }, themeColor(it.color).toArgb()), start, end, flags)
        }
    }
    for ((start, end, gradient) in decorations.gradientRanges()) {
        result.setSpan(MessageTextGradientSpan(gradient), start, end, flags)
    }
    return result
}

private class MessageTextMetricsSpan(
    private val family: Typeface?,
    private val weight: Int?,
    private val italic: Boolean?,
    private val scale: Float?,
    private val letterSpacingPx: Float?,
) : MetricAffectingSpan() {
    private var lastTypeface: Typeface? = null
    private var styledTypeface: Typeface? = null

    override fun updateDrawState(paint: TextPaint) = apply(paint)
    override fun updateMeasureState(paint: TextPaint) = apply(paint)

    private fun apply(paint: TextPaint) {
        if (family != null || weight != null || italic != null) {
            val base = paint.typeface ?: Typeface.DEFAULT
            if (base != lastTypeface) {
                val resolvedFamily = family ?: base
                val slanted = italic ?: base.isItalic
                styledTypeface = if (Build.VERSION.SDK_INT >= 28) {
                    Typeface.create(resolvedFamily, weight ?: base.weight, slanted)
                } else {
                    val bold = weight?.let { it >= 600 } ?: base.isBold
                    Typeface.create(resolvedFamily, (if (bold) Typeface.BOLD else 0) or (if (slanted) Typeface.ITALIC else 0))
                }
                lastTypeface = base
            }
            paint.typeface = styledTypeface
            if (weight != null) paint.isFakeBoldText = false
            if (italic != null) paint.textSkewX = 0f
        }
        scale?.let { paint.textSize *= it }
        letterSpacingPx?.let { if (paint.textSize > 0f) paint.letterSpacing = it / paint.textSize }
    }
}
