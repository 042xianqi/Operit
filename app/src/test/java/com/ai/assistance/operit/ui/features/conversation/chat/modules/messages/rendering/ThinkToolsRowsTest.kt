package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering

import com.ai.assistance.operit.ui.common.markdown.MarkdownGroupedItem
import com.ai.assistance.operit.ui.common.markdown.completedProcessEnd
import com.ai.assistance.operit.util.markdown.MarkdownNodeStable
import com.ai.assistance.operit.util.markdown.MarkdownProcessorType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.timeline.shouldSplitChatMessage
import com.ai.assistance.operit.ui.common.markdown.lazy.markdownNodeIdentityKeys
import com.ai.assistance.operit.ui.common.markdown.lazy.splitPlainMarkdownNode

class ThinkToolsRowsTest {
    private fun node(content: String, xml: Boolean = true) = MarkdownNodeStable(
        type = if (xml) MarkdownProcessorType.XML_BLOCK else MarkdownProcessorType.PLAIN_TEXT,
        content = content,
        children = emptyList(),
    )

    private fun tools(count: Int): List<MarkdownNodeStable> = buildList {
        repeat(count) { index ->
            add(node("<tool name=\"read_file\"><param name=\"path\">sample-$index</param></tool>"))
            add(node("<tool_result name=\"read_file\" status=\"success\"><content>result-$index</content></tool_result>"))
        }
    }

    private fun grouper() = ThinkToolsXmlNodeGrouper(
        showThinkingProcess = true,
    )

    @Test
    fun oneLargeGroup_keepsEveryToolAndResultAsIndependentRows() {
        val nodes = tools(100)
        val grouper = grouper()
        val groups = grouper.group(nodes, "test")
        val group = groups.single() as MarkdownGroupedItem.Group
        val rows = buildThinkToolsRows(groups, nodes, mapOf(group.stableKey to true)) {
            grouper.describeGroup(it, nodes, isMessageStreaming = false)
        }
        assertEquals(201, rows.size)
        assertEquals(nodes.indices.toList(), rows.filterIsInstance<ThinkToolsRow.Content>().map { it.index })
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
    }

    @Test
    fun localHeadersStayOnTheirOwnSideOfLongBody() {
        val explanation = "中途说明。".repeat(1000)
        val nodes = listOf(node("前言", xml = false), node("<think>开始思考</think>")) + tools(1) +
            listOf(node(explanation, xml = false), node("<html>其他可见内容</html>"), node("<thinking>再次思考</thinking>")) +
            tools(1) + node("最终正文", xml = false)
        val grouper = grouper()
        val groups = grouper.group(nodes, "test")
        val localGroups = groups.filterIsInstance<MarkdownGroupedItem.Group>()
        assertEquals(listOf(1..3, 6..8), localGroups.map { it.startIndex..it.endIndexInclusive })
        fun rows(expanded: Boolean) = buildThinkToolsRows(groups, nodes, localGroups.associate { it.stableKey to expanded }) {
            grouper.describeGroup(it, nodes, isMessageStreaming = true)
        }
        val expanded = rows(true)
        assertEquals(listOf(1, 1), expanded.filterIsInstance<ThinkToolsRow.Header>().map { it.info.thoughtCount })
        val content = expanded.filterIsInstance<ThinkToolsRow.Content>()
        assertEquals(nodes.indices.toList(), content.map { it.index }.distinct())
        assertEquals(listOf(1, 2, 3, 6, 7, 8), content.filter { it.inGroup }.map { it.index })
        val pieces = content.filter { it.index == 4 }
        assertTrue(pieces.size > 1)
        assertEquals(explanation, pieces.joinToString("") { it.node!!.content })
        assertEquals(markdownNodeIdentityKeys(nodes)[5], content.single { it.index == 5 }.key)
        val collapsed = rows(false)
        assertEquals(content.filterNot { it.inGroup }, collapsed.filterIsInstance<ThinkToolsRow.Content>())
        assertEquals(listOf(0, 1, 4, 5, 6, 9), collapsed.map {
            when (it) {
                is ThinkToolsRow.Header -> it.info.group.startIndex
                is ThinkToolsRow.Content -> it.index
                else -> error("普通消息不产生 Waifu 行")
            }
        }.distinct())
    }

