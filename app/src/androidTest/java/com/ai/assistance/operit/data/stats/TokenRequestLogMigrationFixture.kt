package com.ai.assistance.operit.data.stats

import androidx.sqlite.db.SupportSQLiteDatabase

/** 由当前数据库构造 v32 请求表，保留所有旧字段和索引以验证 Room 的真实升级。 */
internal fun recreateV32RequestLogTable(db: SupportSQLiteDatabase) {
    db.execSQL(
        """
        CREATE TABLE token_request_logs_v32 (
            `requestId` TEXT NOT NULL PRIMARY KEY,
            `startedAtMs` INTEGER NOT NULL,
            `endedAtMs` INTEGER NOT NULL,
            `durationMs` INTEGER NOT NULL,
            `firstTokenLatencyMs` INTEGER,
            `configId` TEXT NOT NULL,
            `provider` TEXT NOT NULL,
            `model` TEXT NOT NULL,
            `functionType` TEXT,
            `executionModel` TEXT,
            `status` TEXT NOT NULL,
            `successfulAttempt` INTEGER,
            `observedAttemptNumbers` TEXT,
            `usageAttempt` INTEGER,
            `uncachedInputTokens` INTEGER,
            `cachedInputTokens` INTEGER,
            `cacheWriteTokens` INTEGER,
            `totalInputTokens` INTEGER,
            `outputTokens` INTEGER,
            `reasoningTokens` INTEGER,
            `reasoningIncludedInOutput` INTEGER,
            `cacheWriteSeparateBilling` INTEGER,
            `usageSource` TEXT
        )
        """.trimIndent(),
    )
    val columns = "requestId, startedAtMs, endedAtMs, durationMs, firstTokenLatencyMs, configId, provider, model, functionType, executionModel, status, successfulAttempt, observedAttemptNumbers, usageAttempt, uncachedInputTokens, cachedInputTokens, cacheWriteTokens, totalInputTokens, outputTokens, reasoningTokens, reasoningIncludedInOutput, cacheWriteSeparateBilling, usageSource"
    db.execSQL("INSERT INTO token_request_logs_v32 ($columns) SELECT $columns FROM token_request_logs")
    db.execSQL("DROP TABLE token_request_logs")
    db.execSQL("ALTER TABLE token_request_logs_v32 RENAME TO token_request_logs")
    db.execSQL("CREATE INDEX index_token_request_logs_startedAtMs ON token_request_logs (startedAtMs)")
    db.execSQL("CREATE INDEX index_token_request_logs_configId_startedAtMs ON token_request_logs (configId, startedAtMs)")
}
