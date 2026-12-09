package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.ai.assistance.operit.ui.common.icons.MaterialIconNameResolver
import com.caverock.androidsvg.SVG
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 渲染完整的 `<svg>` 标签，1:1 对齐 Operit2 `SvgTagRenderer`（`SvgTagRenderer.dart`，68 行）。
 *
 * O2 的语义（源码原文）：
 * - **不把 SVG 内容当 Markdown 解析**，整体交给 SVG 渲染器
 * - 从 `<title>` 取无障碍标签，缺省 `'SVG'`
 * - `XmlDocument.parse` 失败：流式中返回 `SizedBox.shrink()`（什么都不画），完成后返回 `_buildError()`
 * - 成功：`SvgPicture.string(theme: SvgTheme(currentColor: textColor), semanticsLabel: title)`
 * - 外层 `Padding(vertical: 4)` + `Center` + `ConstrainedBox(maxHeight: 360)`，点击开图片预览
 *
 * Kong 侧：`libs.androidsvg` 已在依赖里（`ThemeScriptAssets.kt` 已在用），
 * 因此这里做**真实光栅化渲染**，并把 `currentColor` 替换为当前文字色以对齐 `SvgTheme`。
 * 图标统一走 [MaterialIconNameResolver]（项目自带 2179 图标目录），
 * 不依赖 material-icons-extended（构建已排除）。
 */
@Composable
internal fun SvgTagRenderer(
    xmlContent: String,
    isStreaming: Boolean,
    textColor: Color,
    modifier: Modifier = Modifier,
    onOpenPreview: ((String) -> Unit)? = null,
) {
    val title = remember(xmlContent) { extractSvgTitle(xmlContent) }
    val density = LocalDensity.current.density
    val maxHeightPx = (ChatUiTokens.SvgMaxHeight.value * density).roundToInt()
    // Kong 侧没有可靠的可用宽度来源，用 4 倍最大高度做横向上限，超出按比例缩小。
    val maxWidthPx = maxHeightPx * 4

    val bitmap: Bitmap? =
        remember(xmlContent, textColor, density) {
            SvgLiteDecoder.decode(xmlContent, textColor.toArgb(), maxWidthPx, maxHeightPx)
        }

    if (bitmap == null) {
        // 流式未闭合 / 解析不了：不显示（对齐 O2 SizedBox.shrink）
        if (isStreaming) return
        // 已完成但解析失败：显示 broken_image（对齐 O2 _buildError）
        Box(
            modifier = modifier.fillMaxWidth().padding(vertical = ChatUiTokens.SpaceTiny),
            contentAlignment = Alignment.Center,
        ) {
            val errorIcon = MaterialIconNameResolver.resolveOrNull("broken_image")
            if (errorIcon != null) {
                Icon(
                    imageVector = errorIcon,
                    contentDescription = if (title.isEmpty()) "SVG" else title,
                    tint = textColor,
                    modifier = Modifier.size(24.dp),
                )
            } else {
                Text(
                    text = if (title.isEmpty()) "SVG" else title,
                    fontSize = ChatUiTokens.FontCaptionHalf,
                    color = textColor.copy(alpha = ChatUiTokens.AlphaTertiary),
                )
            }
        }
        return
    }

    val imageBitmap: ImageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(vertical = ChatUiTokens.SpaceTiny)
                .clickable(enabled = onOpenPreview != null) { onOpenPreview?.invoke(xmlContent) },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                bitmap = imageBitmap,
                contentDescription = if (title.isEmpty()) "SVG" else title,
                modifier = Modifier.heightIn(max = ChatUiTokens.SvgMaxHeight),
            )
            if (title.isNotEmpty()) {
                Text(
                    text = title,
                    fontSize = ChatUiTokens.FontCaptionHalf,
                    color = textColor.copy(alpha = ChatUiTokens.AlphaSecondary),
                    modifier = Modifier.padding(top = ChatUiTokens.SpaceTiny),
                )
            }
        }
    }
}

/** 取根元素的 `<title>` 文本，缺省空串（对齐 O2 `getElement('title')?.innerText ?? ''`）。 */
internal fun extractSvgTitle(xmlContent: String): String {
    val match =
        Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(xmlContent) ?: return ""
    return match.groupValues.getOrNull(1)?.trim().orEmpty()
}

/**
 * SVG → Bitmap，用 `androidsvg` 真实渲染。
 *
 * 对齐 O2 `SvgTheme(currentColor: textColor)`：把源码里的 `currentColor`
 * 替换成当前文字色，图标类 SVG（大量使用 `fill="currentColor"`）会跟随主题。
 */
internal object SvgLiteDecoder {

    fun decode(xmlContent: String, tintArgb: Int, maxWidthPx: Int, maxHeightPx: Int): Bitmap? {
        val trimmed = xmlContent.trim()
        // 必须是完整的 <svg ...>...</svg>；未闭合由调用方按流式处理
        if (!trimmed.startsWith("<svg", ignoreCase = true)) return null
        if (!trimmed.endsWith("</svg>", ignoreCase = true)) return null
        return try {
            val tintHex = String.format("#%06X", 0xFFFFFF and tintArgb)
            val source = trimmed.replace("currentColor", tintHex)
            val svg = SVG.getFromString(source)

            var width = svg.documentWidth
            var height = svg.documentHeight
            if (width <= 0f || width.isNaN()) width = 240f
            if (height <= 0f || height.isNaN()) height = 240f

            // 只在超出上限时等比缩小，不放大（与 BoxFit.contain + maxHeight 一致）
            val scale = minOf(1f, maxWidthPx / width, maxHeightPx / height)
            val outWidth = max(1, (width * scale).roundToInt())
            val outHeight = max(1, (height * scale).roundToInt())

            val bitmap = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            svg.renderToCanvas(canvas, RectF(0f, 0f, outWidth.toFloat(), outHeight.toFloat()))
            bitmap
        } catch (error: Throwable) {
            // androidsvg 解析失败（等价 O2 的 XmlException）→ 交给调用方走错误态
            null
        }
    }
}