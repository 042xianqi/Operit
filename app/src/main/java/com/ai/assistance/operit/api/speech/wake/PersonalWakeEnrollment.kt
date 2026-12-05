package com.ai.assistance.operit.api.speech.wake

import android.annotation.SuppressLint
import android.content.Context
import com.ai.assistance.operit.api.speech.audio.OnnxSileroVad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

object PersonalWakeEnrollment {

    @SuppressLint("MissingPermission")
    suspend fun recordOneTemplate(
        context: Context,
        maxRecordMs: Long = 6000L,
        minSpeechMs: Long = 250L,
        endSilenceMs: Long = 350L,
    ): FloatArray? = withContext(Dispatchers.Default) {
        val sampleRate = 16000
        val frameSize = 512

        withPersonalWakeCapture(
            context = context,
            sampleRate = sampleRate,
            frameSize = frameSize,
            vadMode = OnnxSileroVad.Mode.NORMAL,
            speechDurationMs = 60,
        ) { audioRecord, vad ->
            val buffer = ShortArray(frameSize)
            val speech = ArrayList<Short>()

            var seenSpeech = false
            var silenceMsAfterSpeech = 0L
            var speechMs = 0L

            val startedAt = System.currentTimeMillis()
            audioRecord.startRecording()

            while (true) {
                // 切换页签时中止采集，并释放麦克风。
                coroutineContext.ensureActive()
                val now = System.currentTimeMillis()
                if (now - startedAt > maxRecordMs) break

                val read = audioRecord.read(buffer, 0, buffer.size)
                if (read <= 0) continue

                val isSpeech = if (read == frameSize) vad.isSpeech(buffer) else false

                if (isSpeech) {
                    seenSpeech = true
                    silenceMsAfterSpeech = 0L
                    speechMs += (read * 1000L) / sampleRate
                    for (i in 0 until read) {
                        speech.add(buffer[i])
                    }
                } else {
                    if (seenSpeech) {
                        silenceMsAfterSpeech += (read * 1000L) / sampleRate
                        if (silenceMsAfterSpeech >= endSilenceMs) break
                    }
                }
            }

            if (!seenSpeech) return@withPersonalWakeCapture null
            if (speechMs < minSpeechMs) return@withPersonalWakeCapture null

            val pcm = ShortArray(speech.size)
            for (i in pcm.indices) {
                pcm[i] = speech[i]
            }
            PersonalWakeFeatureExtractor.extractFeatures(pcm, pcm.size)
        }
    }
}
