package com.ai.assistance.operit.ui.features.conversation.chat.modules.attachments

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.R
import com.ai.assistance.operit.data.theme.script.ThemeAppearanceState
import com.ai.assistance.operit.data.theme.script.ThemeScriptAppearance
import com.ai.assistance.operit.data.theme.script.ThemeScriptSurface
import com.ai.assistance.operit.data.theme.script.ThemeTextDecorators
import com.ai.assistance.operit.ui.features.conversation.chat.modules.input.common.ComposerMenu
import com.ai.assistance.operit.ui.features.conversation.chat.modules.input.common.ComposerMenuButton
import com.ai.assistance.operit.ui.theme.script.LocalThemeScriptState
import com.ai.assistance.operit.ui.theme.script.ThemeScriptState
import com.ai.assistance.operit.ui.theme.script.rememberComposerMenuMotion
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AttachmentMenuAndroidTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun menuButtonsTickOncePerUserOpening() {
        val attachmentExpanded = mutableStateOf(false)
        val settingsExpanded = mutableStateOf(false)
        val feedback = mutableListOf<HapticFeedbackType>()
        val haptics = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                feedback += hapticFeedbackType
            }
        }
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                    Row {
                        ComposerMenuButton(
                            menu = ComposerMenu.Settings,
                            motion = rememberComposerMenuMotion(settingsExpanded.value) { settingsExpanded.value },
                            onClick = { settingsExpanded.value = !settingsExpanded.value },
                        )
                        ComposerMenuButton(
                            menu = ComposerMenu.Attachment,
                            motion = rememberComposerMenuMotion(attachmentExpanded.value) { attachmentExpanded.value },
                            onClick = { attachmentExpanded.value = !attachmentExpanded.value },
                        )
                    }
                }
            }
        }

        compose.runOnIdle { attachmentExpanded.value = true }
        compose.onNodeWithContentDescription(label(R.string.close)).performClick()
        compose.runOnIdle { assertEquals(emptyList<HapticFeedbackType>(), feedback) }

        compose.onNodeWithContentDescription(label(R.string.add_attachment)).performClick()
        compose.onNodeWithContentDescription(label(R.string.close)).performClick()
        compose.runOnIdle { assertEquals(listOf(HapticFeedbackType.SegmentTick), feedback) }

        compose.onNodeWithContentDescription(label(R.string.settings_options)).performClick()
        compose.onNodeWithContentDescription(label(R.string.close)).performClick()
        compose.runOnIdle {
            assertEquals(listOf(HapticFeedbackType.SegmentTick, HapticFeedbackType.SegmentTick), feedback)
        }
    }

    @Test
    fun popupIgnoresSecondClickBeforeCompositionAndTheBackdropUntilOpen() {
        val requested = MutableStateFlow(false)
        val requests = mutableListOf<Boolean>()
        compose.mainClock.autoAdvance = false
        setAttachmentMenu(requested, popup = true) { expanded ->
            requests += expanded
            requested.value = expanded
        }
        val button = compose.onNodeWithContentDescription(label(R.string.add_attachment))
        val openAction = checkNotNull(button.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        compose.runOnIdle {
            openAction()
            openAction()
            assertEquals(listOf(true), requests)
        }
        compose.mainClock.advanceTimeBy(64)
        val popup = compose.onNode(isPopup(), useUnmergedTree = true)
        popup.performTouchInput { click(Offset(2f, 2f)) }
        compose.runOnIdle { assertEquals(listOf(true), requests) }

        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText(label(R.string.attachment_menu_direct_input)).assertIsDisplayed()
        popup.performTouchInput { click(Offset(2f, 2f)) }
        compose.mainClock.advanceTimeBy(64)
        popup.assertExists()
        popup.performTouchInput { click(Offset(2f, 2f)) }
        compose.runOnIdle { assertEquals(listOf(true, false), requests) }
        compose.mainClock.advanceTimeBy(1_000)
        popup.assertDoesNotExist()
        button.assertIsEnabled()
    }

    @Test
    fun classicGatesBothTransitionsWithoutSelectingTheDisabledThemeAppearance() {
        val requested = MutableStateFlow(false)
        val requests = mutableListOf<Boolean>()
        compose.mainClock.autoAdvance = false
        setAttachmentMenu(requested, popup = false) { expanded ->
            requests += expanded
            requested.value = expanded
        }
        val openButton = compose.onNodeWithContentDescription(label(R.string.add_attachment))
        val closeButton = compose.onNodeWithContentDescription(label(R.string.close))
        openButton.performTouchInput { click() }
        compose.mainClock.advanceTimeBy(64)
        closeButton.assertIsNotEnabled().performTouchInput { click() }
        val image = closeButton.captureToImage().toPixelMap()
        assertEquals(Color.Green, image[image.width / 2, image.height / 6])
        compose.runOnIdle { assertEquals(listOf(true), requests) }

        compose.mainClock.advanceTimeBy(1_000)
        closeButton.assertIsEnabled().performTouchInput { click() }
        compose.mainClock.advanceTimeBy(192)
        openButton.assertIsNotEnabled().performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf(true, false), requests) }
        compose.mainClock.advanceTimeBy(1_000)
        openButton.assertIsEnabled().performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf(true, false, true), requests) }
    }

    private fun setAttachmentMenu(requested: MutableStateFlow<Boolean>, popup: Boolean, onRequest: (Boolean) -> Unit) {
        val theme = ThemeScriptState.Ready(
            ThemeScriptAppearance(apiVersion = 1, surfaces = mapOf("composer.attachment" to ThemeScriptSurface(
                fillColor = "#00FF00",
                states = mapOf("disabled" to ThemeAppearanceState(fillColor = "#777777")),
            ))),
            emptyMap(), ThemeTextDecorators.Empty,
        )
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalThemeScriptState provides theme) {
                    val motion = rememberComposerMenuMotion(requested.collectAsState().value) { requested.value }
                    Column(Modifier.fillMaxSize()) {
                        ComposerMenuButton(ComposerMenu.Attachment, motion, onClick = { onRequest(!motion.expanded) }, classic = !popup)
                        AttachmentSelector(
                            menuMotion = motion,
                            placement = if (popup) AttachmentMenuPlacement.Popup(MaterialTheme.colorScheme.surface) else AttachmentMenuPlacement.Inline,
                            onContinueGeneration = {}, continueGenerationEnabled = false,
                            onAttachImage = {}, onAttachFile = {}, onAttachScreenContent = {}, onTakePhoto = {},
                            onDismiss = { onRequest(false) },
                        )
                    }
                }
            }
        }
    }

    @Test
    fun deviceContextCanReturnToInputAndSelectionClosesThePopup() {
        val visible = mutableStateOf(true)
        var locations = 0
        var memory = 0
        compose.setContent {
            MaterialTheme {
                AttachmentSelector(
                    menuMotion = rememberComposerMenuMotion(visible.value) { visible.value },
                    placement = AttachmentMenuPlacement.Popup(MaterialTheme.colorScheme.surface),
                    onContinueGeneration = { error("禁用时不应继续生成") },
                    continueGenerationEnabled = false,
                    onAttachImage = {},
                    onAttachFile = {},
                    onAttachScreenContent = {},
                    onAttachLocation = { locations++ },
                    onAttachMemory = { memory++ },
                    onTakePhoto = {},
                    onDismiss = { visible.value = false },
                )
            }
        }

        compose.onNodeWithText(label(R.string.chat_continue_generation)).assertIsNotEnabled()
        compose.onNodeWithText(label(R.string.attachment_menu_device_perception)).performClick()
        compose.onNodeWithText(label(R.string.attachment_screen_content)).assertIsDisplayed()
        compose.onNodeWithText(label(R.string.attachment_notifications)).assertIsDisplayed()
        compose.onNodeWithText(label(R.string.back)).performClick()
        compose.onNodeWithText(label(R.string.attachment_menu_direct_input)).assertIsDisplayed()

        compose.onNodeWithText(label(R.string.attachment_menu_device_perception)).performClick()
        compose.onNodeWithText(label(R.string.attachment_location)).performClick()
        compose.onNodeWithText(label(R.string.attachment_location)).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, locations)
            visible.value = true
        }
        compose.onNodeWithText(label(R.string.attachment_memory)).performClick()
        compose.runOnIdle { assertEquals(1, memory) }
    }

    @Test
    fun packageSearchUsesDisplayNameIdAndDescriptionAndReturnsTheOriginalId() {
        val options = listOf(
            AttachmentPackageOption("paper_tools", "Paper Tools", "Bibliography lookup", AttachmentPackageKind.PACKAGE),
            AttachmentPackageOption("photo_sorter", "Photo Sorter", "Album organization", AttachmentPackageKind.SKILL),
            AttachmentPackageOption("server_a", "Remote Index", "Remote queries", AttachmentPackageKind.MCP),
        )
        var selected: String? = null
        compose.setContent {
            MaterialTheme { AttachmentPackageList(options, onPackageSelected = { selected = it }) }
        }

        val search = compose.onNode(hasSetTextAction())
        search.performTextReplacement("  paper_TOOLS ")
        compose.onNodeWithText("Paper Tools").assertIsDisplayed()
        compose.onNodeWithText("Photo Sorter").assertDoesNotExist()
        search.performTextReplacement("REMOTE INDEX")
        compose.onNodeWithText("Remote Index").assertIsDisplayed()
        search.performTextReplacement("unmatched")
        compose.onNodeWithText(label(R.string.attachment_package_search_empty)).assertIsDisplayed()
        compose.onNodeWithContentDescription(label(R.string.clear_search)).performClick()
        compose.onNodeWithText("Paper Tools").assertIsDisplayed()
        search.performTextReplacement("organization")
        compose.onNodeWithText("Photo Sorter").performClick()
        compose.runOnIdle { assertEquals("photo_sorter", selected) }
    }

    private fun label(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
}