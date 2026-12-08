package com.ai.assistance.operit.ui.theme.script.text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.ai.assistance.operit.data.theme.script.MessageTextBlock
import com.ai.assistance.operit.data.theme.script.MessageTextDecoration
import com.ai.assistance.operit.data.theme.script.MessageTextType
import com.ai.assistance.operit.data.theme.script.ThemeTextDecorators
import com.ai.assistance.operit.ui.theme.script.LocalThemeScriptState
import com.ai.assistance.operit.ui.theme.script.ThemeScriptImage
import com.ai.assistance.operit.ui.theme.script.ThemeScriptState
import com.ai.assistance.operit.ui.theme.script.themeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal val LocalAiMessageTextDecorators = compositionLocalOf { false }

/** 已完成的正文块立即复用缓存。匹配新块时，旧任务的范围不会写入新内容。 */
@Composable
internal fun rememberMessageTextDecorations(
    decorators: ThemeTextDecorators,
    type: MessageTextType,
    blocks: List<MessageTextBlock?>,
): List<List<MessageTextDecoration>> = key(decorators, type, blocks) {
    val cached = remember { blocks.map { block -> if (block == null) emptyList() else decorators.cached(type, block) } }
    val initial = remember { cached.map { it.orEmpty() } }
    // Compose 的内联 key 使用分支表达式返回，避免带标签的提前返回留下无效字节码。
    if (cached.all { it != null }) {
        initial
    } else {
        val ranges by produceState(initial) {
            value = withContext(Dispatchers.Default) {
                blocks.mapIndexed { index, block ->
                    ensureActive()
                    cached[index] ?: decorators.match(type, requireNotNull(block)) { ensureActive() }
                }
            }
        }
        ranges
    }
}

@Composable
internal fun ThemeUserMessageText(text: String, color: Color, style: TextStyle, modifier: Modifier = Modifier) {
    val theme = LocalThemeScriptState.current as? ThemeScriptState.Ready
    if (theme == null || !theme.textDecorators.hasRules(MessageTextType.User)) {
        ThemeText(text, modifier = modifier, color = color, style = style)
        return
    }
    val paragraphs = remember(text) { userMessageBlocks(text) }
    val blocks = remember(paragraphs) { paragraphs.map { it.second } }
    val localRanges = rememberMessageTextDecorations(theme.textDecorators, MessageTextType.User, blocks)
    val ranges = remember(paragraphs, localRanges) {
        paragraphs.flatMapIndexed { index, (offset, _) ->
            localRanges[index].map { range -> range.copy(start = range.start + offset, end = range.end + offset) }
        }
    }
    if (ranges.isEmpty()) {
        ThemeText(text, modifier = modifier, color = color, style = style)
        return
    }

    val targets = themeTextTarget(style, null)
    val resolvedStyle = applyTextTargets(style.merge(TextStyle(color = color)), targets)
    val inheritedStroke = targetTextStroke(LocalThemeTextStroke.current, targets)
    val hasLocalStroke = ranges.any { it.style.stroke != null }
    val hasBackground = ranges.any { it.style.backgroundColor != null }
    val hasOutline = hasLocalStroke || inheritedStroke != null
    val layerBackground = hasBackground && hasOutline
    val gradients = remember(ranges) { ranges.gradientRanges() }
    val fill = remember(text, ranges, resolvedStyle.fontSize, resolvedStyle.textDecoration, layerBackground, theme.images) {
        buildAnnotatedString {
            append(text)
            for ((start, end, decoration) in ranges) {
                addStyle(SpanStyle(
                    color = if (decoration.colorGradient != null) Color.Transparent else decoration.color?.let(::themeColor) ?: Color.Unspecified,
                    background = if (layerBackground) Color.Unspecified else decoration.backgroundColor?.let(::themeColor) ?: Color.Unspecified,
                    textDecoration = messageTextLines(resolvedStyle.textDecoration, decoration.underline, decoration.strikethrough),
                    fontFamily = decoration.family?.let { composeFontFamily(it, theme.images) },
                    fontWeight = decoration.weight?.let(::FontWeight),
                    fontStyle = decoration.fontStyle?.let { if (it == "italic") FontStyle.Italic else FontStyle.Normal },
                    fontSize = if (decoration.scale != null && resolvedStyle.fontSize.isSpecified) {
                        resolvedStyle.fontSize * decoration.scale
                    } else TextUnit.Unspecified,
                    letterSpacing = decoration.letterSpacing?.sp ?: TextUnit.Unspecified,
                ), start, end)
            }
        }
    }
    if (!hasLocalStroke && !layerBackground && gradients.isEmpty()) {
        ThemeText(fill, modifier = modifier, color = color, style = style)
        return
    }

    // 使用同一排版结果确定各绘制层，原 Text 仍处理复制、无障碍和选择。
    val measurer = rememberTextMeasurer(cacheSize = 0)
    var measured by remember(fill) { mutableStateOf<TextLayoutResult?>(null) }
    androidx.compose.material3.Text(
        fill,
        color = Color.Unspecified,
        style = resolvedStyle,
        onTextLayout = { measured = it },
        modifier = modifier.drawWithCache {
            val layout = measured
            val background = if (layout != null && layerBackground) {
                val backgroundText = buildAnnotatedString {
                    append(fill)
                    addStyle(SpanStyle(color = Color.Transparent, textDecoration = TextDecoration.None), 0, fill.length)
                    for ((start, end, decoration) in ranges) {
                        val backgroundColor = decoration.backgroundColor ?: continue
                        addStyle(SpanStyle(background = themeColor(backgroundColor)), start, end)
                    }
                }
                measurer.measureMessageLayer(backgroundText, layout)
            } else null
            val outline = if (layout != null && hasOutline) {
                val input = layout.layoutInput
                val outlineText = buildAnnotatedString {
                    append(fill)
                    val colorOrClear = inheritedStroke?.color ?: Color.Transparent
                    val defaultDrawStyle = inheritedStroke?.let { Stroke(with(input.density) { it.widthDp.dp.toPx() } * 2f, join = StrokeJoin.Round) }
                    addStyle(SpanStyle(color = colorOrClear, drawStyle = defaultDrawStyle, textDecoration = TextDecoration.None), 0, fill.length)
                    for ((start, end, decoration) in ranges) {
                        val stroke = decoration.stroke ?: continue
                        val strokeColor = if (stroke.width > 0f) themeColor(stroke.color) else Color.Transparent
                        addStyle(SpanStyle(color = strokeColor, drawStyle = Stroke(with(input.density) { stroke.width.dp.toPx() } * 2f,
                            join = StrokeJoin.Round)), start, end)
                    }
                }
                measurer.measureMessageLayer(outlineText, layout)
            } else null
            val gradientFill = if (layout != null && gradients.isNotEmpty()) {
                measurer.measureGradientLayer(fill, layout, gradients)
            } else null
            onDrawWithContent {
                background?.let { drawText(it) }
                outline?.let { drawText(it) }
                drawContent()
                gradientFill?.let { drawText(it) }
            }
        },
    )
}

