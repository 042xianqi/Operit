package com.ai.assistance.operit.ui.theme.script

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import com.ai.assistance.operit.data.theme.script.ThemeGradient

internal fun ThemeGradient.brush(size: Size, origin: Offset = Offset.Zero): ShaderBrush =
    ShaderBrush(shader(size, origin))

internal fun ThemeGradient.shader(size: Size, origin: Offset): Shader {
    val colors = stops.map { themeColor(it.color) }
    val offsets = stops.map { it.offset }
    return when (type) {
        "linear" -> LinearGradientShader(
            from = origin + Offset(start.x * size.width, start.y * size.height),
            to = origin + Offset(end.x * size.width, end.y * size.height),
            colors = colors,
            colorStops = offsets,
        )
        "radial" -> RadialGradientShader(
            center = origin + Offset(center.x * size.width, center.y * size.height),
            radius = radius * size.minDimension,
            colors = colors,
            colorStops = offsets,
        )
        else -> error("Unknown gradient type")
    }
}
