package com.ai.assistance.operit.data.stats

import com.ai.assistance.operit.data.collects.PricingCurrency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class TokenStatsInsightsQualityTest {
    @Test
    fun tpsUsesPostFirstTokenTimeAndAllowsKnownZeroOutput() {
        assertEquals(25.0, requireNotNull(tokenStatsOutputTokensPerSecond(row)), 0.0)
        assertEquals(0.0, requireNotNull(tokenStatsOutputTokensPerSecond(row.copy(outputTokens = 0))), 0.0)
        assertEquals(20.0, requireNotNull(tokenStatsOutputTokensPerSecond(row.copy(firstTokenLatencyMs = 0))), 0.0)
    }

    @Test
    fun tpsRequiresSuccessfulIndividualFactAndCompleteValidTiming() {
        val ineligible = listOf(
            row.copy(status = null), row.copy(status = "COMPLETED"), row.copy(status = "FAILED"),
            row.copy(status = "CANCELLED"), row.copy(hasUsageFact = false), row.copy(requestCount = 2),
            row.copy(isLegacyAggregate = true), row.copy(outputTokens = null), row.copy(outputTokens = -1),
            row.copy(firstTokenLatencyMs = null), row.copy(firstTokenLatencyMs = -1),
            row.copy(durationMs = null), row.copy(durationMs = 200), row.copy(durationMs = 199),
        )
        ineligible.forEach { assertNull(tokenStatsOutputTokensPerSecond(it)) }
    }

    @Test
    fun ratioColorsUseInclusiveExactThresholdsAndNeutralUnknowns() {
        assertLevels(TokenStatsRatioKind.CACHE_READ,
            0.0 to TokenStatsRatioLevel.RED, 0.4999 to TokenStatsRatioLevel.RED,
            0.50 to TokenStatsRatioLevel.YELLOW, 0.89 to TokenStatsRatioLevel.YELLOW,
            0.8999 to TokenStatsRatioLevel.YELLOW, 0.90 to TokenStatsRatioLevel.GREEN)
        assertLevels(TokenStatsRatioKind.REQUEST_SUCCESS,
            0.0 to TokenStatsRatioLevel.RED, 0.6999 to TokenStatsRatioLevel.RED,
            0.70 to TokenStatsRatioLevel.YELLOW, 0.8999 to TokenStatsRatioLevel.YELLOW,
            0.9499 to TokenStatsRatioLevel.YELLOW, 0.95 to TokenStatsRatioLevel.GREEN)
        for (kind in TokenStatsRatioKind.entries) {
            assertLevels(kind, null to TokenStatsRatioLevel.UNKNOWN, Double.NaN to TokenStatsRatioLevel.UNKNOWN,
                1.01 to TokenStatsRatioLevel.UNKNOWN, -0.01 to TokenStatsRatioLevel.UNKNOWN)
        }
    }

    @Test
    fun cacheRateDoesNotInferCoverageFromOldTotals() {
        val known = TokenStatsTokenAggregate(100L, 1L, 0L, 1L)
        val zero = known.copy(knownSum = 0L)
        val totals = TokenStatsInsightsTotals(
            1L, 1L, 0L, 0L, known, zero, zero, zero, known, row.cost, mapOf("SUCCESS" to 1L), 0L,
        )
        assertNull(totals.cacheReadCoverage?.ratio)
    }

    @Test
    fun availabilityDistinguishesZeroRateFromNoDenominator() {
        val noInput = requireNotNull(totals(row).cacheReadCoverage)
        assertEquals(1L, noInput.completeRequests)
        assertNull(noInput.ratio)
        val zeroHitRow = row.copy(uncachedInputTokens = 100L, totalInputTokens = 100L, totalTokens = 120L)
        val zeroHits = requireNotNull(totals(zeroHitRow).cacheReadCoverage)
        assertEquals(0.0, requireNotNull(zeroHits.ratio), 0.0)
        val missing = requireNotNull(totals(row.copy(cachedInputTokens = null)).cacheReadCoverage)
        assertEquals(1L, missing.missingRequests)
        assertNull(missing.ratio)

        val unknown = tokenStatsSuccessCoverage(totals(row.copy(status = null), row.copy(status = "UNKNOWN")))
        assertEquals(2L, unknown.unknownStatusRequests)
        assertNull(unknown.ratio)
        val completed = tokenStatsSuccessCoverage(totals(row.copy(status = "COMPLETED")))
        assertEquals(0L, completed.evaluatedRequests)
        assertEquals(0L, completed.unknownStatusRequests)
        assertNull(completed.ratio)
    }

    @Test
    fun cancelledUsageDoesNotBlockCompleteRequestsFromCalculatingCacheRate() {
        val accumulator = InsightsAccumulator(TokenStatsQueryParams(PricingCurrency.CNY, manualRate = 7.0))
        repeat(269) {
            accumulator.add(row.copy(uncachedInputTokens = 30L, cachedInputTokens = 70L, totalInputTokens = 100L))
        }
        repeat(23) {
            // 取消日志即使带诊断 Token 也不充作成功用量事实。
            accumulator.add(row.copy(status = "CANCELLED", hasUsageFact = false,
                uncachedInputTokens = 0L, cachedInputTokens = 90_000L, totalInputTokens = 90_000L))
        }
        val totals = accumulator.result()
        val cache = requireNotNull(totals.cacheReadCoverage)
        assertEquals(292L, totals.requests)
        assertEquals(23L, totals.unconfirmedUsageRequests)
        assertEquals(269L, cache.completeRequests)
        assertEquals(23L, cache.missingRequests)
        assertEquals(18_830.0, cache.cachedInputTokens, 0.0)
        assertEquals(26_900.0, cache.totalInputTokens, 0.0)
        assertEquals(0.70, requireNotNull(cache.ratio), 1e-9)
    }

    @Test
    fun invalidCacheSamplesAreExcludedAsWholeRequestsWithoutMixingTheirTokenParts() {
        val valid = row.copy(uncachedInputTokens = 25L, cachedInputTokens = 75L, totalInputTokens = 100L)
        val excluded = listOf(
            valid.copy(hasUsageFact = false, status = "FAILED"),
            valid.copy(hasUsageFact = false, status = null),
            valid.copy(status = "FUTURE_STATUS"),
            valid.copy(uncachedInputTokens = null, cachedInputTokens = 90_000L),
            valid.copy(cachedInputTokens = null),
            valid.copy(cacheWriteTokens = null),
            valid.copy(cacheWriteTokens = -1L),
        )
        val accumulator = InsightsAccumulator(TokenStatsQueryParams(PricingCurrency.CNY, manualRate = 7.0))
        accumulator.add(valid)
        excluded.forEach(accumulator::add)
        val totals = accumulator.result()
        val cache = requireNotNull(totals.cacheReadCoverage)
        assertEquals(1L, cache.completeRequests)
        assertEquals(7L, cache.missingRequests)
        assertEquals(totals.requests, cache.completeRequests + cache.missingRequests)
        assertEquals(75.0, cache.cachedInputTokens, 0.0)
        assertEquals(100.0, cache.totalInputTokens, 0.0)
        assertEquals(0.75, requireNotNull(cache.ratio), 0.0)
    }

    @Test
    fun cancelledRequestsDoNotLowerSuccessfulRequestRate() {
        val totals = totals(row.copy(requestCount = 342L),
            row.copy(status = "CANCELLED", requestCount = 28L, hasUsageFact = false))
        val success = tokenStatsSuccessCoverage(totals)
        assertEquals(370L, totals.requests)
        assertEquals(342L, success.successfulRequests)
        assertEquals(342L, success.evaluatedRequests)
        assertEquals(0L, success.unknownStatusRequests)
        assertEquals(1.0, requireNotNull(success.ratio), 0.0)
        assertEquals(TokenStatsRatioLevel.GREEN, tokenStatsRatioLevel(success.ratio, TokenStatsRatioKind.REQUEST_SUCCESS))
    }

    @Test
    fun successRateUsesOnlySuccessAndFailureWhileKeepingUnknownStatusesSeparate() {
        val success = tokenStatsSuccessCoverage(totals(
            row.copy(requestCount = 3L), row.copy(status = "FAILED"),
            row.copy(status = "CANCELLED", requestCount = 20L),
            row.copy(status = "COMPLETED", requestCount = 30L),
            row.copy(status = null, requestCount = 4L), row.copy(status = "FUTURE_STATUS", requestCount = 5L),
        ))
        assertEquals(3L, success.successfulRequests)
        assertEquals(4L, success.evaluatedRequests)
        assertEquals(9L, success.unknownStatusRequests)
        assertEquals(0.75, requireNotNull(success.ratio), 0.0)
        val unevaluated = tokenStatsSuccessCoverage(totals(
            row.copy(status = "CANCELLED"), row.copy(status = "COMPLETED"), row.copy(status = null),
        ))
        assertEquals(0L, unevaluated.evaluatedRequests)
        assertEquals(1L, unevaluated.unknownStatusRequests)
        assertNull(unevaluated.ratio)
        assertEquals(0.0, requireNotNull(tokenStatsSuccessCoverage(totals(row.copy(status = "FAILED"))).ratio), 0.0)
        assertNull(tokenStatsSuccessCoverage(totals()).ratio)
    }

    @Test
    fun inputShowsKnownSumDespiteCancelledRequestsWithoutCountingDiagnosticTokens() {
        val input = row.copy(uncachedInputTokens = 30L, cachedInputTokens = 60L, cacheWriteTokens = 10L)
        val complete = totals(input)
        assertEquals(100L, requireNotNull(complete.knownInputTokens))
        assertTrue(complete.isInputFullyKnown)
        val partial = totals(input, row.copy(status = "CANCELLED", hasUsageFact = false,
            uncachedInputTokens = 90_000L, cachedInputTokens = 90_000L, cacheWriteTokens = 90_000L))
        assertEquals(100L, requireNotNull(partial.knownInputTokens))
        assertFalse(partial.isInputFullyKnown)
        val batch = totals(input.copy(requestCount = 3L, isLegacyAggregate = true))
        assertEquals(100L, requireNotNull(batch.knownInputTokens))
    }

    @Test
    fun inputKeepsPartialKnownPartsAndDistinguishesUnknownFromKnownZero() {
        val partial = totals(
            row.copy(uncachedInputTokens = 20L, cachedInputTokens = null),
            row.copy(uncachedInputTokens = null, cachedInputTokens = 30L, cacheWriteTokens = null),
        )
        assertEquals(50L, requireNotNull(partial.knownInputTokens))
        assertFalse(partial.isInputFullyKnown)
        val unknown = totals(row.copy(uncachedInputTokens = null, cachedInputTokens = null, cacheWriteTokens = null))
        assertNull(unknown.knownInputTokens)
        assertFalse(unknown.isInputFullyKnown)
        assertNull(totals(row.copy(status = "CANCELLED", hasUsageFact = false)).knownInputTokens)
        val zero = totals(row.copy(cachedInputTokens = null, cacheWriteTokens = null))
        assertEquals(0L, requireNotNull(zero.knownInputTokens))
        assertFalse(zero.isInputFullyKnown)
        assertEquals(0L, requireNotNull(totals().knownInputTokens))
        assertTrue(totals().isInputFullyKnown)
        val saturated = totals(row.copy(uncachedInputTokens = Long.MAX_VALUE, cachedInputTokens = 1L))
        assertEquals(Long.MAX_VALUE, requireNotNull(saturated.knownInputTokens))
    }

    private fun totals(vararg rows: TokenStatsRequestRow): TokenStatsInsightsTotals =
        InsightsAccumulator(TokenStatsQueryParams(PricingCurrency.CNY, manualRate = 7.0))
            .apply { rows.forEach { add(it) } }.result()

    private fun assertLevels(kind: TokenStatsRatioKind, vararg cases: Pair<Double?, TokenStatsRatioLevel>) {
        cases.forEach { (ratio, level) -> assertEquals(level, tokenStatsRatioLevel(ratio, kind)) }
    }

    private val row = TokenStatsRequestRow(
        id = "sample", requestId = "sample", occurredAtMs = 1L, configId = "priced", provider = "OPENAI",
        model = "quality-synthetic", requestCount = 1L, hasUsageFact = true, isLegacyAggregate = false,
        status = "SUCCESS", functionType = "CHAT", executionModel = null,
        firstTokenLatencyMs = 200L, durationMs = 1000L, successfulAttempt = 1, observedAttemptNumbers = "1",
        uncachedInputTokens = 0L, cachedInputTokens = 0L, cacheWriteTokens = 0L, totalInputTokens = 0L,
        outputTokens = 20L, totalTokens = 20L,
        cost = TokenStatsCostSummary(PricingCurrency.CNY, 0.001, 0L, 1L, 7.0, emptyMap()),
        peakPeriod = TokenStatsPeakPeriod.NOT_ENABLED, longContext = false,
    )
}