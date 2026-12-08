package com.ai.assistance.operit.core.tools.packTool.metadata

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 插件安装与实际执行记录，不从文件修改时间推断历史事件。 */
data class PluginActivity(
    val installedAt: Long = 0L,
    val lastUsedAt: Long = 0L
)

class PluginActivityStore internal constructor(
    private val preferences: SharedPreferences,
    private val scheduleUseWrite: (Runnable, Long) -> Unit,
) {
    private val mutableActivities = MutableStateFlow(readActivities())
    val activities: StateFlow<Map<String, PluginActivity>> = mutableActivities.asStateFlow()
    private val pendingUseWrites = mutableMapOf<String, Long>()
    private var useWriteScheduled = false
    private val useWriteTask = Runnable { writePendingUses() }

    @Synchronized
    fun recordInstallation(packageName: String, timestamp: Long = System.currentTimeMillis()) {
        preferences.edit().putLong("installed:$packageName", timestamp).apply()
        val current = mutableActivities.value[packageName] ?: PluginActivity()
        mutableActivities.value = mutableActivities.value +
            (packageName to current.copy(installedAt = timestamp))
    }

    @Synchronized
    fun recordUse(packageName: String, timestamp: Long = System.currentTimeMillis()) {
        val snapshot = mutableActivities.value
        val previous = snapshot[packageName]
        val current = previous ?: PluginActivity()
        val lastUsedAt = maxOf(current.lastUsedAt, timestamp)
        if (previous != null && lastUsedAt == previous.lastUsedAt) return

        pendingUseWrites[packageName] = lastUsedAt
        if (!useWriteScheduled) {
            // 从首条事件计时，持续运行的插件也会定期提交使用记录。
            useWriteScheduled = true
            scheduleUseWrite(useWriteTask, USE_WRITE_WINDOW_MS)
        }
        mutableActivities.value = snapshot + (packageName to current.copy(lastUsedAt = lastUsedAt))
    }

    @Synchronized
    private fun writePendingUses() {
        useWriteScheduled = false
        if (pendingUseWrites.isEmpty()) return

        val editor = preferences.edit()
        for ((packageName, lastUsedAt) in pendingUseWrites) {
            editor.putLong("used:$packageName", lastUsedAt)
        }
        editor.apply()
        pendingUseWrites.clear()
    }

    @Synchronized
    fun remove(packageName: String) {
        // 卸载与批次提交共用锁，旧时间戳不能被延迟写回。
        pendingUseWrites.remove(packageName)
        preferences.edit()
            .remove("installed:$packageName")
            .remove("used:$packageName")
            .apply()
        mutableActivities.value = mutableActivities.value - packageName
    }

    private fun readActivities(): Map<String, PluginActivity> {
        val values = preferences.all
        val names = values.keys.mapNotNull { key ->
            when {
                key.startsWith("installed:") -> key.removePrefix("installed:")
                key.startsWith("used:") -> key.removePrefix("used:")
                else -> null
            }
        }.toSet()
        return names.associateWith { name ->
            PluginActivity(
                installedAt = preferences.getLong("installed:$name", 0L),
                lastUsedAt = preferences.getLong("used:$name", 0L)
            )
        }
    }

    companion object {
        private const val USE_WRITE_WINDOW_MS = 2_000L

        @Volatile
        private var instance: PluginActivityStore? = null

        fun getInstance(context: Context): PluginActivityStore =
            instance ?: synchronized(this) {
                instance ?: run {
                    val preferences = context.applicationContext.getSharedPreferences(
                        "plugin_activity", Context.MODE_PRIVATE
                    )
                    val writeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                    PluginActivityStore(preferences) { task, delayMs ->
                        writeScope.launch(start = CoroutineStart.UNDISPATCHED) {
                            delay(delayMs)
                            task.run()
                        }
                    }.also { instance = it }
                }
            }
    }
}
