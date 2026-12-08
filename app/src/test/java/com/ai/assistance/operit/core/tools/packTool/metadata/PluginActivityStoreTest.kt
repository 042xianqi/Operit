package com.ai.assistance.operit.core.tools.packTool.metadata

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginActivityStoreTest {
    @Test
    fun sustainedUseFlushesOncePerWindowAndKeepsLatestUseVisible() {
        val installed = (0 until 220).associate { "installed:plugin-$it" to 100L }
        val preferences = RecordingPreferences(installed)
        val scheduler = ManualScheduler()
        val store = PluginActivityStore(preferences.interfaceInstance, scheduler::schedule)
        val original = store.activities.value

        repeat(5) { window ->
            val startTime = window * 2_000L
            repeat(20) { tick ->
                scheduler.advanceTo(startTime + tick * 100L)
                repeat(55) { plugin ->
                    store.recordUse("plugin-$plugin", scheduler.time + 1_000L)
                }
                assertEquals(window, preferences.batches.size)
                assertEquals(1, scheduler.tasks.size)
            }
            val expectedTime = startTime + 2_900L
            assertEquals(PluginActivity(100L, expectedTime), store.activities.value.getValue("plugin-54"))
            scheduler.advanceTo(startTime + 2_000L)
            assertEquals(window + 1, preferences.batches.size)
            assertEquals((0 until 55).associate { "used:plugin-$it" to expectedTime }, preferences.batches.last())
        }

        val snapshot = store.activities.value
        assertEquals(0L, original.getValue("plugin-54").lastUsedAt)
        assertEquals(220, snapshot.size)
        assertEquals(snapshot, PluginActivityStore(preferences.interfaceInstance, scheduler::schedule).activities.value)
    }

    @Test
    fun equalAndEarlierTimestampsDoNotAllocateANewSnapshotOrScheduleAWrite() {
        val preferences = RecordingPreferences(mapOf("used:plugin-a" to 100L))
        val scheduler = ManualScheduler()
        val store = PluginActivityStore(preferences.interfaceInstance, scheduler::schedule)
        val snapshot = store.activities.value

        store.recordUse("plugin-a", 100L)
        store.recordUse("plugin-a", 90L)

        assertSame(snapshot, store.activities.value)
        assertTrue(scheduler.tasks.isEmpty())
        assertTrue(preferences.batches.isEmpty())
    }

    @Test
    fun uninstallDiscardsOnlyThatPluginsPendingUse() {
        val preferences = RecordingPreferences(mapOf("installed:plugin-a" to 100L, "used:plugin-a" to 110L))
        val scheduler = ManualScheduler()
        val store = PluginActivityStore(preferences.interfaceInstance, scheduler::schedule)

        store.recordUse("plugin-a", 120L)
        store.recordUse("plugin-b", 130L)
        store.remove("plugin-a")
        assertNull(store.activities.value["plugin-a"])
        assertFalse(preferences.values.containsKey("installed:plugin-a"))
        assertFalse(preferences.values.containsKey("used:plugin-a"))

        scheduler.advanceTo(2_000L)
        assertEquals(mapOf("used:plugin-b" to 130L), preferences.batches.last())
        assertEquals(mapOf("used:plugin-b" to 130L), preferences.values)
    }

    @Test
    fun emptyBatchAfterUninstallIsSkippedAndReinstallCanRecordNewUse() {
        val preferences = RecordingPreferences()
        val scheduler = ManualScheduler()
        val store = PluginActivityStore(preferences.interfaceInstance, scheduler::schedule)

        store.recordUse("plugin-a", 100L)
        store.remove("plugin-a")
        val removalOnly = preferences.batches.single()
        assertEquals(mapOf("installed:plugin-a" to null, "used:plugin-a" to null), removalOnly)
        scheduler.advanceTo(2_000L)
        assertEquals(1, preferences.batches.size)

        store.recordInstallation("plugin-a", 200L)
        store.recordUse("plugin-a", 210L)
        scheduler.advanceTo(4_000L)
        assertEquals(mapOf("installed:plugin-a" to 200L, "used:plugin-a" to 210L), preferences.values)
    }

    @Test
    fun updatingInstallationTimePreservesUsePendingInTheCurrentWindow() {
        val preferences = RecordingPreferences(mapOf("installed:plugin-a" to 100L, "used:plugin-a" to 110L))
        val scheduler = ManualScheduler()
        val store = PluginActivityStore(preferences.interfaceInstance, scheduler::schedule)

        store.recordUse("plugin-a", 130L)
        store.recordInstallation("plugin-a", 150L)
        assertEquals(PluginActivity(150L, 130L), store.activities.value.getValue("plugin-a"))
        assertEquals(mapOf("installed:plugin-a" to 150L), preferences.batches.single())

        scheduler.advanceTo(2_000L)
        assertEquals(mapOf("installed:plugin-a" to 150L, "used:plugin-a" to 130L), preferences.values)
    }

    private class ManualScheduler {
        var time = 0L
            private set
        val tasks = ArrayDeque<Pair<Long, Runnable>>()

        fun schedule(task: Runnable, delayMs: Long) {
            tasks.addLast(time + delayMs to task)
        }

        fun advanceTo(target: Long) {
            check(target >= time)
            while (tasks.isNotEmpty() && tasks.first().first <= target) {
                val (scheduledTime, task) = tasks.removeFirst()
                time = scheduledTime
                task.run()
            }
            time = target
        }
    }

    private class RecordingPreferences(initialValues: Map<String, Long> = emptyMap()) {
        val values = initialValues.toMutableMap()
        val batches = mutableListOf<Map<String, Long?>>()
        val interfaceInstance = proxy(SharedPreferences::class.java) { _, method, arguments ->
            when (method) {
                "getAll" -> values.toMap()
                "getLong" -> values[arguments[0] as String] ?: arguments[1]
                "edit" -> edit()
                else -> error("未实现的偏好操作 $method")
            }
        }

        private fun edit(): SharedPreferences.Editor {
            val changed = mutableMapOf<String, Long?>()
            return proxy(SharedPreferences.Editor::class.java) { editor, method, arguments ->
                when (method) {
                    "putLong" -> editor.also { changed[arguments[0] as String] = arguments[1] as Long }
                    "remove" -> editor.also { changed[arguments[0] as String] = null }
                    "apply" -> {
                        batches += changed.toMap()
                        changed.forEach { (key, value) ->
                            if (value == null) values.remove(key) else values[key] = value
                        }
                        null
                    }
                    else -> error("未实现的偏好编辑操作 $method")
                }
            }
        }

        private fun <T> proxy(type: Class<T>, call: (Any, String, Array<out Any?>) -> Any?): T =
            type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { instance, method, arguments ->
                call(instance, method.name, arguments.orEmpty())
            })
    }
}
