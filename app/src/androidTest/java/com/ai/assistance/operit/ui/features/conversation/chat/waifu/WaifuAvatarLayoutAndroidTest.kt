package com.ai.assistance.operit.ui.features.conversation.chat.waifu

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WaifuAvatarLayoutAndroidTest {
    @get:Rule val compose = createComposeRule()

    @Test fun hiddenTitleStillReservesTheVisibleReplyAvatar() {
        val titleVisible = mutableStateOf(true)
        compose.setContent {
            WaifuAvatarLayout(
                avatarSize = 32.dp, showAvatar = true,
                avatar = { Box(Modifier.size(32.dp).testTag("avatar")) }, modifier = Modifier.testTag("row"),
            ) {
                Column {
                    if (titleVisible.value) Box(Modifier.height(14.dp).fillMaxWidth())
                    Box(Modifier.height(18.dp).fillMaxWidth().testTag("reply"))
                }
            }
        }
        compose.runOnIdle { titleVisible.value = false }
        val row = compose.onNodeWithTag("row").fetchSemanticsNode().boundsInRoot
        val reply = compose.onNodeWithTag("reply").fetchSemanticsNode().boundsInRoot
        val avatar = compose.onNodeWithTag("avatar").fetchSemanticsNode().boundsInRoot
        assertEquals(avatar.bottom, row.bottom, 0.1f)
        assertTrue(reply.height < row.height)
        assertEquals(row.top, reply.top, 0.1f)
    }

    @Test fun tinyBodiesReserveTheActualAvatarSizeBeforeTheNextRow() {
        val sizes = listOf(16.dp, 32.dp, 96.dp)
        compose.setContent {
            Column {
                sizes.forEachIndexed { index, avatarSize ->
                    WaifuAvatarLayout(
                        avatarSize = avatarSize, showAvatar = true,
                        avatar = { Box(Modifier.size(avatarSize).testTag("avatar-$index")) },
                        modifier = Modifier.testTag("row-$index"),
                    ) { Box(Modifier.fillMaxWidth().height(1.dp).testTag("body-$index")) }
                }
            }
        }
        var previousBottom: Float? = null
        sizes.indices.forEach { index ->
            val row = compose.onNodeWithTag("row-$index").fetchSemanticsNode().boundsInRoot
            val body = compose.onNodeWithTag("body-$index").fetchSemanticsNode().boundsInRoot
            val avatar = compose.onNodeWithTag("avatar-$index").fetchSemanticsNode().boundsInRoot
            assertEquals(avatar.bottom, row.bottom, 0.1f)
            assertEquals(row.top, body.top, 0.1f)
            assertTrue(body.height < avatar.height)
            previousBottom?.let { assertTrue(avatar.top >= it) }
            previousBottom = avatar.bottom
        }
    }

    @Test fun tallBodiesKeepTheirNaturalHeight() {
        compose.setContent {
            WaifuAvatarLayout(
                avatarSize = 32.dp, showAvatar = true,
                avatar = { Box(Modifier.size(32.dp).testTag("avatar")) },
                modifier = Modifier.testTag("row"),
            ) { Box(Modifier.fillMaxWidth().height(80.dp).testTag("body")) }
        }
        val row = compose.onNodeWithTag("row").fetchSemanticsNode().boundsInRoot
        val body = compose.onNodeWithTag("body").fetchSemanticsNode().boundsInRoot
        val avatar = compose.onNodeWithTag("avatar").fetchSemanticsNode().boundsInRoot
        assertEquals(body.height, row.height, 0.1f)
        assertTrue(avatar.bottom < row.bottom)
    }

    @Test fun continuationRowsKeepOnlyTheAvatarColumnWidth() {
        compose.setContent {
            WaifuAvatarLayout(
                avatarSize = 48.dp, showAvatar = false,
                avatar = { Box(Modifier.size(48.dp).testTag("avatar")) }, modifier = Modifier.testTag("row"),
            ) { Box(Modifier.height(12.dp).fillMaxWidth().testTag("body")) }
        }
        compose.onNodeWithTag("avatar").assertDoesNotExist()
        val row = compose.onNodeWithTag("row").fetchSemanticsNode().boundsInRoot
        val body = compose.onNodeWithTag("body").fetchSemanticsNode().boundsInRoot
        assertEquals(body.height, row.height, 0.1f)
        assertTrue(body.left > row.left)
    }
}