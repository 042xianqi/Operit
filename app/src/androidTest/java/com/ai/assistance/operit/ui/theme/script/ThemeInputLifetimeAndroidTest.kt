package com.ai.assistance.operit.ui.theme.script

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ai.assistance.operit.data.preferences.ThemePreferenceSnapshot
import com.ai.assistance.operit.data.preferences.ThemePreferenceValues
import com.ai.assistance.operit.data.resources.theme.ThemeScriptBundle
import com.ai.assistance.operit.data.theme.script.ThemeScriptAppearance
import com.ai.assistance.operit.data.theme.script.ThemeScriptManifest
import com.ai.assistance.operit.data.theme.script.ThemeScriptSurface
import com.ai.assistance.operit.data.theme.script.ThemeScriptViewport
import com.ai.assistance.operit.ui.features.conversation.chat.modules.input.agent.AgentChatInputContent
import com.ai.assistance.operit.ui.features.conversation.chat.modules.input.classic.ClassicChatInputContent
import com.ai.assistance.operit.ui.features.conversation.chat.modules.input.common.ChatInputRuntime
import com.ai.assistance.operit.ui.theme.LocalThemePreferenceSnapshot
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 使用真实主题宿主和正式输入组件，覆盖键盘尺寸变化期间的每次主题提交。 */
@RunWith(AndroidJUnit4::class)
class ThemeInputLifetimeAndroidTest {
    @get:Rule val compose = createComposeRule()

    private fun project(placeholder: String) = ThemeScriptBundle(
        ThemeScriptManifest(1, "assets/main.js", appearance = ThemeScriptAppearance(
            1, surfaces = mapOf("input" to ThemeScriptSurface(placeholder = placeholder)),
        )),
        """
            module.exports = {apiVersion: 1, render(context) {
              const base = context.appearance;
              return Object.assign({}, base, {surfaces: Object.assign({}, base.surfaces, {
                input: Object.assign({}, base.surfaces.input, {
                  fillColor: context.viewport.heightDp < 500 ? "#FF334455" : "#FF112233"
                })
              })});
            }};
        """.trimIndent(),
        emptyMap(),
    )

