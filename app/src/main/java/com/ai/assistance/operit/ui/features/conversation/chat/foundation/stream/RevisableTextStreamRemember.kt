package com.ai.assistance.operit.ui.features.conversation.chat.foundation.stream

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.ai.assistance.operit.util.stream.MutableSharedStream
import com.ai.assistance.operit.util.stream.Stream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun rememberRevisableTextStream(sourceStream: Stream<String>?): Stream<String>? {
    if (sourceStream == null) return null
    var displayStream by remember(sourceStream) {
        mutableStateOf<Stream<String>?>(MutableSharedStream(replay = Int.MAX_VALUE))
    }

    LaunchedEffect(sourceStream) {
        // 协议过滤、缓存恢复与回滚投影均在后台执行，主线程只切换展示流。
        withContext(Dispatchers.Default) {
            collectRevisableTextStream(sourceStream) { output ->
                withContext(Dispatchers.Main.immediate) { displayStream = output }
            }
        }
    }
    return displayStream
}
