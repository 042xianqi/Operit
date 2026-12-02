package com.ai.assistance.operit.ui.features.conversation.workspace.editor.overview

import kotlin.math.min
import kotlin.math.roundToInt

/** 右侧诊断概览的视口坐标，不参与文本排版或触摸命中。 */
internal data class EditorDiagnosticOverviewMarker(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

/**
 * 输入一基源码逻辑行号，首末行分别对齐轨道两端，不受软换行或折叠影响。
 * 同一像素的标记只保留一次；源码和诊断的有效性由宿主在提交前核实。
 */
internal fun editorDiagnosticOverviewMarkers(
    errorLines: List<Int>,
    totalLines: Int,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    density: Float,
): List<EditorDiagnosticOverviewMarker> {
    if (totalLines <= 0 || errorLines.isEmpty() ||
        !viewportWidthPx.isFinite() || viewportWidthPx <= 0f ||
        !viewportHeightPx.isFinite() || viewportHeightPx <= 0f ||
        !density.isFinite() || density <= 0f) return emptyList()

    val insetY = min(density * 4f, viewportHeightPx / 4f)
    val trackHeight = viewportHeightPx - insetY * 2f
    val markerHeight = min(density * 2f, trackHeight)
    // 给固定在右侧的 3dp 滚动条留出 2dp 间隔。
    val right = (viewportWidthPx - density * 9f).coerceAtLeast(min(viewportWidthPx, density * 6f))
    val left = (right - density * 6f).coerceAtLeast(0f)
    val travel = (trackHeight - markerHeight).coerceAtLeast(0f)
    val pixelRows = sortedSetOf<Int>()
    for (line in errorLines) {
        if (line !in 1..totalLines) continue
        val fraction = if (totalLines == 1) 0f else (line - 1).toFloat() / (totalLines - 1).toFloat()
        pixelRows.add((insetY + travel * fraction).roundToInt())
    }
    return pixelRows.map { pixel ->
        val top = pixel.toFloat().coerceIn(insetY, insetY + travel)
        EditorDiagnosticOverviewMarker(left, top, right, top + markerHeight)
    }
}