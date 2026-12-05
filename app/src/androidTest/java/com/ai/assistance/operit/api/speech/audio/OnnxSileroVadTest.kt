package com.ai.assistance.operit.api.speech.audio

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnnxSileroVadTest {
    @Test
    fun continuousSilenceAfterResetAndRepeatedClose() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val silence = ShortArray(512)

        repeat(4) {
            OnnxSileroVad(context).use { vad ->
                repeat(128) { assertFalse(vad.isSpeech(silence)) }
                vad.reset()
                repeat(16) { assertFalse(vad.isSpeech(silence)) }

                // 显式关闭后，退出 use 会再次关闭同一实例。
                vad.close()
            }
        }
    }
}
