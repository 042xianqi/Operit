package com.ai.assistance.operit.ui.main.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppInputLifecycleAndroidTest {
    @get:Rule val compose = createComposeRule()

    private class InputOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
    }

    private fun owner(): InputOwner {
        lateinit var result: InputOwner
        compose.runOnUiThread {
            result = InputOwner().apply { registry.currentState = Lifecycle.State.RESUMED }
        }
        return result
    }

    @Test
    fun backgroundClearsFocusAndResumePreservesTheDraftWithoutRefocusing() {
        val owner = owner()
        val draft = mutableStateOf("")
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                    DismissInputOnBackgroundEffect()
                    TextField(draft.value, { draft.value = it }, Modifier.testTag("editor"))
                }
            }
        }
        // 文本输入动作返回 Unit，焦点断言需要在节点上单独执行。
        compose.onNodeWithTag("editor").performClick().performTextInput("保留草稿")
        compose.onNodeWithTag("editor").assertIsFocused()
        compose.runOnIdle { owner.registry.currentState = Lifecycle.State.CREATED }
        compose.onNodeWithTag("editor").assertIsNotFocused()
        compose.runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED }
        compose.onNodeWithTag("editor").assertIsNotFocused().performClick().performTextInput("继续输入")
        compose.runOnIdle { assertEquals("保留草稿继续输入", draft.value) }
    }

    @Test
    fun aTransientPauseDoesNotInterruptEditing() {
        val owner = owner()
        val draft = mutableStateOf("")
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                    DismissInputOnBackgroundEffect()
                    TextField(draft.value, { draft.value = it }, Modifier.testTag("editor"))
                }
            }
        }
        compose.onNodeWithTag("editor").performClick().performTextInput("正在输入")
        compose.runOnIdle { owner.registry.currentState = Lifecycle.State.STARTED }
        compose.onNodeWithTag("editor").assertIsFocused()
        compose.runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED }
        compose.onNodeWithTag("editor").assertIsFocused().performTextInput("没有中断")
        compose.runOnIdle { assertEquals("正在输入没有中断", draft.value) }
    }

    @Test
    fun aDetachedLifecycleOwnerCannotDismissTheCurrentEditor() {
        val previous = owner()
        val current = owner()
        val activeOwner = mutableStateOf(previous)
        val draft = mutableStateOf("")
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides activeOwner.value) {
                    DismissInputOnBackgroundEffect()
                    TextField(draft.value, { draft.value = it }, Modifier.testTag("editor"))
                }
            }
        }
        compose.onNodeWithTag("editor").performClick().assertIsFocused()
        compose.runOnIdle { activeOwner.value = current }
        compose.runOnIdle { previous.registry.currentState = Lifecycle.State.CREATED }
        compose.onNodeWithTag("editor").assertIsFocused()
        compose.runOnIdle { current.registry.currentState = Lifecycle.State.CREATED }
        compose.onNodeWithTag("editor").assertIsNotFocused()
    }
}
