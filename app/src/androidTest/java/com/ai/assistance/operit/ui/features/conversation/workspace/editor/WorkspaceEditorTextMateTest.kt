package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import android.os.Looper
import com.ai.assistance.operit.ui.features.conversation.workspace.editor.textmate.TextMateGrammarRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceEditorTextMateTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val assets get() = instrumentation.targetContext.assets

    @Test fun rapidRequestsOnlyPublishTheLatestVersionOnTheMainThread() {
        val published = Collections.synchronizedList(mutableListOf<HighlightSnapshot>())
        val failures = Collections.synchronizedList(mutableListOf<Exception>())
        val completed = CountDownLatch(1)
        val owner = Any()
        lateinit var highlighter: EditorSyntaxHighlighter
        val latestText = "val text = \"中文👋\"; val n = 42"
        instrumentation.runOnMainSync {
            highlighter = EditorSyntaxHighlighter(assets, "kotlin", onFailure = { _, _, failure -> failures += failure; completed.countDown() }) {
                assertSame(Looper.getMainLooper(), Looper.myLooper())
                published += it
                completed.countDown()
            }
            for (version in 1..20) {
                val text = if (version == 20) latestText else "val old$version = $version"
                highlighter.requestHighlight(EditorTextSnapshot(EditorLineIndex.fromText(text), version, owner))
            }
        }
        try {
            assertTrue(completed.await(30, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            assertTrue(failures.toString(), failures.isEmpty())
            assertEquals(1, published.size)
            val result = published.single()
            assertEquals(20, result.version)
            assertSame(owner, result.text.owner)
            assertEquals(EditorTokenKind.STRING, result.kindAt(latestText.indexOf("中文")))
            assertEquals(EditorTokenKind.NUMBER, result.kindAt(latestText.lastIndexOf("42")))
        } finally {
            instrumentation.runOnMainSync { highlighter.release() }
        }
    }

    @Test fun changingLanguageInvalidatesPendingColorsAndUsesTheNewGrammar() {
        val published = Collections.synchronizedList(mutableListOf<HighlightSnapshot>())
        val failures = Collections.synchronizedList(mutableListOf<Exception>())
        val completed = CountDownLatch(1)
        val firstOwner = Any()
        val secondOwner = Any()
        lateinit var highlighter: EditorSyntaxHighlighter
        val text = "def greet():\n    return \"中文👋\""
        instrumentation.runOnMainSync {
            highlighter = EditorSyntaxHighlighter(assets, "kotlin", onFailure = { _, _, failure -> failures += failure; completed.countDown() }) {
                published += it
                completed.countDown()
            }
            highlighter.requestHighlight(EditorTextSnapshot(EditorLineIndex.fromText("val old = 1"), 0, firstOwner))
            highlighter.setLanguage("python")
            highlighter.requestHighlight(EditorTextSnapshot(EditorLineIndex.fromText(text), 0, secondOwner))
        }
        try {
            assertTrue(completed.await(30, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            assertTrue(failures.toString(), failures.isEmpty())
            assertEquals(1, published.size)
            assertSame(secondOwner, published.single().text.owner)
            assertEquals(EditorTokenKind.KEYWORD, published.single().kindAt(0))
            assertEquals(EditorTokenKind.STRING, published.single().kindAt(text.indexOf("中文")))
        } finally {
            instrumentation.runOnMainSync { highlighter.release() }
        }
    }

    // 文档使用 Android 文本容器，粘贴和组合输入断言必须在真实运行环境执行。
    @Test fun javascriptPasteAndFollowingEditProduceColorsForTheirActualSnapshots() {
        val document = EditorDocument()
        val rules = javascriptRules()
        checkNotNull(EditorTextMateHighlighter.highlight(document.snapshot(), rules))
        val pasted = "const greeting = \"你好👋\";\nfunction read() {\n    return 42;\n}\n"
        assertTrue(document.pasteText(pasted, language = "javascript", smartIndent = false))
        val pastedSnapshot = document.snapshot()
        val afterPaste = checkNotNull(EditorTextMateHighlighter.highlight(pastedSnapshot, rules))
        assertSame(pastedSnapshot, afterPaste.text)
        assertEquals(EditorTokenKind.KEYWORD, afterPaste.kindAt(0))
        assertEquals(EditorTokenKind.STRING, afterPaste.kindAt(pasted.indexOf("你好")))
        assertEquals(EditorTokenKind.NUMBER, afterPaste.kindAt(pasted.indexOf("42")))
        val number = pasted.indexOf("42")
        document.replaceRange(number, number + 2, "100")
        val editedSnapshot = document.snapshot()
        val afterEdit = checkNotNull(EditorTextMateHighlighter.highlight(editedSnapshot, rules))
        assertSame(editedSnapshot, afterEdit.text)
        assertTrue(afterEdit.version > afterPaste.version)
        assertEquals(EditorTokenKind.NUMBER, afterEdit.kindAt(number + 2))
        assertEquals(pasted, afterPaste.text.toString())
    }

    @Test fun javascriptComposingEditsCanBeHighlightedBeforeFinishingComposition() {
        val document = EditorDocument()
        val rules = javascriptRules()
        document.setComposingText("const value = 42;")
        val composing = document.snapshot()
        val first = checkNotNull(EditorTextMateHighlighter.highlight(composing, rules))
        assertTrue(document.hasComposingRegion())
        assertEquals(EditorTokenKind.KEYWORD, first.kindAt(0))
        document.setComposingText("const value = \"输入中\";")
        val latest = document.snapshot()
        val updated = checkNotNull(EditorTextMateHighlighter.highlight(latest, rules))
        assertTrue(updated.version > first.version)
        assertEquals(EditorTokenKind.STRING, updated.kindAt(latest.toString().indexOf("输入中")))
        document.finishComposingText()
        assertSame(latest, document.snapshot())
        assertFalse(document.hasComposingRegion())
    }

    private fun javascriptRules(): EditorTextMateRules = TextMateGrammarRegistry { path ->
        assets.open("workspace-textmate/$path").bufferedReader(Charsets.UTF_8)
    }.rulesFor("javascript")

    @Test fun explicitlyResettingTheSameContentCanForceANewPublication() {
        val text = "const value = 42;"
        val document = EditorDocument(text)
        val published = Collections.synchronizedList(mutableListOf<HighlightSnapshot>())
        val failures = Collections.synchronizedList(mutableListOf<Exception>())
        val completed = CountDownLatch(2)
        lateinit var highlighter: EditorSyntaxHighlighter
        instrumentation.runOnMainSync {
            highlighter = EditorSyntaxHighlighter(assets, "javascript", onFailure = { _, _, failure ->
                failures += failure
                while (completed.count > 0) completed.countDown()
            }) { result ->
                published += result
                completed.countDown()
                if (published.size == 1) {
                    // 相同内容重置不会增加文档版本，显示端清空快照后需要明确强制发布。
                    document.setText(text, clearHistory = true)
                    highlighter.requestHighlight(document.snapshot(), force = true)
                }
            }
            highlighter.requestHighlight(document.snapshot())
        }
        try {
            assertTrue(completed.await(30, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            assertTrue(failures.toString(), failures.isEmpty())
            assertEquals(2, published.size)
            assertNotSame(published[0], published[1])
            assertSame(published[0].text, published[1].text)
            assertEquals(0, published[1].version)
            assertEquals(EditorTokenKind.KEYWORD, published[1].kindAt(0))
            assertEquals(EditorTokenKind.NUMBER, published[1].kindAt(text.indexOf("42")))
        } finally {
            instrumentation.runOnMainSync { highlighter.release() }
        }
    }
    @Test fun releaseDuringResourceLoadingLetsTheReadFinishAndTheNextEditorHighlight() {
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val worker = AtomicReference<Thread>()
        val tableBytes = AtomicInteger(0)
        val obsoleteCallbacks = AtomicInteger(0)
        val ready = CountDownLatch(1)
        val freshResult = AtomicReference<HighlightSnapshot>()
        val freshError = AtomicReference<Exception>()
        lateinit var first: EditorSyntaxHighlighter
        var next: EditorSyntaxHighlighter? = null
        instrumentation.runOnMainSync {
            first = EditorSyntaxHighlighter(assets, "json", onFailure = { _, _, _ -> obsoleteCallbacks.incrementAndGet() },
                openGrammar = { path ->
                    if (worker.compareAndSet(null, Thread.currentThread())) {
                        // 固定释放时刻，让同一个工作线程在释放之后继续走真实的 APK 资源读取。
                        entered.countDown()
                        check(resume.await(30, TimeUnit.SECONDS))
                        val stream = checkNotNull(EditorSyntaxHighlighter::class.java.getResourceAsStream("/tables/CR_Space.bin"))
                        tableBytes.set(stream.use { it.readBytes().size })
                    }
                    assets.open("workspace-textmate/$path").bufferedReader(Charsets.UTF_8)
                },
            ) { obsoleteCallbacks.incrementAndGet() }
            first.requestHighlight(EditorTextSnapshot(EditorLineIndex.fromText("{}"), 0, Any()))
        }
        try {
            assertTrue("首个编辑器已进入资源加载", entered.await(30, TimeUnit.SECONDS))
            instrumentation.runOnMainSync { first.release() }
            resume.countDown()
            val thread = requireNotNull(worker.get())
            thread.join(30_000L)
            assertFalse("释放后工作线程应退出", thread.isAlive)
            assertTrue("正在读取的资源应能完整打开", tableBytes.get() > 0)
            instrumentation.runOnMainSync {
                next = EditorSyntaxHighlighter(assets, "kotlin", onFailure = { _, _, error ->
                    freshError.set(error)
                    ready.countDown()
                }) { result -> freshResult.set(result); ready.countDown() }
                next!!.requestHighlight(EditorTextSnapshot(EditorLineIndex.fromText("val value = 42"), 0, Any()))
            }
            assertTrue(ready.await(30, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            assertEquals(0, obsoleteCallbacks.get())
            assertNull(freshError.get())
            assertEquals(EditorTokenKind.KEYWORD, requireNotNull(freshResult.get()).kindAt(0))
        } finally {
            resume.countDown()
            instrumentation.runOnMainSync { first.release(); next?.release() }
        }
    }

    @Test fun releasingAnEditorRemovesQueuedPublications() {
        var callbacks = 0
        instrumentation.runOnMainSync {
            val highlighter = EditorSyntaxHighlighter(assets, "javascript", onFailure = { _, _, _ -> callbacks++ }) { callbacks++ }
            highlighter.requestHighlight(EditorTextSnapshot(EditorLineIndex.fromText("const value = 42;"), 0, Any()))
            highlighter.release()
        }
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync { assertEquals(0, callbacks) }
    }

    @Test fun anUnknownExplicitLanguageReportsAnErrorInsteadOfPublishingColors() {
        val completed = CountDownLatch(1)
        var published = 0
        var failure: Exception? = null
        lateinit var highlighter: EditorSyntaxHighlighter
        instrumentation.runOnMainSync {
            highlighter = EditorSyntaxHighlighter(assets, "missing-language", onFailure = { _, _, error ->
                assertSame(Looper.getMainLooper(), Looper.myLooper())
                failure = error
                completed.countDown()
            }) { published++; completed.countDown() }
            highlighter.requestHighlight(EditorTextSnapshot(EditorLineIndex.fromText("value"), 0, Any()))
        }
        try {
            assertTrue(completed.await(30, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            assertEquals(0, published)
            assertTrue(failure is IllegalArgumentException)
        } finally {
            instrumentation.runOnMainSync { highlighter.release() }
        }
    }
}