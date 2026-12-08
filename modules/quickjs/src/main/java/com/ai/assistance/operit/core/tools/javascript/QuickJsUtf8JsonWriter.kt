package com.ai.assistance.operit.core.tools.javascript

import java.io.Writer

internal const val QUICKJS_JSON_CHUNK_BYTES = 8 * 1024

internal class QuickJsUtf8JsonArguments(private val writeArguments: (Writer) -> Unit) {
    @Suppress("unused")
    fun writeToNative() {
        val writer = QuickJsUtf8JsonWriter { bytes, size ->
            QuickJsNativeBridge.nativeAppendJsonArguments(this, bytes, size)
        }
        try {
            writeArguments(writer)
            writer.close()
        } finally {
            // 原生缓冲只活在这次 JNI 调用内，异常退出时也不能再向它写入。
            writer.invalidate()
        }
    }
}

internal class QuickJsUtf8JsonWriter(private val writeChunk: (ByteArray, Int) -> Unit) : Writer() {
    private val bytes = ByteArray(QUICKJS_JSON_CHUNK_BYTES)
    private val owner = Thread.currentThread()
    private var used = 0
    private var highSurrogate = '\u0000'
    private var closed = false

    override fun write(c: Int) {
        checkWritable()
        writeCodeUnit(c.toChar())
    }

    override fun write(str: String) = write(str, 0, str.length)

    override fun write(str: String, off: Int, len: Int) {
        checkRange(str.length, off, len)
        for (index in off until off + len) writeCodeUnit(str[index])
    }

    override fun write(cbuf: CharArray, off: Int, len: Int) {
        checkRange(cbuf.size, off, len)
        for (index in off until off + len) writeCodeUnit(cbuf[index])
    }

    override fun flush() {
        checkWritable()
        flushChunk()
    }

    override fun close() {
        check(Thread.currentThread() === owner)
        if (closed) return
        closed = true
        if (highSurrogate != '\u0000') writeSurrogateEscape(highSurrogate)
        flushChunk()
    }

    fun invalidate() {
        closed = true
    }

    private fun checkWritable() {
        check(Thread.currentThread() === owner && !closed) { "QuickJS JSON writer is not active on this thread" }
    }

    private fun checkRange(length: Int, offset: Int, count: Int) {
        checkWritable()
        if (offset < 0 || count < 0 || offset > length - count) throw IndexOutOfBoundsException()
    }

    private fun writeCodeUnit(unit: Char) {
        if (highSurrogate != '\u0000') {
            val high = highSurrogate
            highSurrogate = '\u0000'
            if (unit.isLowSurrogate()) {
                writeCodePoint(Character.toCodePoint(high, unit))
                return
            }
            writeSurrogateEscape(high)
        }
        when {
            unit.isHighSurrogate() -> highSurrogate = unit
            unit.isLowSurrogate() -> writeSurrogateEscape(unit)
            else -> writeCodePoint(unit.code)
        }
    }

    private fun writeCodePoint(value: Int) {
        when {
            value < 0x80 -> {
                ensureRoom(1)
                putByte(value)
            }
            value < 0x800 -> {
                ensureRoom(2)
                putByte(0xC0 or (value shr 6))
                putContinuation(value)
            }
            value < 0x10000 -> {
                ensureRoom(3)
                putByte(0xE0 or (value shr 12))
                putContinuation(value shr 6)
                putContinuation(value)
            }
            else -> {
                ensureRoom(4)
                putByte(0xF0 or (value shr 18))
                putContinuation(value shr 12)
                putContinuation(value shr 6)
                putContinuation(value)
            }
        }
    }

    private fun writeSurrogateEscape(unit: Char) {
        // JSON 字符串可以保留孤立的 UTF-16 代理单元，不能在转成 UTF-8 时换成问号。
        ensureRoom(6)
        putByte('\\'.code)
        putByte('u'.code)
        val value = unit.code
        val hex = "0123456789abcdef"
        putByte(hex[value shr 12].code)
        putByte(hex[(value shr 8) and 0xF].code)
        putByte(hex[(value shr 4) and 0xF].code)
        putByte(hex[value and 0xF].code)
    }

    private fun putContinuation(value: Int) = putByte(0x80 or (value and 0x3F))

    private fun putByte(value: Int) {
        bytes[used++] = value.toByte()
    }

    private fun ensureRoom(count: Int) {
        if (count > bytes.size - used) flushChunk()
    }

    private fun flushChunk() {
        if (used == 0) return
        writeChunk(bytes, used)
        used = 0
    }
}
