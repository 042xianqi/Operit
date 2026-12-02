package com.ai.assistance.operit.api.chat.error

import com.ai.assistance.operit.api.chat.llmprovider.OpenAIProvider
import java.io.IOException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenRequestFailureTest {
    @Test
    fun everyRegisteredLocalReasonKeepsItsOwnCodeAndDomain() {
        RequestFailureCode.entries.forEach { code ->
            val failure = TokenRequestFailure.from(RequestFailureException(code, "observed detail"))
            assertEquals(code.code.toString(), failure.code)
            assertEquals(code.type, failure.type)
            assertEquals(code.domain.name, failure.domain)
            assertTrue(failure.message.contains(code.explanation))
            assertNull(failure.httpStatus)
        }
    }

    @Test
    fun nativeDnsErrorIsRecordedWithoutAProviderError() {
        val failure = TokenRequestFailure.from(IOException("wrapped", UnknownHostException("API host")))
        assertEquals("5000", failure.code)
        assertEquals("TRANSPORT", failure.domain)
        assertEquals("host_resolution_failed", failure.type)
    }

    @Test
    fun wrappedHttpStatusIsNotReplacedWithALocalCode() {
        val failure = TokenRequestFailure.from(IOException("retry exhausted", OpenAIProvider.HttpStatusException("Service unavailable", 503)))
        assertEquals(503, failure.httpStatus)
        assertEquals("HTTP", failure.domain)
        assertNull(failure.code)
        assertTrue(failure.message.contains("Service unavailable"))
    }

    @Test
    fun providerBusinessCodeAndTypeRemainSeparateFromLocalCodes() {
        val failure = TokenRequestFailure.from(ProviderResponseException("test", "quota_exceeded", "insufficient_quota", "Quota exhausted"))
        assertEquals("PROVIDER", failure.domain)
        assertEquals("quota_exceeded", failure.code)
        assertEquals("insufficient_quota", failure.type)
        assertEquals("Quota exhausted", failure.message)
        assertNull(failure.httpStatus)
    }

    @Test
    fun unknownExceptionDoesNotInventANetworkCode() {
        val failure = TokenRequestFailure.from(IllegalArgumentException("Invalid local configuration"))
        assertEquals("UNCLASSIFIED", failure.domain)
        assertNull(failure.code)
        assertNull(failure.httpStatus)
        assertEquals("Invalid local configuration", failure.message)
    }

    @Test
    fun storedReasonRemovesCommonCredentialsAndUrlsAndIsBounded() {
        val text = "Bearer secret-bearer api_key=secret-value sk-secret-key https://example.test/path?token=private " + "x".repeat(3000)
        val failure = TokenRequestFailure.from(IOException(text))
        assertFalse(failure.message.contains("secret-bearer"))
        assertFalse(failure.message.contains("secret-value"))
        assertFalse(failure.message.contains("sk-secret-key"))
        assertFalse(failure.message.contains("example.test"))
        assertEquals(2000, failure.message.length)
    }
}
