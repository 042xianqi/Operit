package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/** 光标坐标以窗口为基准，按编辑区可见边界上翻，避开光标所在行。 */
internal fun editorPopupPosition(cursor: IntOffset, bottomLimit: Int = Int.MAX_VALUE, aboveOffset: Int = 0): PopupPositionProvider = object : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val bottom = minOf(windowSize.height, bottomLimit).coerceAtLeast(0)
        val x = cursor.x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val proposed = if (cursor.y + popupContentSize.height <= bottom) cursor.y else cursor.y - popupContentSize.height - aboveOffset
        val y = proposed.coerceIn(0, (bottom - popupContentSize.height).coerceAtLeast(0))
        return IntOffset(x, y)
    }
}

@Composable
internal fun EditorDiagnosticPopup(diagnostic: EditorDiagnostic, offset: IntOffset, bottomLimit: Int, aboveOffset: Int, onDismiss: () -> Unit) {
    Popup(
        popupPositionProvider = editorPopupPosition(offset, bottomLimit, aboveOffset),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false, dismissOnBackPress = true, dismissOnClickOutside = true),
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = .5f)),
            shadowElevation = 6.dp,
            modifier = Modifier.widthIn(max = 300.dp).heightIn(max = 160.dp),
        ) {
            SelectionContainer {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                    Text(diagnostic.message, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}