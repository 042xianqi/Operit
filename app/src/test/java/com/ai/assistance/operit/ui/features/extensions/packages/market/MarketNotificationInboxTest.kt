package com.ai.assistance.operit.ui.features.extensions.packages.market

import com.ai.assistance.operit.data.api.MarketV2Notification
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketNotificationInboxTest {
    private class Fixture {
        val marks = mutableMapOf<Long, MarketNotificationReadMark>()
        val requests = mutableListOf<Int>()
        var rows = emptyList<MarketV2Notification>()
        var serverLimit = 50
        var failOffset: Int? = null
        var repeatFirstPage = false

        fun inbox() = MarketNotificationInbox(
            fetchPage = { _, limit, offset ->
                requests.add(offset)
                if (offset == failOffset) throw IOException("模拟网络故障")
                rows.drop(if (repeatFirstPage) 0 else offset).take(minOf(limit, serverLimit))
            },
            readMark = marks::get,
            writeMark = { id, mark -> marks[id] = mark },
        ).also { it.selectAccount(1) }
    }

    private fun message(id: Int, time: Long = id.toLong(), kind: String = "comment_created") =
        MarketV2Notification(id = "id-$id", kind = kind, createdAt = Instant.ofEpochSecond(time).toString())

    private fun history(size: Int) = (size downTo 1).map { message(it) }

    @Test
    fun existingHistorySetsBaselineAndNewNotificationsSurviveRestart() = runBlocking {
        val fake = Fixture().apply { rows = history(75) }
        val initial = fake.inbox()
        initial.refreshUnread(1)
        assertEquals(0, initial.state.value.unreadCount)
        assertEquals(listOf(0), fake.requests)
        val newest = listOf(message(77, kind = "review_approved"), message(76))
        fake.rows = newest + fake.rows

        val reopened = fake.inbox()
        reopened.refreshUnread(1)
        assertEquals(2, reopened.state.value.unreadCount)
        reopened.openHistory(1)
        assertEquals(0, reopened.state.value.unreadCount)
        assertEquals(newest, reopened.state.value.history?.items?.take(2))

        val restarted = fake.inbox()
        restarted.refreshUnread(1)
        assertEquals(0, restarted.state.value.unreadCount)
    }

    @Test
    fun firstMessageAfterEmptyInboxIsUnread() = runBlocking {
        val fake = Fixture()
        val inbox = fake.inbox()
        inbox.refreshUnread(1)
        assertEquals(0, inbox.state.value.unreadCount)

        fake.rows = listOf(message(1))
        inbox.refreshUnread(1)
        assertEquals(1, inbox.state.value.unreadCount)
    }

    @Test
    fun countsUnreadAcrossPagesAndKeepsBadgeCompact() = runBlocking {
        val fake = Fixture().apply { rows = history(12) }
        val inbox = fake.inbox()
        inbox.refreshUnread(1)
        fake.requests.clear()
        fake.rows = history(137)
        inbox.refreshUnread(1)

        assertEquals(listOf(0, 50, 100), fake.requests)
        assertEquals(125, inbox.state.value.unreadCount)
        assertEquals("99+", marketNotificationBadgeText(inbox.state.value.unreadCount))
        assertEquals("1", marketNotificationBadgeText(1))
        assertEquals("99", marketNotificationBadgeText(99))
        assertNull(marketNotificationBadgeText(0))
    }

    @Test
    fun readsAllHistoryBeyondFiftyAndStopsAtEmptyPage() = runBlocking {
        val fake = Fixture().apply { rows = history(137) }
        val inbox = fake.inbox()
        inbox.openHistory(1)
        assertEquals(50, inbox.state.value.history?.items?.size)
        inbox.loadMore(1, 50)
        inbox.loadMore(1, 100)
        inbox.loadMore(1, 137)
        inbox.loadMore(1, 137)

        assertEquals(fake.rows, inbox.state.value.history?.items)
        assertEquals(listOf(0, 50, 100, 137), fake.requests)
        assertNull(inbox.state.value.history?.nextOffset)
    }

    @Test
    fun acceptsShortPagesBeforeTheEnd() = runBlocking {
        val fake = Fixture().apply {
            rows = history(74)
            serverLimit = 25
        }
        val inbox = fake.inbox()
        inbox.openHistory(1)
        inbox.loadMore(1, 25)
        inbox.loadMore(1, 50)
        inbox.loadMore(1, 74)

        assertEquals(listOf(0, 25, 50, 74), fake.requests)
        assertEquals(74, inbox.state.value.history?.items?.size)
        assertNull(inbox.state.value.history?.nextOffset)
    }

    @Test
    fun deduplicatesOverlappingPagesAndAdvancesByServerRowCount() = runBlocking {
        val fake = Fixture().apply { rows = history(90) }
        val inbox = fake.inbox()
        inbox.openHistory(1)
        fake.rows = listOf(message(91)) + fake.rows
        inbox.loadMore(1, 50)

        assertEquals(history(90), inbox.state.value.history?.items)
        assertEquals(91, inbox.state.value.history?.nextOffset)
        inbox.loadMore(1, 91)
        assertNull(inbox.state.value.history?.nextOffset)
    }

    @Test
    fun retainsHistoryAndRetriesSameOffsetOnFailureOrRepeatedPage() = runBlocking {
        val fake = Fixture().apply { rows = history(63) }
        val inbox = fake.inbox()
        inbox.openHistory(1)
        val firstPage = inbox.state.value.history
        fake.failOffset = 50
        inbox.loadMore(1, 50)
        assertTrue(inbox.state.value.loadMoreFailed)
        assertEquals(firstPage, inbox.state.value.history)

        fake.failOffset = null
        fake.repeatFirstPage = true
        inbox.loadMore(1, 50)
        assertTrue(inbox.state.value.loadMoreFailed)
        assertEquals(firstPage, inbox.state.value.history)

        fake.repeatFirstPage = false
        inbox.loadMore(1, 50)
        assertFalse(inbox.state.value.loadMoreFailed)
        assertEquals(fake.rows, inbox.state.value.history?.items)
        assertEquals(listOf(0, 50, 50, 50), fake.requests)
    }

    @Test
    fun failedOpenDoesNotClearUnreadBadge() = runBlocking {
        val fake = Fixture().apply { rows = history(3) }
        val inbox = fake.inbox()
        inbox.refreshUnread(1)
        fake.rows = history(4)
        inbox.refreshUnread(1)
        fake.failOffset = 0
        inbox.openHistory(1)
        assertTrue(inbox.state.value.refreshFailed)
        assertEquals(1, inbox.state.value.unreadCount)
        assertFalse(inbox.state.value.isRefreshing)

        fake.failOffset = null
        inbox.openHistory(1)
        assertFalse(inbox.state.value.refreshFailed)
        assertEquals(0, inbox.state.value.unreadCount)
    }

    @Test
    fun distinguishesMessagesWithSameTimestampAcrossPageBoundary() = runBlocking {
        val sameTime = (1..52).map { message(it, time = 100) }
        val fake = Fixture().apply { rows = sameTime + message(0) }
        val inbox = fake.inbox()
        inbox.refreshUnread(1)
        assertEquals(52, fake.marks[1L]?.idsAtTime?.size)
        fake.rows = sameTime + message(53, time = 100) + message(0)
        inbox.refreshUnread(1)
        assertEquals(1, inbox.state.value.unreadCount)
        inbox.openHistory(1)
        inbox.refreshUnread(1)
        assertEquals(0, inbox.state.value.unreadCount)
    }

    @Test
    fun incompleteReadCheckKeepsTheFirstPageBrowsable() = runBlocking {
        val sameTime = (1..52).map { message(it, time = 100) }
        val fake = Fixture().apply { rows = sameTime + message(0) }
        val inbox = fake.inbox()
        fake.failOffset = 50
        inbox.openHistory(1)

        assertTrue(inbox.state.value.refreshFailed)
        assertEquals(50, inbox.state.value.history?.items?.size)
        assertNull(fake.marks[1L])
        fake.failOffset = null
        inbox.loadMore(1, 50)
        assertEquals(fake.rows, inbox.state.value.history?.items)
    }

    @Test
    fun removingLatestReadMessageDoesNotMakeOlderHistoryUnread() = runBlocking {
        val fake = Fixture().apply { rows = history(75) }
        val inbox = fake.inbox()
        inbox.openHistory(1)
        fake.rows = history(65)
        inbox.refreshUnread(1)
        assertEquals(0, inbox.state.value.unreadCount)
        inbox.openHistory(1)
        assertEquals(Instant.ofEpochSecond(75), fake.marks[1L]?.time)
    }

    @Test
    fun ignoresLateOldAccountResponseAndPreservesEachAccountMark() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val marks = mutableMapOf<Long, MarketNotificationReadMark>()
        val inbox = MarketNotificationInbox(
            fetchPage = { id, _, offset ->
                if (offset > 0) emptyList() else if (id == 1L) {
                    started.complete(Unit)
                    release.await()
                    listOf(message(1))
                } else listOf(message(2))
            },
            readMark = marks::get,
            writeMark = { id, mark -> marks[id] = mark },
        )
        inbox.selectAccount(1)
        val oldRequest = launch { inbox.openHistory(1) }
        started.await()
        inbox.selectAccount(2)
        assertNull(inbox.state.value.history)
        inbox.openHistory(2)
        release.complete(Unit)
        oldRequest.join()

        assertEquals(setOf(2L), marks.keys)
        assertEquals(listOf(message(2)), inbox.state.value.history?.items)
        inbox.closeHistory(2)
        assertNull(inbox.state.value.history)
        assertEquals(setOf(2L), marks.keys)
        inbox.selectAccount(null)
        inbox.refreshUnread(2)
        assertNull(inbox.state.value.accountId)
    }
}
