package com.ai.assistance.operit.ui.features.conversation.workspace.editor

import com.ai.assistance.operit.ui.features.conversation.workspace.editor.textmate.EditorTextMateRequests
import org.junit.Assert.*
import org.junit.Test

class EditorTextMateRequestsTest {
    @Test fun repeatedImeRequestsDoNotCancelTheResultWaitingForPublication() {
        val requests = EditorTextMateRequests()
        val text = snapshot()
        val first = checkNotNull(requests.request(text, "javascript", "script.js"))
        repeat(100) {
            assertNull(requests.request(text, "javascript", "script.js"))
            assertTrue(requests.isCurrent(first))
        }
        // 发布后的同版本通知也不能启动新的折叠与括号扫描。
        val equivalent = EditorTextSnapshot(text.lines.withTabWidth(8), text.version, text.owner)
        assertNull(requests.request(equivalent, "JAVASCRIPT", "script.js"))
        assertTrue(requests.isCurrent(first))
    }

    @Test fun aNewEditCancelsThePreviousRequestAndKeepsTheLatestOnePublishable() {
        val requests = EditorTextMateRequests()
        val original = snapshot()
        val first = checkNotNull(requests.request(original, "javascript", "script.js"))
        val edited = EditorTextSnapshot(original.lines.replace(14, 16, "100"), 1, original.owner)
        val latest = checkNotNull(requests.request(edited, "javascript", "script.js"))
        assertFalse(requests.isCurrent(first))
        assertTrue(requests.isCurrent(latest))
        assertNull(requests.request(edited, "javascript", "script.js"))
    }

    @Test fun switchingDocumentsWithEqualOwnersStillCancelsOldColors() {
        data class Owner(val name: String)
        val requests = EditorTextMateRequests()
        val first = checkNotNull(requests.request(snapshot(Owner("same")), "json", "a.json"))
        val second = checkNotNull(requests.request(snapshot(Owner("same")), "json", "a.json"))
        assertFalse(requests.isCurrent(first))
        assertTrue(requests.isCurrent(second))
    }

    @Test fun languageAndFileRoutingChangesInvalidateTheCurrentRequest() {
        val requests = EditorTextMateRequests()
        val text = snapshot()
        val javascript = checkNotNull(requests.request(text, "javascript", "script.js"))
        val json = checkNotNull(requests.request(text, "json", "script.js"))
        val routed = checkNotNull(requests.request(text, "json", "config.json"))
        assertFalse(requests.isCurrent(javascript))
        assertFalse(requests.isCurrent(json))
        assertTrue(requests.isCurrent(routed))
    }

    @Test fun configurationReloadRecomputesTheSameDocumentVersion() {
        val requests = EditorTextMateRequests()
        val text = snapshot()
        val before = checkNotNull(requests.request(text, "javascript", "script.js"))
        requests.invalidate()
        assertFalse(requests.isCurrent(before))
        val after = checkNotNull(requests.request(text, "javascript", "script.js"))
        assertNotSame(before, after)
        assertTrue(requests.isCurrent(after))
    }

    @Test fun aFailedVersionCanBeExplicitlyRequestedAgain() {
        val requests = EditorTextMateRequests()
        val text = snapshot()
        val failed = checkNotNull(requests.request(text, "javascript", "script.js"))
        requests.failed(failed)
        assertFalse(requests.isCurrent(failed))
        val retry = checkNotNull(requests.request(text, "javascript", "script.js"))
        assertTrue(requests.isCurrent(retry))
        requests.failed(failed)
        assertTrue(requests.isCurrent(retry))
    }

    @Test fun aStaleFailureCannotCancelTheNewerVersion() {
        val requests = EditorTextMateRequests()
        val text = snapshot()
        val stale = checkNotNull(requests.request(text, "javascript", "script.js"))
        val edited = EditorTextSnapshot(text.lines, 1, text.owner)
        val latest = checkNotNull(requests.request(edited, "javascript", "script.js"))
        requests.failed(stale)
        assertTrue(requests.isCurrent(latest))
        assertNull(requests.request(edited, "javascript", "script.js"))
    }

    private fun snapshot(owner: Any = Any()) =
        EditorTextSnapshot(EditorLineIndex.fromText("const value = 42;"), 0, owner)
}
