package com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering.tooltiming

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.R
import com.ai.assistance.operit.core.chat.tools.timing.ToolCallExecution
import com.ai.assistance.operit.core.chat.tools.timing.ToolExecutionTiming
import com.ai.assistance.operit.data.preferences.ToolCollapseMode
import com.ai.assistance.operit.ui.common.a2ui.A2uiOwner
import com.ai.assistance.operit.ui.common.a2ui.CardExpress
import com.ai.assistance.operit.ui.common.a2ui.LocalA2uiOwner
import com.ai.assistance.operit.ui.common.format.formatElapsedDuration
import com.ai.assistance.operit.ui.common.markdown.LocalMarkdownRenderMode
import com.ai.assistance.operit.ui.common.markdown.LocalResponseProcessId
import com.ai.assistance.operit.ui.common.markdown.MarkdownRenderMode
import com.ai.assistance.operit.ui.common.markdown.UnifiedMarkdownCanvas
import com.ai.assistance.operit.ui.common.markdown.parseMarkdownToNodes
import com.ai.assistance.operit.ui.common.markdown.toStableNode

import kotlinx.coroutines.runBlocking
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering.CustomXmlRenderer
import com.ai.assistance.operit.ui.features.conversation.chat.modules.messages.rendering.ThinkToolsXmlNodeGrouper
import com.ai.assistance.operit.util.markdown.MarkdownNodeStable
import com.ai.assistance.operit.util.markdown.MarkdownProcessorType
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AggregatedToolProcessAndroidTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun completedInterleavedResponseUsesOneTotalHeaderWithoutInnerProcessToggles() {
        val paths = listOf("first.txt", "second.txt", "third.txt")
        val intro = "回复开头"
        val transition = "现在核对另一份文件"
        val thought = "先检查前两份文件"
        val answer = "这是最终答复"
        val nodes = listOf(
            plainTimingNode(intro),
            xmlTimingNode("<think>$thought</think>"),
            toolTimingCall(paths[0]), toolTimingCall(paths[1]),
            toolTimingResult(0), toolTimingResult(1),
            plainTimingNode(transition),
            toolTimingCall(paths[2]), toolTimingResult(2),
            plainTimingNode(answer),
        )
        // 保留真实的工具计时，验证总标题不混入工具用时。
        val executions = listOf(
            ToolCallExecution(0, ToolExecutionTiming.clockId, 1_000L, 420L, 1_420L),
            ToolCallExecution(1, ToolExecutionTiming.clockId, 1_200L, 320L, 1_520L),
            ToolCallExecution(2, ToolExecutionTiming.clockId, 2_300L, 690L, 2_990L),
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val title = context.getString(R.string.collapse_process_duration, formatElapsedDuration(9_000L))
        val thinkingTitle = context.getString(R.string.thinking_process)
        val toolLabel = context.getString(R.string.tool_call)
        val paramsLabel = context.getString(R.string.tool_call_parameters)
        val close = context.getString(R.string.common_close)
        val expand = context.getString(R.string.collapse_process_show)
        val collapse = context.getString(R.string.collapse_process_hide)
        val header = composeRule.onNodeWithText(title)
        val introNode = composeRule.onNodeWithContentDescription(intro)
        val transitionNode = composeRule.onNodeWithContentDescription(transition)
        val thoughtNode = composeRule.onNodeWithContentDescription(thought, substring = true)
        val answerNode = composeRule.onNodeWithContentDescription(answer)

        composeRule.setContent {
            MaterialTheme {
                // 总用时接管整个前缀，不复用工具耗时标题。
                CompositionLocalProvider(LocalResponseProcessId provides "instrumented-tool-process") {
                    ProcessTimingCanvas(
                        nodes, executions,
                        modifier = Modifier.width(280.dp),
                        collapseCompletedProcess = true,
                        responseDurationMs = 9_000L,
                    )
                }
            }
        }

        composeRule.onAllNodes(hasClickAction()).assertCountEquals(1)
        introNode.assertDoesNotExist()
        answerNode.assertIsDisplayed()
        transitionNode.assertDoesNotExist()
        thoughtNode.assertDoesNotExist()
        paths.forEach { composeRule.onNodeWithContentDescription(it, substring = true).assertDoesNotExist() }
        header.assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, expand))
            .performClick()

        header.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, collapse))
        composeRule.onAllNodes(hasClickAction() and SemanticsMatcher.expectValue(
            SemanticsProperties.StateDescription, context.getString(R.string.common_expand),
        )).assertCountEquals(0)
        introNode.assertIsDisplayed()
        transitionNode.assertIsDisplayed()
        thoughtNode.assertIsDisplayed()
        composeRule.onNodeWithContentDescription(thinkingTitle, useUnmergedTree = true)
            .assertIsDisplayed().assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        answerNode.assertIsDisplayed()
        val rows = paths.map { path ->
            // 精确匹配工具名和参数预览，单项状态或毫秒耗时混入描述都会失败。
            composeRule.onNodeWithContentDescription("$toolLabel: read_file, $paramsLabel: $path")
                .assertIsDisplayed().assertHasClickAction()
        }
        val firstRowTop = rows.first().fetchSemanticsNode().boundsInRoot.top
        val laterRowTop = rows.last().fetchSemanticsNode().boundsInRoot.top
        assertTrue(header.fetchSemanticsNode().boundsInRoot.top < introNode.fetchSemanticsNode().boundsInRoot.top)
        assertTrue(header.fetchSemanticsNode().boundsInRoot.top < firstRowTop)
        assertTrue(firstRowTop < transitionNode.fetchSemanticsNode().boundsInRoot.top)
        assertTrue(transitionNode.fetchSemanticsNode().boundsInRoot.top < laterRowTop)
        assertTrue(laterRowTop < answerNode.fetchSemanticsNode().boundsInRoot.top)

        val singleDurations = listOf(420L, 320L, 690L)
        rows.zip(paths).forEachIndexed { index, (row, path) ->
            row.performClick()
            composeRule.onNodeWithText(path).assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(R.string.tool_timing_detail_elapsed, singleDurations[index])).assertIsDisplayed()
            composeRule.onNodeWithText(close).performClick()
            composeRule.onNodeWithText(path).assertDoesNotExist()
        }
        header.performClick()
        introNode.assertDoesNotExist()
        composeRule.onAllNodes(hasClickAction()).assertCountEquals(1)
        transitionNode.assertDoesNotExist()
        thoughtNode.assertDoesNotExist()
        rows.forEach { it.assertDoesNotExist() }
        answerNode.assertIsDisplayed()
    }
    @Test
    fun intermediateBodyKeepsItsPositionBetweenSeparateLocalControlsUntilFinalAnswerArrives() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val paths = (0 until 6).map { "part-$it.txt" }
        val intro = "开场说明"
        val firstBody = "中间进度说明甲"
        val secondBody = "中间进度说明乙"
        val answer = "末尾最终答复"
        val initial = listOf(
            plainTimingNode(intro),
            toolTimingCall(paths[0]), toolTimingCall(paths[1]), toolTimingResult(0), toolTimingResult(1),
            plainTimingNode(firstBody),
            toolTimingCall(paths[2]), toolTimingCall(paths[3]), toolTimingResult(2), toolTimingResult(3),
            plainTimingNode(secondBody),
            toolTimingCall(paths[4]), toolTimingCall(paths[5]), toolTimingResult(4), toolTimingResult(5),
        )
        val nodes = mutableStateOf(initial)
        val localTitle = context.getString(R.string.tool_timing_simple, context.getString(R.string.tool_timing_completed), 2)
        val totalTitle = context.getString(R.string.collapse_process_duration, formatElapsedDuration(9_000L))
        val headers = composeRule.onAllNodesWithContentDescription(localTitle)
        val first = composeRule.onNodeWithContentDescription(firstBody)
        val second = composeRule.onNodeWithContentDescription(secondBody)
        composeRule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalResponseProcessId provides "intermediate-body-boundaries") {
                    ProcessTimingCanvas(nodes.value, emptyList(), modifier = Modifier.width(280.dp),
                        collapseCompletedProcess = true, responseDurationMs = 9_000L)
                }
            }
        }
        headers.assertCountEquals(3)
        composeRule.onNodeWithText(totalTitle).assertDoesNotExist()
        first.assertIsDisplayed()
        second.assertIsDisplayed()
        paths.forEach { composeRule.onNodeWithContentDescription(it, substring = true).assertDoesNotExist() }
        assertTrue(headers[0].fetchSemanticsNode().boundsInRoot.top < first.fetchSemanticsNode().boundsInRoot.top)
        assertTrue(first.fetchSemanticsNode().boundsInRoot.top < headers[1].fetchSemanticsNode().boundsInRoot.top)
        assertTrue(headers[1].fetchSemanticsNode().boundsInRoot.top < second.fetchSemanticsNode().boundsInRoot.top)
        assertTrue(second.fetchSemanticsNode().boundsInRoot.top < headers[2].fetchSemanticsNode().boundsInRoot.top)
        headers[1].performClick()
        for (index in paths.indices) {
            val row = composeRule.onNodeWithContentDescription(paths[index], substring = true)
            if (index in 2..3) row.assertIsDisplayed() else row.assertDoesNotExist()
        }
        assertTrue(first.fetchSemanticsNode().boundsInRoot.top <
            composeRule.onNodeWithContentDescription(paths[2], substring = true).fetchSemanticsNode().boundsInRoot.top)
        assertTrue(composeRule.onNodeWithContentDescription(paths[3], substring = true).fetchSemanticsNode().boundsInRoot.top <
            second.fetchSemanticsNode().boundsInRoot.top)
        headers[1].performClick()
        composeRule.runOnIdle { nodes.value = initial + plainTimingNode(answer) }
        headers.assertCountEquals(0)
        first.assertDoesNotExist()
        second.assertDoesNotExist()
        composeRule.onNodeWithContentDescription(answer).assertIsDisplayed()
        composeRule.onNodeWithText(totalTitle).performClick()
        first.assertIsDisplayed()
        second.assertIsDisplayed()
        paths.forEach { composeRule.onNodeWithContentDescription(it, substring = true).assertIsDisplayed() }
    }

    @Test
    fun nativeFormStaysVisibleAndKeepsInputThroughBothCollapseModes() = verifyNativeForm { it }

    @Test
    fun quotedNativeFormKeepsInputAndBodyFoldsIndependently() = verifyNativeForm { source ->
        source.lines().joinToString("\n") { "> $it" }
    }

    @Test
    fun listNativeFormKeepsInputAndBodyFoldsIndependently() = verifyNativeForm { source ->
        source.lines().mapIndexed { index, line -> if (index == 0) "- $line" else "  $line" }.joinToString("\n")
    }

    private fun verifyNativeForm(wrap: (String) -> String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cardSource = CardExpress.compile(
            """
                ${'$'}/form = {note:""}
                root = TextField(label="原生表单",value=${'$'}/form/note)
            """.trimIndent(),
        )
        val cardMarkdown = "```a2ui\n$cardSource\n```"
        val answer = "表单后的最后答复"
        val intro = "局部折叠外的前言"
        // 真实文档解析先建立容器子树，表单仍由原 Canvas 入口渲染。
        val markdown = listOf(intro, toolTimingCall("first.txt").content, toolTimingResult(0).content, wrap(cardMarkdown),
            "两次调用之间的正文", toolTimingCall("second.txt").content, toolTimingResult(1).content, answer).joinToString("\n\n")
        val nodes = runBlocking { parseMarkdownToNodes(markdown).map { it.toStableNode() } }
        val owner = A2uiOwner("fold-form-regression-${System.nanoTime()}", 1L, 0, "")
        val mode = mutableStateOf(MarkdownRenderMode.STREAMING)
        val totalTitle = context.getString(R.string.collapse_process_duration, formatElapsedDuration(9_000L))
        val localTitle = context.getString(R.string.tool_timing_simple, context.getString(R.string.tool_timing_completed), 1)
        val input = composeRule.onNode(hasSetTextAction())
        val localHeaders = composeRule.onAllNodesWithContentDescription(localTitle)
        val totalHeader = composeRule.onNodeWithText(totalTitle)
        composeRule.setContent {
            MaterialTheme {
                CompositionLocalProvider(
                    LocalA2uiOwner provides owner,
                    LocalMarkdownRenderMode provides mode.value,
                    LocalResponseProcessId provides owner.chatId,
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        ProcessTimingCanvas(nodes, emptyList(), collapseCompletedProcess = true, responseDurationMs = 9_000L)
                    }
                }
            }
        }
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size == 1 }
        input.performTextReplacement("Remembered form value")
        totalHeader.assertDoesNotExist()
        localHeaders.assertCountEquals(2)
        localHeaders[0].performClick()
        localHeaders[1].performClick()
        input.assertIsDisplayed().assertTextContains("Remembered form value")
        composeRule.onNodeWithContentDescription(intro).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(answer).assertIsDisplayed()
        composeRule.runOnIdle { mode.value = MarkdownRenderMode.STATIC }
        localHeaders.assertCountEquals(0)
        input.assertIsDisplayed().assertTextContains("Remembered form value")
        composeRule.onNodeWithContentDescription(intro).assertDoesNotExist()
        totalHeader.performClick()
        input.assertTextContains("Remembered form value")
        assertTrue(input.fetchSemanticsNode().boundsInRoot.top <
            composeRule.onNodeWithContentDescription(answer).fetchSemanticsNode().boundsInRoot.top)
        totalHeader.performClick()
        input.assertIsDisplayed().assertTextContains("Remembered form value")
        composeRule.onNodeWithContentDescription(answer).assertIsDisplayed()
    }
}

