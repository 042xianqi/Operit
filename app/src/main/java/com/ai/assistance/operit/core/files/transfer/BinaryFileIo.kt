package com.ai.assistance.operit.core.files.transfer

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Base64

internal class BinaryReadLimitExceeded(val size: Long, val limit: Long) :
    IOException("Binary read exceeds the $limit-byte limit (at least $size bytes)")

internal class BinaryFileInput(val stream: InputStream, val size: Long?) : Closeable {
    override fun close() = stream.close()
}

internal object BinaryFileIo {
    const val BUFFER_SIZE = 16 * 1024
    const val MAX_INLINE_BYTES = 16 * 1024 * 1024
    private const val HEAP_RESERVE_BYTES = 8L * 1024 * 1024
    private const val HEAP_BYTES_PER_SOURCE_BYTE = 8

    fun inlineByteLimit(): Int {
        val runtime = Runtime.getRuntime()
        return inlineByteLimit(runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory()))
    }

    fun inlineByteLimit(availableHeap: Long): Int {
        // Base64 收集、结果字符串和后续序列化都可能同时占用堆空间。
        val budget = (availableHeap.coerceAtLeast(HEAP_RESERVE_BYTES) - HEAP_RESERVE_BYTES) / HEAP_BYTES_PER_SOURCE_BYTE
        return minOf(budget, MAX_INLINE_BYTES.toLong()).toInt()
    }

    fun encode(input: BinaryFileInput, limit: Int, checkActive: () -> Unit): Pair<String, Long> {
        require(limit in 0..MAX_INLINE_BYTES)
        checkActive()
        requireSizeWithinLimit(input.size, limit.toLong())
        val expectedBytes = input.size ?: minOf(limit, BUFFER_SIZE).toLong()
        val capacity = ((expectedBytes + 2) / 3 * 4).toInt()
        val output = ByteArrayOutputStream(capacity)
        val size = Base64.getEncoder().wrap(output).use { encoder ->
            copy(input.stream, encoder, limit.toLong(), checkActive)
        }
        return output.toString(Charsets.US_ASCII.name()) to size
    }

    fun bytes(input: BinaryFileInput, limit: Long, checkActive: () -> Unit): ByteArray {
        require(limit in 0..MAX_INLINE_BYTES.toLong())
        checkActive()
        requireSizeWithinLimit(input.size, limit)
        val output = ByteArrayOutputStream((input.size ?: minOf(limit, BUFFER_SIZE.toLong())).toInt())
        copy(input.stream, output, limit, checkActive)
        return output.toByteArray()
    }

    private fun requireSizeWithinLimit(size: Long?, limit: Long) {
        if (size != null && size > limit) throw BinaryReadLimitExceeded(size, limit)
    }

    fun copy(
        input: InputStream,
        output: OutputStream,
        limit: Long = Long.MAX_VALUE,
        checkActive: () -> Unit,
    ): Long {
        require(limit >= 0)
        val buffer = ByteArray(if (limit >= BUFFER_SIZE) BUFFER_SIZE else limit.toInt() + 1)
        var copied = 0L
        while (true) {
            checkActive()
            val remaining = limit - copied
            // 多探测一个字节以区分恰好到达上限和仍有内容，超出的字节不会进入结果。
            val requested = if (remaining >= buffer.size) buffer.size else (remaining + 1).toInt()
            val count = input.read(buffer, 0, requested)
            checkActive()
            if (count < 0) return copied
            if (count == 0) throw IOException("Binary input did not advance")
            if (count > remaining) throw BinaryReadLimitExceeded(copied + count, limit)
            output.write(buffer, 0, count)
            copied += count
        }
    }
}
