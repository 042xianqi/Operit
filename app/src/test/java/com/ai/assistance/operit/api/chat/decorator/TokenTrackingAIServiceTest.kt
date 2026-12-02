package com.ai.assistance.operit.api.chat.decorator

import com.ai.assistance.operit.api.chat.error.FirstTokenTimeoutException
import com.ai.assistance.operit.api.chat.error.RequestFailureCode
import com.ai.assistance.operit.api.chat.error.RequestFailureException
import com.ai.assistance.operit.api.chat.llmprovider.OpenAIProvider
import com.ai.assistance.operit.data.model.FunctionType
import com.ai.assistance.operit.data.model.TokenRequestLogEntity
import com.ai.assistance.operit.data.stats.ProviderUsageSnapshot
import com.ai.assistance.operit.data.stats.TokenRequestSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenTrackingAIServiceTest {
    private fun tracker() = TokenTrackingAIService.RequestTracker(
        "config", "OPENAI:model", 3L, TokenRequestSource(FunctionType.TRANSLATION, "worker-model"),
    )

    @Test
    fun successLinksOnlyFinalAttemptAndPreservesUnknownComponents() {
        val request = tracker()
        request.onUsage(ProviderUsageSnapshot(totalInputTokens = 900L, source = "api"), 1)
        request.onUsage(ProviderUsageSnapshot(totalInputTokens = 12L, outputTokens = 0L, source = "api"), 2)
        request.onSuccess(2)
        val result = requireNotNull(request.finish(null))
        val fact = requireNotNull(result.fact)
        assertEquals(TokenRequestLogEntity.SUCCESS, result.log.status)
        assertEquals(result.log.requestId, fact.requestId)
        assertEquals(result.log.startedAtMs, fact.occurredAtMs)
        assertEquals(12L, fact.totalInputTokens)
        assertNull(fact.uncachedInputTokens)
        assertNull(fact.cachedInputTokens)
        assertEquals(0L, fact.outputTokens)
        assertEquals("1,2", result.log.observedAttemptNumbers)
        assertEquals("TRANSLATION", result.log.functionType)
        assertEquals("worker-model", result.log.executionModel)
        assertNull(request.finish(null))
    }

    @Test
    fun failedRequestKeepsConfirmedUsageWithoutSuccessfulFact() {
        val request = tracker()
        request.onUsage(ProviderUsageSnapshot(totalInputTokens = 7L, source = "api"), 2)
        val result = requireNotNull(request.finish(TokenRequestLogEntity.FAILED))
        assertEquals(TokenRequestLogEntity.FAILED, result.log.status)
        assertEquals(7L, result.log.totalInputTokens)
        assertEquals(2, result.log.usageAttempt)
        assertEquals("2", result.log.observedAttemptNumbers)
        assertNull(result.fact)
    }

    @Test
    fun cancellationOverridesFinalizedSuccessWithoutErasingKnownUsage() {
        val request = tracker()
        request.onUsage(ProviderUsageSnapshot(outputTokens = 5L, source = "api"), 1)
        request.onSuccess(1)
        request.cancel()
        val result = requireNotNull(request.finish(null))
        assertEquals(TokenRequestLogEntity.CANCELLED, result.log.status)
        assertEquals(5L, result.log.outputTokens)
        assertNull(result.fact)
    }

    @Test
    fun normalStreamCompletionDoesNotInventSuccessOrTokens() {
        val result = requireNotNull(tracker().finish(null))
        assertEquals(TokenRequestLogEntity.COMPLETED, result.log.status)
        assertNull(result.log.totalInputTokens)
        assertNull(result.log.outputTokens)
        assertNull(result.log.observedAttemptNumbers)
        assertNull(result.fact)
    }

    @Test
    fun finalizedSuccessWithoutUsageIsStillNotAUsageFact() {
        val request = tracker()
        request.onSuccess(null)
        val result = requireNotNull(request.finish(null))
        assertEquals(TokenRequestLogEntity.SUCCESS, result.log.status)
        assertNull(result.fact)
    }

    @Test
    fun completeSnapshotRevokesPreviouslyKnownFields() {
        val request = tracker()
        request.onUsage(ProviderUsageSnapshot(outputTokens = 50L, source = "api"), 1)
        request.onUsage(ProviderUsageSnapshot(totalInputTokens = 8L, completeSnapshot = true, source = "api"), 1)
        request.onSuccess(1)
        val result = requireNotNull(request.finish(null))
        val fact = requireNotNull(result.fact)
        assertEquals(8L, fact.totalInputTokens)
        assertNull(result.log.outputTokens)
        assertNull(fact.outputTokens)
    }

    @Test
    fun firstTextLatencyRequiresActualNonemptyOutput() {
        val request = tracker()
        request.onText("")
        val empty = requireNotNull(request.finish(null))
        assertNull(empty.log.firstTokenLatencyMs)
        val next = tracker()
        next.onText("first")
        val result = requireNotNull(next.finish(null))
        assertNotNull(result.log.firstTokenLatencyMs)
        assertTrue(requireNotNull(result.log.firstTokenLatencyMs) <= result.log.durationMs)
    }

    @Test
    fun failedAttemptSurvivesSuccessfulRetryAndOnlySuccessCreatesUsage() {
        val request = tracker()
        request.onAttemptStarted(1)
        request.onUsage(ProviderUsageSnapshot(totalInputTokens = 900L, outputTokens = 100L, source = "api"), 1)
        val failed = requireNotNull(request.failAttempt(1, OpenAIProvider.HttpStatusException("Service unavailable", 503)))
        assertEquals(TokenRequestLogEntity.FAILED, failed.log.status)
        assertEquals(503, failed.log.httpStatus)
        assertEquals("HTTP", failed.log.errorDomain)
        assertNull(failed.log.errorCode)
        assertNull(failed.fact)
        request.onAttemptStarted(2)
        request.onUsage(ProviderUsageSnapshot(totalInputTokens = 12L, outputTokens = 3L, source = "api"), 2)
        request.onSuccess(2)
        val success = requireNotNull(request.finish(null))
        assertEquals(TokenRequestLogEntity.SUCCESS, success.log.status)
        assertEquals(failed.log.callId, success.log.callId)
        assertTrue(failed.log.requestId != success.log.requestId)
        assertEquals(1, failed.log.attemptNumber)
        assertEquals(2, success.log.attemptNumber)
        assertEquals(12L, requireNotNull(success.fact).totalInputTokens)
        assertEquals(success.log.requestId, requireNotNull(success.fact).requestId)
        assertNull(success.log.errorMessage)
    }

    @Test
    fun exhaustedRetriesDoNotCreateAnExtraFailureOrDuplicateAttempt() {
        val request = tracker()
        for (attempt in 1..3) {
            request.onAttemptStarted(attempt)
            val error = FirstTokenTimeoutException("no first output")
            val failed = requireNotNull(request.failAttempt(attempt, error))
            assertEquals("5004", failed.log.errorCode)
            assertEquals("CLIENT", failed.log.errorDomain)
            assertNull(failed.log.httpStatus)
            assertNull(request.failAttempt(attempt, error))
        }
        assertNull(request.finish(TokenRequestLogEntity.FAILED, FirstTokenTimeoutException()))
    }

    @Test
    fun cancellationBetweenRetriesKeepsFailureWithoutInventingAnotherAttempt() {
        val request = tracker()
        request.onAttemptStarted(1)
        assertNotNull(request.failAttempt(1, FirstTokenTimeoutException()))
        request.cancel()
        assertNull(request.finish(TokenRequestLogEntity.CANCELLED))
    }

    @Test
    fun cancellationOfNextAttemptDoesNotEraseEarlierFailure() {
        val request = tracker()
        request.onAttemptStarted(1)
        val failed = requireNotNull(request.failAttempt(1, FirstTokenTimeoutException()))
        request.onAttemptStarted(2)
        request.cancel()
        val cancelled = requireNotNull(request.finish(TokenRequestLogEntity.CANCELLED))
        assertEquals(TokenRequestLogEntity.FAILED, failed.log.status)
        assertEquals(TokenRequestLogEntity.CANCELLED, cancelled.log.status)
        assertEquals(2, cancelled.log.attemptNumber)
        assertNull(cancelled.fact)
        assertNull(cancelled.log.errorMessage)
    }

    @Test
    fun nonRetryableLocalErrorRetainsCodeAtOuterFailureBoundary() {
        val request = tracker()
        request.onAttemptStarted(1)
        val result = requireNotNull(request.finish(TokenRequestLogEntity.FAILED,
            RequestFailureException(RequestFailureCode.RESPONSE_JSON_INVALID, "invalid response")))
        assertEquals("5081", result.log.errorCode)
        assertEquals("PROTOCOL", result.log.errorDomain)
        assertEquals("response_json_invalid", result.log.errorType)
        assertTrue(requireNotNull(result.log.errorMessage).contains("invalid response"))
        assertNull(result.log.httpStatus)
        assertNull(result.fact)
    }

    @Test
    fun retryTimingAndUsageDoNotCarryOverFromFailedAttempt() {
        val request = tracker()
        request.onAttemptStarted(1)
        request.onText("discarded")
        request.onUsage(ProviderUsageSnapshot(outputTokens = 99L, source = "api"), 1)
        assertNotNull(request.failAttempt(1, FirstTokenTimeoutException()))
        request.onAttemptStarted(2)
        request.onSuccess(2)
        val result = requireNotNull(request.finish(null))
        assertNull(result.log.firstTokenLatencyMs)
        assertNull(result.log.outputTokens)
        assertNull(result.fact)
    }


    @Test
    fun unknownSuccessfulAttemptDoesNotReuseAnEarlierFailedAttempt() {
        val request = tracker()
        request.onAttemptStarted(1)
        assertNotNull(request.failAttempt(1, FirstTokenTimeoutException()))
        request.onSuccess(null)
        val result = requireNotNull(request.finish(null))
        assertEquals(TokenRequestLogEntity.SUCCESS, result.log.status)
        assertNull(result.log.attemptNumber)
        assertNull(result.log.usageAttempt)
        assertNull(result.fact)
    }

}
