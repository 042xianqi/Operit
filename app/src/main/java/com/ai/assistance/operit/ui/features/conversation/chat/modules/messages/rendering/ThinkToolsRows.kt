package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ai.assistance.operit.R
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering.tooltiming.ToolTimingSummary
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering.tooltiming.toolTimingTitle
import com.ai.assistance.operit.ui.common.markdown.MarkdownGroupedItem
import com.ai.assistance.operit.ui.common.markdown.lazy.markdownNodeIdentityKeys
import com.ai.assistance.operit.ui.common.markdown.lazy.splitPlainMarkdownNode
import com.ai.assistance.operit.ui.common.markdown.isMarkdownProcessNode
import com.ai.assistance.operit.ui.common.markdown.isNativeA2uiNode
import com.ai.assistance.operit.util.markdown.MarkdownNodeStable
import com.ai.assistance.operit.ui.features.conversation.chat.waifu.WaifuProcessItem
import com.ai.assistance.operit.ui.features.conversation.chat.waifu.waifuProcessItems
import com.ai.assistance.operit.util.markdown.MarkdownProcessorType

internal data class ThinkToolsGroupInfo(
    val group: MarkdownGroupedItem.Group,
    val toolCount: Int,
    val searchCount: Int,
    val autoExpand: Boolean,
    val thoughtCount: Int = 0,
    val timing: ToolTimingSummary = ToolTimingSummary(emptyList()),
)

internal sealed interface ThinkToolsRow {
    val key: String

    data class Header(val info: ThinkToolsGroupInfo, val expanded: Boolean) : ThinkToolsRow {
        override val key: String get() = "header-${info.group.stableKey}"
    }

    data class WaifuHeader(val toolCount: Int, val thoughtCount: Int, val expanded: Boolean) : ThinkToolsRow {
        override val key: String get() = "waifu-process"
    }

    data class WaifuTool(val call: WaifuProcessItem.Tool, override val key: String) : ThinkToolsRow

    data class Content(
        val index: Int,
        val inGroup: Boolean,
        override val key: String,
        val node: MarkdownNodeStable? = null,
        val waifuProcess: Boolean = false,
        val expandProcessContent: Boolean = false,
        val processContentHidden: Boolean = false,
    ) : ThinkToolsRow
}

/** 过程标题和配对工具仍展开为独立懒加载行，长过程不会集中测量全部内容。 */
internal fun buildWaifuProcessRows(
    nodes: List<MarkdownNodeStable>,
    expanded: Boolean,
    showThinkingProcess: Boolean,
): List<ThinkToolsRow> {
    val process = waifuProcessItems(nodes, showThinkingProcess)
    if (process.items.isEmpty()) return emptyList()
    val nodeKeys = markdownNodeIdentityKeys(nodes)
    // 单独一个思考自身已经带原文预览和折叠入口，外层总标题会造成重复嵌套。
    if (process.thoughtCount == 1 && process.items.size == 1) {
        val item = process.items.single()
        return listOf(ThinkToolsRow.Content(item.index, false, nodeKeys[item.index]))
    }
    return buildList {
        add(ThinkToolsRow.WaifuHeader(process.toolCount, process.thoughtCount, expanded))
        if (expanded) process.items.forEach { item ->
            when (item) {
                is WaifuProcessItem.Content -> add(ThinkToolsRow.Content(item.index, true, nodeKeys[item.index], waifuProcess = true))
                is WaifuProcessItem.Tool -> add(ThinkToolsRow.WaifuTool(item, nodeKeys[item.index]))
            }
        }
    }
}

/** 只在原节点序列上投影显隐；原生卡片与普通节点同层，切换主控不搬动卡片。 */
internal fun buildThinkToolsRows(
    groups: List<MarkdownGroupedItem>,
    nodes: List<MarkdownNodeStable>,
    overrides: Map<String, Boolean>,
    showThinkingProcess: Boolean = true,
    showStatusTags: Boolean = true,
    hasA2uiOwner: Boolean = false,
    processEnd: Int = -1,
    processExpanded: Boolean = false,
    forceExpandGroups: Boolean = false,
    splitPlainText: Boolean = true,
    describeGroup: (MarkdownGroupedItem.Group) -> ThinkToolsGroupInfo,
): List<ThinkToolsRow> = buildList {
    val nodeKeys = markdownNodeIdentityKeys(nodes)
    fun addContent(index: Int, inLocalGroup: Boolean = false, localExpanded: Boolean = true) {
        val node = nodes[index]
        if (!isVisibleChatMarkdownNode(node, showThinkingProcess, showStatusTags)) return
        val nativeCard = isNativeA2uiNode(node, hasA2uiOwner)
        val processNode = isMarkdownProcessNode(node, showThinkingProcess)
        // 局部标题只管理过程节点，批次之间的正文仍在原位置，且不使用组内缩进。
        val inGroup = inLocalGroup && processNode
        if (inGroup && !localExpanded) return
        if (!nativeCard && index <= processEnd && !processExpanded) return
        val expandProcessContent = processNode && (inGroup || index <= processEnd)
        if (splitPlainText && node.type == MarkdownProcessorType.PLAIN_TEXT) {
            splitPlainMarkdownNode(node).forEachIndexed { piece, chunk ->
                if (isVisibleChatMarkdownNode(chunk, showThinkingProcess, showStatusTags)) {
                    add(ThinkToolsRow.Content(index, inGroup, "${nodeKeys[index]}/part-$piece", chunk))
                }
            }
        } else {
            add(ThinkToolsRow.Content(
                index, inGroup, nodeKeys[index], expandProcessContent = expandProcessContent,
                processContentHidden = index <= processEnd && !processExpanded,
            ))
        }
    }
    for (item in groups) {
        when (item) {
            is MarkdownGroupedItem.Single -> addContent(item.index)
            is MarkdownGroupedItem.Group -> {
                val useLocalControl = processEnd < 0
                val expanded = if (useLocalControl) {
                    val info = describeGroup(item)
                    val localExpanded = forceExpandGroups || (overrides[item.stableKey] ?: info.autoExpand)
                    add(ThinkToolsRow.Header(info, localExpanded))
                    localExpanded
                } else true
                for (index in item.startIndex..item.endIndexInclusive) {
                    addContent(index, inLocalGroup = useLocalControl, localExpanded = expanded)
                }
            }
        }
    }
}

@Composable
internal fun ThinkToolsHeader(
    row: ThinkToolsRow.Header,
    textColor: Color,
    onToggle: () -> Unit,
    forceExpanded: Boolean = false,
) {
    val rotation by animateFloatAsState(
        targetValue = if (row.expanded) 90f else 0f,
        animationSpec = tween(if (forceExpanded) 0 else 300),
        label = "think-tools-arrow",
    )
    CanvasExpandableHeaderRow(
        title = toolTimingTitle(row.info.timing, row.info.thoughtCount, row.info.searchCount, row.info.toolCount),
        semanticDescription = stringResource(if (row.expanded) R.string.common_collapse else R.string.common_expand),
        expanded = row.expanded,
        titleColor = textColor.copy(alpha = 0.7f),
        rotationDegrees = rotation,
        modifier = Modifier.padding(bottom = 4.dp),
        onClick = onToggle,
    )
}