internal fun messageTextLines(base: TextDecoration?, underline: Boolean?, strikethrough: Boolean?): TextDecoration? {
    if (underline == null && strikethrough == null) return null
    return TextDecoration.combine(buildList {
        if (underline ?: (base?.contains(TextDecoration.Underline) == true)) add(TextDecoration.Underline)
        if (strikethrough ?: (base?.contains(TextDecoration.LineThrough) == true)) add(TextDecoration.LineThrough)
    })
}

private fun composeFontFamily(family: String, assets: Map<String, ThemeScriptImage>): FontFamily = when (family) {
    "default" -> FontFamily.Default
    "sans-serif" -> FontFamily.SansSerif
    "serif" -> FontFamily.Serif
    "monospace" -> FontFamily.Monospace
    "cursive" -> FontFamily.Cursive
    else -> (assets.getValue(family.removePrefix("asset:")) as ThemeScriptImage.Font).family
}

private fun userMessageBlocks(text: String): List<Pair<Int, MessageTextBlock>> = buildList {
    var sectionStart = 0
    var index = 0
    fun addBlock(end: Int) {
        if (end - sectionStart in 1..ThemeTextDecorators.MAX_BLOCK_CHARS) {
            add(sectionStart to MessageTextBlock(text.substring(sectionStart, end)))
        }
    }
    while (index < text.length) {
        if (text[index] != '\n') {
            index++
            continue
        }
        val first = index
        var next = index + 1
        while (next < text.length && text[next] in " \t\r") next++
        if (next < text.length && text[next] == '\n') {
            val end = if (first > sectionStart && text[first - 1] == '\r') first - 1 else first
            addBlock(end)
            sectionStart = next + 1
            index = sectionStart
        } else {
            index = next
        }
    }
    addBlock(text.length)
}
