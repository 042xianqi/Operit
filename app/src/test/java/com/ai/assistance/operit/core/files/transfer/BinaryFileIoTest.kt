package com.ai.assistance.operit.core.files.transfer

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CancellationException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BinaryFileIoTest {
    @Test
    fun encodesShortReadsAndAllPaddingLengths() {
        for (size in listOf(0, 1, 2, 3, 16_383, 16_384, 16_385, 32_771)) {
            val bytes = ByteArray(size) { (it * 37).toByte() }
            val stream = object : ByteArrayInputStream(bytes) {
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                    super.read(buffer, offset, minOf(length, 7))
            }
            BinaryFileInput(stream, null).use { source ->
                val (encoded, actualSize) = BinaryFileIo.encode(source, size) {}
                assertEquals(Base64.getEncoder().encodeToString(bytes), encoded)
                assertEquals(size.toLong(), actualSize)
            }
        }
    }

    @Test
    fun usesReportedLengthToFailBeforeAnyReadUnderHeapPressure() {
        val limit = BinaryFileIo.inlineByteLimit(1_068_744)
        val size = 1_359_322L
        val input = object : InputStream() {
            override fun read(): Int = error("超限的流不应读取")
        }
        val failure = assertThrows(BinaryReadLimitExceeded::class.java) {
            BinaryFileIo.encode(BinaryFileInput(input, size), limit) {}
        }
        assertEquals(0, limit)
        assertEquals(size, failure.size)
    }

    @Test
    fun heapBudgetReservesSpaceAndNeverExceedsTheInlineLimit() {
        val reserve = 8L * 1024 * 1024
        assertEquals(0, BinaryFileIo.inlineByteLimit(reserve - 1))
        assertEquals(1, BinaryFileIo.inlineByteLimit(reserve + 8))
        assertEquals(BinaryFileIo.MAX_INLINE_BYTES, BinaryFileIo.inlineByteLimit(Long.MAX_VALUE))
    }

    @Test
    fun detectsGrowthPastLimitEvenWhenSizeIsUnknownOrUnderreported() {
        for (reported in listOf(null, 2L)) {
            val source = BinaryFileInput(byteArrayOf(11, 22, 33).inputStream(), reported)
            val failure = assertThrows(BinaryReadLimitExceeded::class.java) {
                BinaryFileIo.bytes(source, 2) {}
            }
            assertEquals(3L, failure.size)
            assertEquals(2L, failure.limit)
        }
    }

    @Test
    fun preservesExactBytesAndRejectsAStreamThatDoesNotAdvance() {
        val bytes = byteArrayOf(0, -128, -1, 10)
        BinaryFileInput(bytes.inputStream(), bytes.size.toLong()).use { source ->
            assertArrayEquals(bytes, BinaryFileIo.bytes(source, bytes.size.toLong()) {})
        }
        val stuck = object : InputStream() {
            override fun read(): Int = 0
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = 0
        }
        assertThrows(IOException::class.java) { BinaryFileIo.copy(stuck, ByteArrayOutputStream()) {} }
    }

    @Test
    fun cancellationDuringReadDoesNotWriteTheChunkAndClosesTheSource() {
        var cancelled = false
        var closed = false
        val stream = object : ByteArrayInputStream(byteArrayOf(42)) {
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                cancelled = true
                return super.read(buffer, offset, length)
            }
            override fun close() { closed = true }
        }
        val output = ByteArrayOutputStream()
        assertThrows(CancellationException::class.java) {
            BinaryFileInput(stream, 1).use { input ->
                BinaryFileIo.copy(input.stream, output) {
                    if (cancelled) throw CancellationException()
                }
            }
        }
        assertEquals(0, output.size())
        assertTrue(closed)
    }

    @Test
    fun largeTransferUsesFixedChunksAndHashesTheWrittenBytes() {
        val length = BinaryFileIo.MAX_INLINE_BYTES.toLong() + 1_234L
        var available = length
        val input = object : InputStream() {
            override fun read(): Int = error("应成块读取")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                assertTrue(length in 1..BinaryFileIo.BUFFER_SIZE)
                if (available == 0L) return -1
                val chunk = minOf(available, length.toLong()).toInt()
                buffer.fill(0x5A, offset, offset + chunk)
                available -= chunk
                return chunk
            }
        }
        val expected = MessageDigest.getInstance("SHA-256")
        val actual = MessageDigest.getInstance("SHA-256")
        val destination = object : OutputStream() {
            override fun write(oneByte: Int) = error("应成块写入")
            override fun write(buffer: ByteArray, offset: Int, length: Int) {
                assertTrue(length in 1..BinaryFileIo.BUFFER_SIZE)
                expected.update(ByteArray(length) { 0x5A })
            }
        }
        DigestOutputStream(destination, actual).use { output ->
            assertEquals(length, BinaryFileIo.copy(input, output) {})
        }
        assertArrayEquals(expected.digest(), actual.digest())
    }
}
