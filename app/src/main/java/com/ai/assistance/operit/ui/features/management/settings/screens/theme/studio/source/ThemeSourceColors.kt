package com.ai.assistance.operit.ui.features.management.settings.screens.theme.studio.source

import androidx.compose.ui.graphics.Color

/** 源码使用成对的编辑器底色和语法色，避免角色配色把可编辑代码变成低对比文字。 */
internal data class ThemeSourceColors(
    val background: Color,
    val text: Color,
    val lineNumber: Color,
    val string: Color,
    val keyword: Color,
    val value: Color,
    val function: Color,
    val comment: Color,
    val cursor: Color,
)

private val darkSourceColors = ThemeSourceColors(
    background = Color(0xFF151515),
    text = Color(0xFFE6E6E6),
    lineNumber = Color(0xFFB3B3B3),
    string = Color(0xFFA5D6A7),
    keyword = Color(0xFFC9A7FF),
    value = Color(0xFF80CBC4),
    function = Color(0xFF90CAF9),
    comment = Color(0xFFB0B7C3),
    cursor = Color(0xFFFFB4C3),
)

private val lightSourceColors = ThemeSourceColors(
    background = Color(0xFFFAFAFA),
    text = Color(0xFF24292F),
    lineNumber = Color(0xFF57606A),
    string = Color(0xFF0A5C36),
    keyword = Color(0xFF6F2899),
    value = Color(0xFF0A5369),
    function = Color(0xFF144AA0),
    comment = Color(0xFF57606A),
    cursor = Color(0xFF9C3154),
)

internal fun themeSourceColors(dark: Boolean): ThemeSourceColors =
    if (dark) darkSourceColors else lightSourceColors
