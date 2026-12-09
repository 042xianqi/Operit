package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.ai.assistance.operit.ui.common.icons.MaterialIconNameResolver
import org.json.JSONObject

/**
 * `<tool_result result_data="{...}">` 的目录列表渲染，1:1 对齐 Operit2
 * `DirectoryListingDisplay`（`ToolDisplayComponents.dart:560-640`）。
 *
 * O2 原文要点：
 * - 触发条件：`display.resultRenderer == directory` **且** `isDirectoryListingData(resultData)`
 *   （`path` 是 String，`entries` 是 List，每项有 `name`/`isDirectory`/`size`）
 * - `Padding(vertical: 4)` + `ConstrainedBox(maxHeight: 240)` + 内部独立滚动
 * - 每行：16dp 图标（`folder_outlined` / `description_outlined`）+ 8dp 间距 + 文件名 + `size B`
 * - 空目录显示空文件夹文案
 *
 * 图标来源：统一走 [MaterialIconNameResolver]（项目内置 2179 个图标目录），
 * 不依赖 material-icons-extended（构建里已排除该依赖）。
 */
@Composable
internal fun DirectoryListingDisplay(
    data: JSONObject,
    modifier: Modifier = Modifier,
    showPath: Boolean = true,
) {
    val path = data.optString("path", "")
    val entries = data.optJSONArray("entries")
    val textStyle =
        MaterialTheme.typography.bodySmall.copy(
            fontWeight = FontWeight.Normal,
            fontSize = ChatUiTokens.FontSmallHalf,
        )
    val secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant

    Column(modifier = modifier.fillMaxWidth().padding(vertical = ChatUiTokens.SpaceTiny)) {
        if (showPath && path.isNotEmpty()) {
            Text(
                text = path,
                style = textStyle,
                color = secondaryColor,
                modifier = Modifier.padding(bottom = ChatUiTokens.SpaceTiny),
            )
        }
        Box(modifier = Modifier.fillMaxWidth().heightIn(max = ChatUiTokens.DirectoryListMaxHeight)) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (entries == null || entries.length() == 0) {
                    Text(
                        text = "空文件夹",
                        style = textStyle,
                        color = secondaryColor,
                    )
                } else {
                    for (index in 0 until entries.length()) {
                        val entry = entries.optJSONObject(index) ?: continue
                        DirectoryEntryRow(entry = entry, textStyle = textStyle, color = secondaryColor)
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectoryEntryRow(
    entry: JSONObject,
    textStyle: androidx.compose.ui.text.TextStyle,
    color: androidx.compose.ui.graphics.Color,
) {
    val name = entry.optString("name", "")
    val isDirectory = entry.optBoolean("isDirectory", false)
    // O2 用 `entry['size'] is num` 校验；取不到时按 -1 处理（不显示大小）
    val size = if (entry.has("size")) entry.optLong("size", -1L) else -1L
    val icon = MaterialIconNameResolver.resolveOrNull(if (isDirectory) "folder" else "description")

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = ChatUiTokens.SpaceTiny),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(ChatUiTokens.ActivityIconSize),
            )
            Spacer(Modifier.width(ChatUiTokens.ActivityIconGap))
        }
        Text(
            text = name,
            style = textStyle,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (!isDirectory && size >= 0) {
            Spacer(Modifier.width(ChatUiTokens.SpaceS))
            Text(
                text = "$size B",
                style = textStyle,
                color = color,
            )
        }
    }
}

/**
 * 判定 `result_data` 是否是合法目录列表，对齐 Operit2 `isDirectoryListingData`。
 *
 * 三个条件必须同时成立：`path` 是字符串、`entries` 是数组、每项都有
 * `name`(String) / `isDirectory`(Boolean) / `size`(Number)。
 */
internal fun isDirectoryListingData(data: JSONObject?): Boolean {
    if (data == null) return false
    if (!data.has("path")) return false
    val entries = data.optJSONArray("entries") ?: return false
    for (index in 0 until entries.length()) {
        val entry = entries.optJSONObject(index) ?: return false
        if (!entry.has("name")) return false
        if (!entry.has("isDirectory")) return false
        if (!entry.has("size")) return false
    }
    return true
}