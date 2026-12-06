package com.ai.assistance.operit.api.speech.wake

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.ai.assistance.operit.api.speech.audio.OnnxSileroVad

@SuppressLint("MissingPermission")
internal inline fun <T> withPersonalWakeCapture(
    context: Context,
    sampleRate: Int,
    frameSize: Int,
    vadMode: OnnxSileroVad.Mode,
    speechDurationMs: Int,
    block: (AudioRecord, OnnxSileroVad) -> T,
): T = OnnxSileroVad(
    context = context.applicationContext,
    sampleRate = sampleRate,
    frameSize = frameSize,
    mode = vadMode,
    speechDurationMs = speechDurationMs,
    silenceDurationMs = 300,
).use { vad ->
    // 模型加载成功后才打开麦克风，录音初始化失败时也会关闭 VAD。
    val minBufferSize = AudioRecord.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
    )
    val audioRecord = AudioRecord(
        MediaRecorder.AudioSource.MIC,
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
        minBufferSize.coerceAtLeast(frameSize) * 2,
    )
    // release 会停止录音并释放原生录音资源。
    AutoCloseable { audioRecord.release() }.use { block(audioRecord, vad) }
}
