package com.ai.assistance.operit.util.network

import com.ai.assistance.operit.util.SandboxPackageInstallerFiles
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HttpMultiPartDownloaderTest {
    @get:Rule val temporary = TemporaryFolder()
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun url() = server.url("/document.md").toString()

    private fun serve(payload: ByteArray, fullResponseFor: (Long) -> Boolean = { false }) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    return MockResponse()
                        .setHeader("Content-Length", payload.size)
                        .setHeader("Accept-Ranges", "bytes")
                }
                val requested = Regex("bytes=([0-9]+)-([0-9]+)")
                    .matchEntire(request.getHeader("Range").orEmpty())
                    ?: return MockResponse().setResponseCode(400)
                val start = requested.groupValues[1].toInt()
                val end = requested.groupValues[2].toInt()
                if (fullResponseFor(start.toLong())) {
                    return MockResponse().setBody(Buffer().write(payload))
                }
                return MockResponse().setResponseCode(206)
                    .setHeader("Content-Range", "bytes $start-$end/${payload.size}")
                    .setBody(Buffer().write(payload.copyOfRange(start, end + 1)))
            }
        }
    }

    private fun assertInstalledBytes(payload: ByteArray, destination: File) {
        assertArrayEquals(payload, destination.readBytes())
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update("blob ${payload.size}\u0000".toByteArray(Charsets.UTF_8))
        val sha = digest.digest(payload).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        SandboxPackageInstallerFiles.verifyGitBlob(destination.path, payload.size.toLong(), sha)
        assertTrue(temporary.root.listFiles().orEmpty().none { it.name.contains(".part.") })
    }

    @Test(timeout = 10000)
    fun fullResponsesToAllFourRangesProduceOneVerifiedDocument() {
        // 使用实机故障相同的字节数，旧逻辑会将文件扩展到 15439 字节。
        val payload = ByteArray(8821) { ((it * 31) % 251).toByte() }
        serve(payload) { true }
        val destination = temporary.root.resolve("ffmpeg.md")
        val progress = CopyOnWriteArrayList<Pair<Long, Long>>()

        HttpMultiPartDownloader.download(url(), destination, threadCount = 4) { downloaded, total ->
            progress += downloaded to total
        }

        assertInstalledBytes(payload, destination)
        assertTrue(progress.all { (downloaded, total) -> downloaded <= total })
        assertEquals(payload.size.toLong() to payload.size.toLong(), progress.last())
        assertEquals(5, server.requestCount)
    }

    @Test(timeout = 10000)
    fun partialResponsesAndMixedFullResponsesPreserveBinaryBytes() {
        val payload = ByteArray(1027) { (it % 256).toByte() }
        val responseModes = listOf<(Long) -> Boolean>({ false }, { start -> start == 257L })
        for (fullResponseFor in responseModes) {
            serve(payload, fullResponseFor)
            val destination = temporary.newFile()
            HttpMultiPartDownloader.download(url(), destination, threadCount = 4)
            assertInstalledBytes(payload, destination)
        }
    }

    @Test(timeout = 10000)
    fun filesSmallerThanTheThreadCountFinishAllActualSegments() {
        for (size in 1..3) {
            val payload = ByteArray(size) { (it + 1).toByte() }
            serve(payload) { true }
            val destination = temporary.newFile()
            HttpMultiPartDownloader.download(url(), destination, threadCount = 8)
            assertInstalledBytes(payload, destination)
        }
    }

    @Test
    fun fullResponseAppendsOnlyTheMissingBytesOfABoundedSegment() {
        val payload = "0123456789".toByteArray()
        server.enqueue(MockResponse().setBody(Buffer().write(payload)))
        val destination = temporary.newFile().apply { writeText("23") }
        val progress = AtomicLong()

        HttpMultiPartDownloader.downloadSegment(
            url(), destination, startInclusive = 4, endInclusive = 6, append = true,
            onChunk = { progress.addAndGet(it.toLong()) }
        )

        assertEquals("23456", destination.readText())
        assertEquals(3L, progress.get())
        assertEquals("bytes=4-6", server.takeRequest().getHeader("Range"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun fullChunkedResponseSupportsAnOpenEndedResume() {
        server.enqueue(MockResponse().setChunkedBody("0123456789", 2))
        val destination = temporary.newFile().apply { writeText("0123") }
        HttpMultiPartDownloader.downloadSegment(url(), destination, startInclusive = 4, append = true)
        assertEquals("0123456789", destination.readText())
        assertEquals("bytes=4-", server.takeRequest().getHeader("Range"))
    }

    @Test
    fun rejectsMissingMalformedAndMismatchedContentRangesBeforeWriting() {
        val invalidRanges = listOf(
            null, "invalid", "bytes 1-3/10", "bytes 2-5/10", "bytes 2-4/4",
            "bytes 2-4/9223372036854775808"
        )
        for (range in invalidRanges) {
            val response = MockResponse().setResponseCode(206).setBody("234")
            if (range != null) response.setHeader("Content-Range", range)
            server.enqueue(response)
            val destination = temporary.newFile().apply { writeText("existing") }
            assertThrows(IOException::class.java) {
                HttpMultiPartDownloader.downloadSegment(url(), destination, startInclusive = 2, endInclusive = 4)
            }
            assertEquals("existing", destination.readText())
        }
    }

    @Test
    fun rejectsARangeWhoseContentLengthConflictsWithItsHeader() {
        server.enqueue(MockResponse().setResponseCode(206)
            .setHeader("Content-Range", "bytes 2-4/10").setBody("23"))
        assertThrows(IOException::class.java) {
            HttpMultiPartDownloader.downloadSegment(url(), temporary.newFile(), startInclusive = 2, endInclusive = 4)
        }
    }

    @Test
    fun rejectsTruncatedAndOversizedChunkedPartialBodies() {
        for (body in listOf("23", "2345")) {
            server.enqueue(MockResponse().setResponseCode(206)
                .setHeader("Content-Range", "bytes 2-4/10").setChunkedBody(body, 2))
            assertThrows(IOException::class.java) {
                HttpMultiPartDownloader.downloadSegment(url(), temporary.newFile(), startInclusive = 2, endInclusive = 4)
            }
        }
    }

    @Test
    fun rejectsFullBodiesThatEndBeforeOrInsideTheRequestedRange() {
        for (body in listOf("0", "012")) {
            server.enqueue(MockResponse().setChunkedBody(body, 1))
            assertThrows(EOFException::class.java) {
                HttpMultiPartDownloader.downloadSegment(url(), temporary.newFile(), startInclusive = 2, endInclusive = 4)
            }
        }
    }

    @Test(timeout = 10000)
    fun aFailedSegmentRemovesTheDestinationAndAllPartFiles() {
        val payload = ByteArray(17) { it.toByte() }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    return MockResponse().setHeader("Content-Length", payload.size)
                        .setHeader("Accept-Ranges", "bytes")
                }
                return MockResponse().setResponseCode(206)
                    .setHeader("Content-Range", "bytes 0-0/17").setBody("x")
            }
        }
        val destination = temporary.root.resolve("failed.md")
        assertThrows(RuntimeException::class.java) { HttpMultiPartDownloader.download(url(), destination) }
        assertFalse(destination.exists())
        assertTrue(temporary.root.listFiles().orEmpty().none { it.name.contains(".part.") })
    }

    @Test
    fun cancellationWhileSkippingAFullResponsePreservesExistingBytes() {
        server.enqueue(MockResponse().setBody("0123456789"))
        val destination = temporary.newFile().apply { writeText("existing") }
        assertThrows(InterruptedException::class.java) {
            HttpMultiPartDownloader.downloadSegment(
                url(), destination, startInclusive = 4, endInclusive = 6,
                append = true, isCancelled = { true }
            )
        }
        assertEquals("existing", destination.readText())
    }

    @Test
    fun ordinarySingleDownloadsKeepWholeKnownAndUnknownLengthBodies() {
        for (response in listOf(MockResponse().setBody("whole"), MockResponse().setChunkedBody("whole", 2))) {
            server.enqueue(response)
            val destination = temporary.newFile()
            HttpMultiPartDownloader.downloadSegment(url(), destination)
            assertEquals("whole", destination.readText())
        }
    }
}
