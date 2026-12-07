package com.ai.assistance.operit.ui.features.conversation.chat.modules.attachments

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.R
import com.ai.assistance.operit.ui.features.conversation.chat.modules.input.common.ComposerMenu
import com.ai.assistance.operit.ui.features.conversation.chat.modules.input.common.ComposerMenuButton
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
                            expanded = settingsExpanded.value,
                            anchorInScreen = remember { mutableStateOf(Offset.Unspecified) },
                            onClick = { settingsExpanded.value = !settingsExpanded.value },
                        )
                        ComposerMenuButton(
                            menu = ComposerMenu.Attachment,
                            expanded = attachmentExpanded.value,
                            anchorInScreen = remember { mutableStateOf(Offset.Unspecified) },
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
    fun deviceContextCanReturnToInputAndSelectionClosesThePopup() {
        val visible = mutableStateOf(true)
        var locations = 0
        var memory = 0
        compose.setContent {
            MaterialTheme {
                AttachmentSelector(
                    visible = visible.value,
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