package com.ai.assistance.operit.data.theme.script

import kotlinx.serialization.Serializable

/** 宿主窗口的只读快照；尺寸先于主题内容确定，不能由装饰或字号设置反向撑大。 */
@Serializable
data class ThemeScriptViewport(
    val widthDp: Float,
    val heightDp: Float,
    val density: Float,
    val fontScale: Float,
    val widthSizeClass: String = classifyWidth(widthDp),
) {
    init {
        require(widthDp.isFinite() && widthDp >= 0f && heightDp.isFinite() && heightDp >= 0f) { "Viewport dimensions must be finite nonnegative dp values" }
        require(density.isFinite() && density > 0f && fontScale.isFinite() && fontScale > 0f) { "Viewport density and fontScale must be finite positive values" }
        require(widthSizeClass == classifyWidth(widthDp)) { "Viewport width class must match its actual width" }
    }

    companion object {
        const val MEDIUM_MIN_WIDTH_DP = 600f
        const val EXPANDED_MIN_WIDTH_DP = 840f
        val widthSizeClasses = listOf("compact", "medium", "expanded")

        fun classifyWidth(widthDp: Float): String {
            require(widthDp.isFinite() && widthDp >= 0f) { "Viewport width must be finite nonnegative dp" }
            return when {
                widthDp < MEDIUM_MIN_WIDTH_DP -> "compact"
                widthDp < EXPANDED_MIN_WIDTH_DP -> "medium"
                else -> "expanded"
            }
        }

        fun fromPixels(width: Int, height: Int, density: Float, fontScale: Float): ThemeScriptViewport {
            require(width >= 0 && height >= 0) { "Viewport pixel dimensions cannot be negative" }
            require(density.isFinite() && density > 0f) { "Viewport density must be finite and positive" }
            return ThemeScriptViewport(width / density, height / density, density, fontScale)
        }
    }
}