    @Test
    fun nativeA2uiRetainsOriginalIndicesAndKeysInEveryProjection() {
        val card = node("```a2ui\n{}\n```", xml = false).copy(type = MarkdownProcessorType.CODE_BLOCK)
        val nodes = listOf(card, node("前言", xml = false)) + tools(1) +
            listOf(card, node("中途说明", xml = false)) + tools(1) +
            listOf(card, node("答案", xml = false))
        val grouper = grouper()
        val groups = grouper.groupProcessRuns(nodes, hasA2uiOwner = true)
        val localGroups = groups.filterIsInstance<MarkdownGroupedItem.Group>()
        assertEquals(listOf(2..3, 6..7), localGroups.map { it.startIndex..it.endIndexInclusive })
        val end = completedProcessEnd(nodes, hasA2uiOwner = true)
        assertEquals(8, end)
        for (split in listOf(false, true)) {
            fun project(local: Boolean, folded: Boolean) = buildThinkToolsRows(
                groups, nodes, localGroups.associate { it.stableKey to !folded }, hasA2uiOwner = true,
                processEnd = if (local) -1 else end, processExpanded = !folded, splitPlainText = split,
            ) { grouper.describeGroup(it, nodes, isMessageStreaming = local) }
            val all = listOf(project(true, true), project(true, false), project(false, true), project(false, false))
            for (rows in all) {
                val cards = rows.filterIsInstance<ThinkToolsRow.Content>().filter { nodes[it.index] == card }
                assertEquals(listOf(0, 4, 8), cards.map { it.index })
                assertEquals(listOf("CODE_BLOCK-0", "CODE_BLOCK-1", "CODE_BLOCK-2"), cards.map { it.key })
                assertTrue(cards.none { it.inGroup || it.expandProcessContent })
            }
            assertEquals(listOf(0, 1, 4, 5, 8, 9), all[0].filterIsInstance<ThinkToolsRow.Content>().map { it.index })
            assertEquals(listOf(0, 4, 8, 9), all[2].filterIsInstance<ThinkToolsRow.Content>().map { it.index })
            assertTrue(all[2].none { it is ThinkToolsRow.Header })
            assertTrue(all[3].none { it is ThinkToolsRow.Header })
            assertEquals(listOf(2, 3, 6, 7), all[3].filterIsInstance<ThinkToolsRow.Content>()
                .filter { it.expandProcessContent }.map { it.index })
        }
    }

    @Test
    fun eachLocalOverrideOnlyChangesItsOwnRunUntilCompletedControlTakesOver() {
        val nodes = tools(2) + node("已检查，继续处理。", xml = false) + tools(2) +
            node("已处理，开始核对。", xml = false) + tools(2)
        val finishedNodes = nodes + node("核对结果。", xml = false)
        val grouper = grouper()
        val keys = grouper.group(nodes, "test").filterIsInstance<MarkdownGroupedItem.Group>().map { it.stableKey }
        assertEquals(3, keys.toSet().size)
        for (split in listOf(false, true)) {
            fun project(current: List<MarkdownNodeStable>, streaming: Boolean, expanded: Boolean = false, only: Int? = null) =
                buildThinkToolsRows(
                    grouper.group(current, "test"), current, keys.associateWith { it == only?.let { index -> keys[index] } },
                    processEnd = completedProcessEnd(current, streaming = streaming),
                    processExpanded = expanded, splitPlainText = split,
                ) { grouper.describeGroup(it, current, isMessageStreaming = streaming) }
            // 流式与取消落盘的同一序列都没有尾答；收起仍能看到前后各段入口。
            for (streaming in listOf(true, false)) {
                val collapsed = project(nodes, streaming)
                assertEquals(listOf("header-${keys[0]}", "header-${keys[1]}", "header-${keys[2]}"),
                    collapsed.filterIsInstance<ThinkToolsRow.Header>().map { it.key })
                assertEquals(listOf(0, 4, 5, 9, 10), collapsed.map {
                    when (it) {
                        is ThinkToolsRow.Header -> it.info.group.startIndex
                        is ThinkToolsRow.Content -> it.index
                        else -> error("普通消息不产生 Waifu 行")
                    }
                })
                for ((run, indices) in listOf(0..3, 5..8, 10..13).withIndex()) {
                    val opened = project(nodes, streaming, only = run)
                    assertEquals(keys.mapIndexed { index, _ -> index == run }, opened.filterIsInstance<ThinkToolsRow.Header>().map { it.expanded })
                    val content = opened.filterIsInstance<ThinkToolsRow.Content>()
                    assertEquals((indices.toList() + listOf(4, 9)).sorted(), content.map { it.index })
                    assertEquals(indices.toList(), content.filter { it.inGroup }.map { it.index })
                }
            }
            assertEquals(3, project(finishedNodes, streaming = true).filterIsInstance<ThinkToolsRow.Header>().size)
            val folded = project(finishedNodes, streaming = false, only = 1)
            assertEquals(finishedNodes.lastIndex, (folded.single() as ThinkToolsRow.Content).index)
            val opened = project(finishedNodes, streaming = false, expanded = true)
            assertTrue(opened.all { it is ThinkToolsRow.Content && !it.inGroup })
            assertEquals(finishedNodes.indices.toList(), opened.filterIsInstance<ThinkToolsRow.Content>().map { it.index })
            assertEquals(nodes.indices.filter { it !in listOf(4, 9) }, opened.filterIsInstance<ThinkToolsRow.Content>()
                .filter { it.expandProcessContent }.map { it.index })
        }
    }

