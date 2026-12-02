package com.ai.assistance.operit.data.stats

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ai.assistance.operit.data.db.AppDatabase
import com.ai.assistance.operit.data.model.TokenStatsModelEntity
import com.ai.assistance.operit.data.model.TokenUsageRecordEntity
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TokenRequestAttemptMigrationTest {
    @Test
    fun migrationPreservesHistoryAndNewAttemptsExposeErrorsWithoutDoubleBilling() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "token-attempt-migration-${UUID.randomUUID()}"
        val usage = TokenUsageRecordEntity(requestId = "old", occurredAtMs = 100L,
            configId = "config", provider = "OPENAI", model = "model", requestCount = 1L,
            totalInputTokens = 12L, outputTokens = 3L)
        val price = TokenStatsModelEntity(configId = "config", provider = "OPENAI", model = "model", billingMultiplier = 0.5)
        try {
            // 当前 Room 数据库不满足 use 的 Closeable 接收者约束，显式关闭以保证断言失败后也释放连接。
            val fixture = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            try {
                fixture.tokenUsageDao().insertRecord(usage)
                fixture.tokenUsageDao().upsertStatsModel(price)
                val db = fixture.openHelper.writableDatabase
                db.execSQL("INSERT INTO token_request_logs (requestId, startedAtMs, endedAtMs, durationMs, configId, provider, model, status) VALUES ('old', 100, 120, 20, 'config', 'OPENAI', 'model', 'SUCCESS')")
                db.beginTransaction()
                try {
                    recreateV32RequestLogTable(db)
                    db.execSQL("DROP TABLE room_master_table")
                    db.version = 32
                    db.setTransactionSuccessful()
                } finally { db.endTransaction() }
            } finally {
                fixture.close()
            }
            val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(AppDatabase.MIGRATION_32_33).build()
            try {
                val db = migrated.openHelper.writableDatabase
                assertEquals(AppDatabase.DATABASE_VERSION, db.version)
                assertEquals(price, migrated.tokenUsageDao().getStatsModel("config", "OPENAI", "model"))
                db.query("SELECT callId, attemptNumber, errorDomain, errorMessage, httpStatus FROM token_request_logs WHERE requestId='old'").use { c ->
                    assertTrue(c.moveToFirst())
                    for (column in 0..4) assertTrue(c.isNull(column))
                }
                db.execSQL("INSERT INTO token_request_logs (requestId, startedAtMs, endedAtMs, durationMs, configId, provider, model, status, callId, attemptNumber, errorDomain, errorType, errorMessage, httpStatus) VALUES ('new:1', 200, 220, 20, 'config', 'OPENAI', 'model', 'FAILED', 'new-call', 1, 'HTTP', 'http_status_error', 'Service unavailable', 503)")
                db.execSQL("INSERT INTO token_request_logs (requestId, startedAtMs, endedAtMs, durationMs, configId, provider, model, status, callId, attemptNumber) VALUES ('new:2', 230, 250, 20, 'config', 'OPENAI', 'model', 'SUCCESS', 'new-call', 2)")
                migrated.tokenUsageDao().insertRecord(usage.copy(requestId = "new:2", occurredAtMs = 230L))
                val prices = TokenPriceSettingsSnapshot(emptyMap(), emptyMap())
                val params = TokenStatsQueryParams()
                val filter = TokenStatsInsightsFilter(search = "new-call")
                val overview = TokenStatsInsightsService.aggregate(db, prices, filter, params, ZoneId.of("UTC"), TokenStatsInsightsGranularity.AUTO, {})
                val coverage = tokenStatsSuccessCoverage(overview.totals)
                assertEquals(2L, overview.totals.requests)
                assertEquals(1L, overview.totals.usageFactRequests)
                assertEquals(0.5, requireNotNull(coverage.ratio), 0.0)
                val failedFilter = TokenStatsInsightsFilter(search = "503")
                val page = TokenStatsInsightsService.derivedPage(db, TokenStatsInsightsService.filtered(failedFilter, params), prices, failedFilter, params, TokenStatsRequestSort.NEWEST, 0, 20, {})
                assertEquals(1L, page.totalRows)
                val failed = page.rows.single()
                assertEquals(503, failed.httpStatus)
                assertEquals("Service unavailable", failed.errorMessage)
                assertEquals(1, failed.attemptNumber)
                assertNull(failed.errorCode)
                db.query("SELECT COUNT(*), SUM(totalInputTokens), SUM(outputTokens) FROM token_usage_records").use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals(2L, c.getLong(0))
                    assertEquals(24L, c.getLong(1))
                    assertEquals(6L, c.getLong(2))
                }
            } finally {
                migrated.close()
            }
        } finally { context.deleteDatabase(name) }
    }
}