    private fun verifyInput(classic: Boolean, placeholder: String, transparent: Boolean = false) {
        val snapshot = ThemePreferenceSnapshot(source = "input-lifetime-test", values = ThemePreferenceValues.defaultVisual())
        val viewport = mutableStateOf(ThemeScriptViewport.fromPixels(360, 640, 1f, 1f))
        val draft = mutableStateOf(project(placeholder))
        val message = mutableStateOf(TextFieldValue(""))
        val attachmentPanelState = MutableStateFlow(false)
        val updateAttachmentPanelState: (Boolean) -> Unit = { attachmentPanelState.value = it }
        val observed = AtomicReference<ThemeScriptState?>()
        val recording = AtomicBoolean(false)
        val hints = CopyOnWriteArrayList<String>()
        val runtime = ChatInputRuntime(0L, 128f, "Operit", {}, {}, {})
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalThemePreferenceSnapshot provides snapshot) {
                    ThemeScriptHost(snapshot, draft = draft.value, viewport = viewport.value) {
                        val current = LocalThemeScriptState.current
                        val hint = themeScriptInputPlaceholder("default-placeholder")
                        SideEffect {
                            observed.set(current)
                            if (recording.get()) hints += hint
                        }
                        Column {
                            if (classic) {
                                ClassicChatInputContent(
                                    runtime = runtime, userMessage = message.value, onUserMessageChange = { message.value = it },
                                    onSendMessage = {}, onContinueGeneration = {}, continueGenerationEnabled = false,
                                    onQueueMessage = {}, onCancelMessage = {}, isLoading = false, onTakePhoto = {},
                                    chatInputTransparent = transparent,
                                    externalAttachmentPanelState = attachmentPanelState,
                                    onAttachmentPanelStateChange = updateAttachmentPanelState,
                                )
                            } else {
                                AgentChatInputContent(
                                    runtime = runtime, userMessage = message.value, onUserMessageChange = { message.value = it },
                                    onSendMessage = {}, onContinueGeneration = {}, continueGenerationEnabled = false,
                                    onQueueMessage = {}, onCancelMessage = {}, isLoading = false, onTakePhoto = {},
                                    currentChatId = null, inputMenuRuntime = "theme-preview", chatInputTransparent = transparent,
                                    externalAttachmentPanelState = attachmentPanelState,
                                    onAttachmentPanelStateChange = updateAttachmentPanelState,
                                )
                            }
                        }
                    }
                }
            }
        }
        compose.waitUntil(10_000) { observed.get() is ThemeScriptState.Ready }
        if (placeholder.isNotEmpty()) compose.onNodeWithText(placeholder).assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performClick().assertIsFocused()
        compose.runOnIdle {
            recording.set(true)
            viewport.value = ThemeScriptViewport.fromPixels(360, 360, 1f, 1f)
        }
        compose.waitUntil(10_000) {
            (observed.get() as? ThemeScriptState.Ready)?.appearance?.surfaces?.get("input")?.fillColor == "#FF334455"
        }
        compose.onNode(hasSetTextAction()).assertIsFocused().performTextInput("草稿")
        compose.runOnIdle { viewport.value = ThemeScriptViewport.fromPixels(360, 640, 1f, 1f) }
        compose.waitUntil(10_000) {
            (observed.get() as? ThemeScriptState.Ready)?.appearance?.surfaces?.get("input")?.fillColor == "#FF112233"
        }
        compose.onNode(hasSetTextAction()).assertIsFocused().performTextInput("继续")
        compose.runOnIdle {
            assertEquals("草稿继续", message.value.text)
            assertFalse(hints.isEmpty())
            assertTrue("环境更新期间不能出现默认占位符", hints.all { it == placeholder })
            draft.value = project("更新后的占位符")
        }
        compose.waitUntil(10_000) {
            (observed.get() as? ThemeScriptState.Ready)?.appearance?.surfaces?.get("input")?.placeholder == "更新后的占位符"
        }
        compose.onNode(hasSetTextAction()).assertIsFocused().performTextInput("完成")
        compose.runOnIdle {
            assertEquals("草稿继续完成", message.value.text)
            assertTrue(hints.all { it == placeholder || it == "更新后的占位符" })
        }
    }

    @Test fun classicEmptyPlaceholderKeepsFocusAcrossResizeAndDraftEdits() = verifyInput(true, "")
    @Test fun classicCustomPlaceholderKeepsFocusAcrossResizeAndDraftEdits() = verifyInput(true, "写点什么")
    @Test fun agentEmptyPlaceholderKeepsFocusAcrossResizeAndDraftEdits() = verifyInput(false, "")
    @Test fun transparentAgentEmptyPlaceholderKeepsFocusAcrossResizeAndDraftEdits() = verifyInput(false, "", true)
    @Test fun agentCustomPlaceholderKeepsFocusAcrossResizeAndDraftEdits() = verifyInput(false, "写点什么")

    @Test
    fun failedReevaluationStillPublishesFailureAndRemovesThePreviousAppearance() {
        val snapshot = ThemePreferenceSnapshot(source = "input-failure-test", values = ThemePreferenceValues.defaultVisual())
        val draft = mutableStateOf(project("custom"))
        val observed = AtomicReference<ThemeScriptState?>()
        val hint = AtomicReference<String>()
        compose.setContent {
            MaterialTheme {
                ThemeScriptHost(snapshot, draft = draft.value, viewport = ThemeScriptViewport.fromPixels(360, 640, 1f, 1f)) {
                    val current = LocalThemeScriptState.current
                    val placeholder = themeScriptInputPlaceholder("default-placeholder")
                    SideEffect { hint.set(placeholder); observed.set(current) }
                }
            }
        }
        compose.waitUntil(10_000) { observed.get() is ThemeScriptState.Ready }
        compose.runOnIdle { draft.value = draft.value.copy(source = "module.exports={apiVersion:1,render(){throw new Error('expected failure')}};") }
        compose.waitUntil(10_000) { observed.get() is ThemeScriptState.Failed }
        assertEquals("default-placeholder", hint.get())
    }
}