    @Test
    fun cardOnlyContainersAndHiddenNodesKeepARunCompactButMixedContainersSplitIt() {
        val card = node("```a2ui\n{}\n```", xml = false).copy(type = MarkdownProcessorType.CODE_BLOCK)
        val quote = node("> 原生卡片", xml = false).copy(type = MarkdownProcessorType.BLOCK_QUOTE, children = listOf(card))
        val hidden = node("""<meta provider="openai:responses_reasoning">隐藏协议</meta>""")
        val status = node("""<status type="completion"/>""")
        val nodes = tools(1) + listOf(quote, hidden, status, node(" ", xml = false)) + tools(1)
        val grouper = grouper()
        val runs = grouper.groupProcessRuns(nodes, showStatusTags = false, hasA2uiOwner = true)
        val group = runs.single() as MarkdownGroupedItem.Group
        assertEquals(0..7, group.startIndex..group.endIndexInclusive)
        val content = buildThinkToolsRows(runs, nodes, mapOf(group.stableKey to false), showStatusTags = false, hasA2uiOwner = true) {
            grouper.describeGroup(it, nodes, isMessageStreaming = false)
        }.filterIsInstance<ThinkToolsRow.Content>().single()
        assertEquals(2, content.index)
        assertEquals(markdownNodeIdentityKeys(nodes)[2], content.key)
        assertFalse(content.inGroup)

        val mixed = nodes.toMutableList().apply { this[2] = quote.copy(children = listOf(card, node("引用中的正文", xml = false))) }
        for ((current, hasOwner) in listOf(mixed to true, nodes to false)) {
            val groups = grouper.groupProcessRuns(current, showStatusTags = false, hasA2uiOwner = hasOwner)
            assertEquals(listOf(0..1, 6..7), groups.filterIsInstance<MarkdownGroupedItem.Group>().map { it.startIndex..it.endIndexInclusive })
            assertEquals(MarkdownGroupedItem.Single(2), groups[1])
        }
    }

    @Test
    fun loneThoughtsOnBothSidesOfBodyKeepTheirOwnEntries() {
        val nodes = listOf(node("<think>先思考</think>"), node("中途正文", xml = false), node("<thinking>再思考</thinking>"))
        val grouper = grouper()
        val groups = grouper.group(nodes, "test")
        assertEquals(nodes.indices.map { MarkdownGroupedItem.Single(it) }, groups)
        val rows = buildThinkToolsRows(groups, nodes, emptyMap()) { error("单段思考用自己的入口") }
        assertTrue(rows.all { it is ThinkToolsRow.Content && !it.inGroup && !it.expandProcessContent })
    }

    @Test
    fun appendToStreamingGroup_preservesExistingRowKeys() {
        val grouper = grouper()
        fun rows(nodes: List<MarkdownNodeStable>): List<ThinkToolsRow> {
            val groups = grouper.group(nodes, "test")
            return buildThinkToolsRows(groups, nodes, groups.filterIsInstance<MarkdownGroupedItem.Group>().associate {
                it.stableKey to true
            }) { grouper.describeGroup(it, nodes, isMessageStreaming = false) }
        }
        val before = rows(tools(12))
        val after = rows(tools(13))
        assertEquals(before.map { it.key }, after.take(before.size).map { it.key })
    }

    @Test
    fun messageSplitting_preservesShortMessagesAndIncludesLongPlainText() {
        assertFalse(shouldSplitChatMessage(tools(11)))
        assertTrue(shouldSplitChatMessage(tools(12)))
        assertTrue(shouldSplitChatMessage(listOf(node("正文".repeat(20_000), xml = false))))
    }

