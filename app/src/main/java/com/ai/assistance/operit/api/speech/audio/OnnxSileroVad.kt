package com.ai.assistance.operit.api.speech.audio

import ai.onnxruntime.NodeInfo
import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import com.ai.assistance.operit.util.AssetCopyUtils
import com.ai.assistance.operit.util.logging.AppLogger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.ceil

class OnnxSileroVad(
    context: Context,
    private val sampleRate: Int = 16000,
    private val frameSize: Int = 512,
    private val mode: Mode = Mode.NORMAL,
    speechDurationMs: Int = 50,
    silenceDurationMs: Int = 300,
    modelAssetPath: String = "models/silero_vad.onnx",
) : AutoCloseable {

    private companion object {
        private const val TAG = "OnnxSileroVad"
    }

    enum class Mode {
        OFF,
        NORMAL,
        AGGRESSIVE,
        VERY_AGGRESSIVE,
    }

    private val env = OrtEnvironment.getEnvironment()
    private val ownedResources = ArrayList<AutoCloseable>(9)
    private val session: OrtSession
    private val inputs = LinkedHashMap<String, OnnxTensor>()
    private val outputs = LinkedHashMap<String, OnnxTensor>()
    private val audioInput: FloatBuffer
    private val recurrentInputs: List<FloatBuffer>
    private val probabilityOutput: FloatBuffer
    private val recurrentOutputs: List<FloatBuffer>
    private val contextSize: Int
    private var closed = false

    private var speechFramesCount = 0
    private var silenceFramesCount = 0
    private var maxSpeechFramesCount = msToFrames(speechDurationMs)
    private var maxSilenceFramesCount = msToFrames(silenceDurationMs)

    init {
        val modelFile = AssetCopyUtils.copyAssetToCache(context, modelAssetPath)
        try {
            val options = own(OrtSession.SessionOptions()).apply {
                setIntraOpNumThreads(1)
                setInterOpNumThreads(1)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            session = own(env.createSession(modelFile.absolutePath, options))

            val inputNames = session.inputNames
            val inputInfo = session.inputInfo
            fun shapeOf(name: String): LongArray? = (inputInfo[name]?.info as? TensorInfo)?.shape

            val audioName = when {
                "input" in inputNames -> "input"
                "audio" in inputNames -> "audio"
                "x" in inputNames -> "x"
                else -> inputNames.firstOrNull() ?: "input"
            }
            val sampleRateName = when {
                "sr" in inputNames -> "sr"
                "sample_rate" in inputNames -> "sample_rate"
                else -> null
            }
            val modelShape = shapeOf(audioName)
            val modelWindowSize = modelShape?.lastOrNull()?.toInt()
            val inputWindowSize = when {
                modelWindowSize != null && modelWindowSize > 0 -> modelWindowSize
                sampleRate == 16000 && frameSize == 512 -> 512 + 64
                sampleRate == 8000 && frameSize == 256 -> 256 + 32
                else -> frameSize
            }
            require(inputWindowSize >= frameSize) {
                "Silero VAD input window $inputWindowSize is smaller than frame size $frameSize"
            }
            contextSize = inputWindowSize - frameSize
            val audioShape = if (modelShape?.size == 1) {
                longArrayOf(inputWindowSize.toLong())
            } else {
                longArrayOf(1, inputWindowSize.toLong())
            }
            // 固定尺寸的直接缓冲区和输入张量由实例持有，每帧只覆盖其中的样本。
            audioInput = addFloatInput(audioName, inputWindowSize, audioShape)
            sampleRateName?.let { name ->
                val modelRateShape = shapeOf(name)
                val shape = if (modelRateShape?.isEmpty() == true) {
                    longArrayOf()
                } else {
                    normalizeShape(modelRateShape, longArrayOf(1))
                }
                val rate = ByteBuffer.allocateDirect(Long.SIZE_BYTES)
                    .order(ByteOrder.nativeOrder()).asLongBuffer()
                rate.put(0, sampleRate.toLong())
                inputs[name] = own(OnnxTensor.createTensor(env, rate, shape))
            }
            val recurrentNames = when {
                "state" in inputNames -> listOf("state")
                "h" in inputNames && "c" in inputNames -> listOf("h", "c")
                else -> emptyList()
            }
            recurrentInputs = recurrentNames.map { name ->
                val stateWidth = if (name == "state") 128 else 64
                addFloatInput(
                    name,
                    2 * stateWidth,
                    normalizeShape(shapeOf(name), longArrayOf(2, 1, stateWidth.toLong())),
                )
            }

            val outputNodes = session.outputInfo.values.toList()
            // 固定输出张量，避免每帧在 Java 层枚举输出名并复制概率和循环状态。
            probabilityOutput = addFloatOutput(outputNodes.first())
            recurrentOutputs = if (outputNodes.size > recurrentNames.size) {
                recurrentNames.mapIndexed { index, name ->
                    addFloatOutput(outputNodes[index + 1], inputs.getValue(name).info.shape)
                }
            } else {
                emptyList()
            }

            AppLogger.d(
                TAG,
                "Loaded Silero VAD model. inputs=$inputNames outputs=${session.outputNames} " +
                    "inputWindowSize=$inputWindowSize audioShape=${audioShape.toList()}"
            )
        } catch (error: Throwable) {
            closeOwnedResources(error)
            throw error
        }
    }

    @Synchronized
    fun reset() {
        for (i in 0 until contextSize) audioInput.put(i, 0f)
        for (buffer in recurrentInputs) {
            for (i in 0 until buffer.capacity()) buffer.put(i, 0f)
        }
        speechFramesCount = 0
        silenceFramesCount = 0
    }

    @Synchronized
    fun setSpeechDurationMs(ms: Int) {
        maxSpeechFramesCount = msToFrames(ms)
    }

    @Synchronized
    fun setSilenceDurationMs(ms: Int) {
        maxSilenceFramesCount = msToFrames(ms)
    }

    @Synchronized
    fun isSpeech(frame: ShortArray): Boolean {
        if (mode == Mode.OFF) return false
        check(!closed) { "Silero VAD is closed" }
        require(frame.size == frameSize)

        for (i in frame.indices) {
            audioInput.put(contextSize + i, frame[i] / 32768.0f)
        }
        val isSpeechFrame = predictProbability() > threshold()

        // 将本帧末尾的上下文移到下一次推理窗口的开头。
        for (i in 0 until contextSize) {
            audioInput.put(i, audioInput.get(frameSize + i))
        }
        return isContinuousSpeech(isSpeechFrame)
    }

    private fun isContinuousSpeech(isSpeechFrame: Boolean): Boolean {
        if (isSpeechFrame) {
            if (speechFramesCount <= maxSpeechFramesCount) speechFramesCount++

            if (speechFramesCount > maxSpeechFramesCount) {
                silenceFramesCount = 0
                return true
            }
        } else {
            if (silenceFramesCount <= maxSilenceFramesCount) silenceFramesCount++

            if (silenceFramesCount > maxSilenceFramesCount) {
                speechFramesCount = 0
                return false
            } else if (speechFramesCount > maxSpeechFramesCount) {
                return true
            }
        }
        return false
    }

    private fun predictProbability(): Float = session.run(inputs, outputs).use {
        for (index in recurrentOutputs.indices) {
            val input = recurrentInputs[index]
            val output = recurrentOutputs[index]
            if (output.capacity() == input.capacity()) {
                input.put(output)
                input.rewind()
                output.rewind()
            }
        }
        probabilityOutput.get(0)
    }

    private fun addFloatOutput(node: NodeInfo, stateInputShape: LongArray? = null): FloatBuffer {
        val info = node.info
        require(info is TensorInfo && info.type == OnnxJavaType.FLOAT) {
            "Silero VAD output ${node.name} must be a float tensor"
        }
        // 循环状态的动态轴与相应输入一致，概率输出的动态批次固定为 1。
        val shape = info.shape
        for (axis in shape.indices) {
            if (shape[axis] < 0) shape[axis] = stateInputShape?.get(axis) ?: 1L
        }
        val size = Math.toIntExact(shape.fold(1L) { count, dim -> Math.multiplyExact(count, dim) })
        val buffer = ByteBuffer.allocateDirect(Math.multiplyExact(size, Float.SIZE_BYTES))
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        outputs[node.name] = own(OnnxTensor.createTensor(env, buffer, shape))
        return buffer
    }

    private fun addFloatInput(name: String, size: Int, shape: LongArray): FloatBuffer {
        val buffer = ByteBuffer.allocateDirect(Math.multiplyExact(size, Float.SIZE_BYTES))
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        inputs[name] = own(OnnxTensor.createTensor(env, buffer, shape))
        return buffer
    }

    private fun normalizeShape(shape: LongArray?, defaultShape: LongArray): LongArray {
        if (shape == null || shape.isEmpty()) return defaultShape
        return LongArray(shape.size) { i -> shape[i].coerceAtLeast(1L) }
    }

    private fun <T : AutoCloseable> own(resource: T): T {
        ownedResources.add(resource)
        return resource
    }

    private fun closeOwnedResources(initialFailure: Throwable? = null) {
        var failure = initialFailure
        // 关闭顺序是输出张量、输入张量、会话、会话选项。构造失败时也释放之前取得的资源。
        for (i in ownedResources.lastIndex downTo 0) {
            try {
                ownedResources[i].close()
            } catch (error: Throwable) {
                if (failure == null) {
                    failure = error
                } else if (failure !== error) {
                    failure.addSuppressed(error)
                }
            }
        }
        ownedResources.clear()
        inputs.clear()
        outputs.clear()
        if (initialFailure == null && failure != null) throw failure
    }

    private fun threshold(): Float = when (mode) {
        Mode.NORMAL -> 0.5f
        Mode.AGGRESSIVE -> 0.8f
        Mode.VERY_AGGRESSIVE -> 0.95f
        Mode.OFF -> 1f
    }

    private fun msToFrames(ms: Int): Int {
        if (ms <= 0) return 0
        val frameDurationMs = (frameSize * 1000.0) / sampleRate
        return ceil(ms / frameDurationMs).toInt().coerceAtLeast(0)
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        closeOwnedResources()
    }
}
