package com.ai.assistance.operit.core.tools.packTool.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ToolPkgMainScriptCacheTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun unchangedEntryReturnsTheSameDecodedScript() {
        val cache = ToolPkgMainScriptCache()
        val file = tmp.newFile().apply { writeText("function main() {}") }
        val revision = Any()
        val first = cache.read("pkg", revision, file, file::readText)
        val second = cache.read("pkg", revision, file) { error("入口未变化，不应再次读取") }
        assertSame(first, second)
    }

    @Test
    fun newRuntimeOrFileStampReadsFreshContent() {
        val cache = ToolPkgMainScriptCache()
        val file = tmp.newFile().apply { writeText("old") }
        val revision = Any()
        assertEquals("old", cache.read("pkg", Any(), file, file::readText))
        file.writeText("new")
        assertEquals("new", cache.read("pkg", revision, file, file::readText))
        file.writeText("changed length")
        assertEquals("changed length", cache.read("pkg", revision, file, file::readText))
    }

    @Test
    fun invalidationReleasesTheCachedScript() {
        val cache = ToolPkgMainScriptCache()
        val file = tmp.newFile()
        val revision = Any()
        assertEquals("first", cache.read("pkg", revision, file) { "first" })
        cache.invalidate("pkg")
        assertEquals("second", cache.read("pkg", revision, file) { "second" })
        cache.clear()
        assertEquals("third", cache.read("pkg", revision, file) { "third" })
    }

    @Test
    fun leastRecentScriptsAreEvictedByCharacterBudget() {
        val cache = ToolPkgMainScriptCache(maxChars = 6)
        val file = tmp.newFile()
        val revision = Any()
        cache.read("a", revision, file) { "aaa" }
        cache.read("b", revision, file) { "bbb" }
        cache.read("a", revision, file) { error("入口 a 应仍在缓存中") }
        cache.read("c", revision, file) { "ccc" }
        assertEquals("aaa", cache.read("a", revision, file) { error("应先淘汰入口 b") })
        assertEquals("new", cache.read("b", revision, file) { "new" })
    }

    @Test
    fun oversizeScriptsAreReadWithoutBeingRetained() {
        val cache = ToolPkgMainScriptCache(maxChars = 3)
        val file = tmp.newFile()
        val revision = Any()
        assertEquals("1234", cache.read("pkg", revision, file) { "1234" })
        assertEquals("5678", cache.read("pkg", revision, file) { "5678" })
    }

    @Test
    fun entryCountIsBoundedEvenForEmptyScripts() {
        val cache = ToolPkgMainScriptCache(maxChars = 3, maxEntries = 1)
        val file = tmp.newFile()
        val revision = Any()
        cache.read("a", revision, file) { "" }
        cache.read("b", revision, file) { "" }
        assertEquals("new", cache.read("a", revision, file) { "new" })
    }
}
