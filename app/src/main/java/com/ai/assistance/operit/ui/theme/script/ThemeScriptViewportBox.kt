package com.ai.assistance.operit.ui.theme.script

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import com.ai.assistance.operit.data.theme.script.ThemeScriptViewport

/** 先测宿主边界，再执行主题。内容测量和主题输出不能成为环境输入。 */
@Composable
internal fun ThemeScriptViewportBox(
    modifier: Modifier = Modifier,
    insets: WindowInsets = WindowInsets(0, 0, 0, 0),
    content: @Composable (ThemeScriptViewport) -> Unit,
) {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    BoxWithConstraints(modifier, propagateMinConstraints = true) {
        require(constraints.hasBoundedWidth && constraints.hasBoundedHeight) { "Theme viewport requires a bounded host container" }
        val width = (constraints.maxWidth - insets.getLeft(density, direction) - insets.getRight(density, direction)).coerceAtLeast(0)
        val height = (constraints.maxHeight - insets.getTop(density) - insets.getBottom(density)).coerceAtLeast(0)
        val viewport = remember(width, height, density.density, density.fontScale) {
            ThemeScriptViewport.fromPixels(width, height, density.density, density.fontScale)
        }
        content(viewport)
    }
}