@Composable
internal fun ProcessTimingCanvas(
    nodes: List<MarkdownNodeStable>,
    executions: List<ToolCallExecution>,
    modifier: Modifier = Modifier,
    timingLive: Boolean = false,
    collapseCompletedProcess: Boolean = false,
    responseDurationMs: Long = 0L,
) {
    val grouper = remember {
        ThinkToolsXmlNodeGrouper(showThinkingProcess = true, toolCollapseMode = ToolCollapseMode.ALL)
    }
    grouper.executionTimings = executions
    grouper.toolTimingsLive = timingLive
    val xmlRenderer = remember { CustomXmlRenderer() }
    UnifiedMarkdownCanvas(
        nodes = nodes,
        rendererId = "static-tool-process-regression",
        nodeAnimationStates = emptyMap(),
        textColor = MaterialTheme.colorScheme.onSurface,
        fontSize = 14.sp,
        onLinkClick = null,
        xmlRenderer = xmlRenderer,
        xmlStreamsByIndex = emptyMap(),
        nodeGrouper = grouper,
        enableDialogs = true,
        modifier = modifier,
        collapseCompletedProcess = collapseCompletedProcess,
        responseDurationMs = responseDurationMs,
    )
}

internal fun plainTimingNode(text: String) = MarkdownNodeStable(MarkdownProcessorType.PLAIN_TEXT, text, emptyList())

internal fun xmlTimingNode(xml: String) = MarkdownNodeStable(MarkdownProcessorType.XML_BLOCK, xml, emptyList())

internal fun toolTimingCall(path: String) =
    xmlTimingNode("<tool name=\"read_file\"><param name=\"path\">$path</param></tool>")

internal fun toolTimingResult(index: Int) =
    xmlTimingNode("<tool_result name=\"read_file\" status=\"success\"><content>result-$index</content></tool_result>")