    @Test
    fun protocolMetadataRemoval_preservesGroupAndCardIdentities() {
        val markup = listOf(node("<think token=\"sample\">思考</think>")) + tools(2)
        val before = listOf(node("<meta>协议</meta>")) + markup
        assertEquals(markdownNodeIdentityKeys(markup), markdownNodeIdentityKeys(before).drop(1))
        val grouper = grouper()
        val keyBefore = grouper.group(before, "stream").filterIsInstance<MarkdownGroupedItem.Group>().single().stableKey
        val keyAfter = grouper.group(markup, "static").filterIsInstance<MarkdownGroupedItem.Group>().single().stableKey
        assertEquals(keyBefore, keyAfter)
    }

    @Test
    fun hiddenNodes_doNotReserveBubbleRowsAroundVisibleBody() {
        val nodes = listOf(
            node("\n\n", xml = false),
            node("<think>隐藏思考</think>"),
            node("<status type=\"completion\"/>"),
            node("Plan of Action\n完整正文", xml = false),
            node("<meta provider=\"openai:responses_reasoning\">协议</meta>"),
            node("\n", xml = false),
        )
        val groups = nodes.indices.map { MarkdownGroupedItem.Single(it) }
        val rows = buildThinkToolsRows(
            groups, nodes, emptyMap(), showThinkingProcess = false, showStatusTags = false,
        ) { error("正文没有工具分组") }

        val content = rows.single() as ThinkToolsRow.Content
        assertEquals(3, content.index)
        assertEquals("${markdownNodeIdentityKeys(nodes)[3]}/part-0", content.key)
        assertEquals(nodes[3], content.node)
    }

    @Test
    fun largeHiddenProtocol_doesNotSplitShortVisibleReply() {
        val nodes = listOf(
            node("Plan of Action\n正文", xml = false),
            node("<meta provider=\"openai:responses_reasoning\">${"x".repeat(40_000)}</meta>"),
        )
        val visibleNodes = nodes.filter {
            isVisibleChatMarkdownNode(it, showThinkingProcess = true, showStatusTags = true)
        }

        assertEquals(listOf(nodes.first()), visibleNodes)
        assertFalse(shouldSplitChatMessage(visibleNodes))
        val rows = buildThinkToolsRows(nodes.indices.map { MarkdownGroupedItem.Single(it) }, nodes, emptyMap()) {
            error("正文没有工具分组")
        }
        assertEquals(listOf(0), rows.filterIsInstance<ThinkToolsRow.Content>().map { it.index })
    }

    @Test
    fun literalMetaExamplesAndUnknownXml_remainVisible() {
        val example = "<meta provider=\"openai:responses_reasoning\">字面示例</meta>"
        val nodes = listOf(
            node(example, xml = false),
            node(example, xml = false).copy(type = MarkdownProcessorType.CODE_BLOCK),
            node("<meta provider=\"custom\">自定义内容</meta>"),
        )
        val rows = buildThinkToolsRows(nodes.indices.map { MarkdownGroupedItem.Single(it) }, nodes, emptyMap()) {
            error("正文没有工具分组")
        }

        assertEquals(listOf(0, 1, 2), rows.filterIsInstance<ThinkToolsRow.Content>().map { it.index })
    }

    @Test
    fun blankPlainTextChunks_doNotReserveTheFirstBubbleSlice() {
        val nodes = listOf(node(" ".repeat(4096) + "Plan of Action", xml = false))
        val rows = buildThinkToolsRows(listOf(MarkdownGroupedItem.Single(0)), nodes, emptyMap()) {
            error("正文没有工具分组")
        }

        val content = rows.single() as ThinkToolsRow.Content
        assertEquals(0, content.index)
        assertEquals("${markdownNodeIdentityKeys(nodes)[0]}/part-1", content.key)
        assertEquals("Plan of Action", content.node?.content)
    }

    @Test
    fun longPlainText_keepsAllContentWithoutSplittingEmojiSurrogates() {
        val text = "123" + "😀" + "abcdef"
        val chunks = splitPlainMarkdownNode(node(text, xml = false), maxChars = 4)
        assertEquals(text, chunks.joinToString("") { it.content })
        assertTrue(chunks.all { it.content.length <= 4 })
        assertTrue(chunks.dropLast(1).none { it.content.last().isHighSurrogate() })
    }
}
