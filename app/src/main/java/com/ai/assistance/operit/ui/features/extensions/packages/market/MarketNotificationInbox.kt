package com.ai.assistance.operit.ui.features.extensions.packages.market

import com.ai.assistance.operit.data.api.MarketV2Notification
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class MarketNotificationReadMark(
    val time: Instant,
    val idsAtTime: Set<String>,
) {
    fun advanceTo(mark: MarketNotificationReadMark): MarketNotificationReadMark = when {
        mark.time > time -> mark
        mark.time == time -> copy(idsAtTime = idsAtTime + mark.idsAtTime)
        else -> this
    }
}

internal data class MarketNotificationHistory(
    val items: List<MarketV2Notification>,
    val nextOffset: Int?,
)

internal data class MarketNotificationInboxState(
    val accountId: Long? = null,
    val unreadCount: Int = 0,
    val history: MarketNotificationHistory? = null,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val refreshFailed: Boolean = false,
    val loadMoreFailed: Boolean = false,
)

internal fun marketNotificationBadgeText(count: Int): String? = when {
    count <= 0 -> null
    count > 99 -> "99+"
    else -> count.toString()
}

// 账号观察和界面操作在主线程调度。每次切换账号都会使旧请求失效。
internal class MarketNotificationInbox(
    private val fetchPage: suspend (accountId: Long, limit: Int, offset: Int) -> List<MarketV2Notification>,
    private val readMark: (Long) -> MarketNotificationReadMark?,
    private val writeMark: (Long, MarketNotificationReadMark) -> Unit,
    private val onFailure: (Exception) -> Unit = {},
) {
    private class Account(val id: Long, val mutex: Mutex = Mutex())

    private var account: Account? = null
    private val _state = MutableStateFlow(MarketNotificationInboxState())
    val state = _state.asStateFlow()

    fun selectAccount(id: Long?) {
        if (account?.id == id) return
        account = id?.let { Account(it) }
        _state.value = MarketNotificationInboxState(accountId = id)
    }

    suspend fun refreshUnread(accountId: Long) = withAccount(accountId) { current ->
        try {
            val page = page(current, offset = 0)
            val previous = readMark(accountId)
            val head = scanHead(current, page, previous)
            if (account === current) {
                if (previous == null) writeMark(accountId, head.mark)
                _state.value = _state.value.copy(unreadCount = head.unreadCount)
            }
        } catch (error: Exception) {
            reportFailure(current, error)
        }
    }

    suspend fun openHistory(accountId: Long) = withAccount(accountId) { current ->
        _state.value = _state.value.copy(isRefreshing = true, refreshFailed = false)
        try {
            val page = page(current, offset = 0)
            // 历史读取成功后即可浏览，已读检查失败时不丢弃这页消息。
            _state.value = _state.value.copy(
                history = MarketNotificationHistory(
                    items = page.distinctBy { it.id },
                    nextOffset = page.size.takeIf { page.isNotEmpty() },
                ),
                loadMoreFailed = false,
            )
            val head = scanHead(current, page, previous = null)
            if (account === current) {
                val mark = readMark(accountId)?.advanceTo(head.mark) ?: head.mark
                writeMark(accountId, mark)
                _state.value = _state.value.copy(unreadCount = 0)
            }
        } catch (error: Exception) {
            reportFailure(current, error)
            if (account === current) _state.value = _state.value.copy(refreshFailed = true)
        } finally {
            if (account === current) _state.value = _state.value.copy(isRefreshing = false)
        }
    }

    fun closeHistory(accountId: Long) {
        if (account?.id == accountId) {
            _state.value = _state.value.copy(
                history = null,
                isRefreshing = false,
                isLoadingMore = false,
                refreshFailed = false,
                loadMoreFailed = false,
            )
        }
    }

    suspend fun loadMore(accountId: Long, offset: Int) = withAccount(accountId) { current ->
        val history = _state.value.history ?: return@withAccount
        if (history.nextOffset != offset) return@withAccount
        _state.value = _state.value.copy(isLoadingMore = true, loadMoreFailed = false)
        try {
            val page = page(current, offset)
            if (account === current) {
                val combined = (history.items + page).distinctBy { it.id }
                check(page.isEmpty() || combined.size > history.items.size) { "市场消息分页未前进" }
                _state.value = _state.value.copy(
                    history = MarketNotificationHistory(
                        items = combined,
                        nextOffset = (offset + page.size).takeIf { page.isNotEmpty() },
                    ),
                )
            }
        } catch (error: Exception) {
            reportFailure(current, error)
            if (account === current) _state.value = _state.value.copy(loadMoreFailed = true)
        } finally {
            if (account === current) _state.value = _state.value.copy(isLoadingMore = false)
        }
    }

    private suspend fun withAccount(id: Long, action: suspend (Account) -> Unit) {
        val current = account?.takeIf { it.id == id } ?: return
        current.mutex.withLock {
            if (account === current) action(current)
        }
    }

    private fun reportFailure(current: Account, error: Exception) {
        if (error is CancellationException) throw error
        if (account === current) onFailure(error)
    }

    private suspend fun page(current: Account, offset: Int): List<MarketV2Notification> {
        if (account !== current) throw CancellationException("市场账号已切换")
        val page = fetchPage(current.id, PAGE_SIZE, offset)
        currentCoroutineContext().ensureActive()
        if (account !== current) throw CancellationException("市场账号已切换")
        check(page.all { it.id.isNotBlank() }) { "市场消息缺少 ID" }
        return page
    }

    private data class Head(val mark: MarketNotificationReadMark, val unreadCount: Int)

    // 接口按时间倒序。读到已读边界即可停止，边界同一时间的消息按 ID 区分。
    private suspend fun scanHead(
        current: Account,
        firstPage: List<MarketV2Notification>,
        previous: MarketNotificationReadMark?,
    ): Head {
        val headTime = firstPage.firstOrNull()?.let { Instant.parse(it.createdAt) } ?: Instant.MIN
        val cutoff = previous?.time ?: headTime
        val headIds = mutableSetOf<String>()
        val seen = mutableSetOf<String>()
        var unread = 0
        var offset = 0
        var batch = firstPage
        while (batch.isNotEmpty()) {
            val sizeBefore = seen.size
            for (item in batch) {
                val time = Instant.parse(item.createdAt)
                if (time < cutoff) return Head(MarketNotificationReadMark(headTime, headIds), unread)
                if (!seen.add(item.id)) continue
                if (time == headTime) headIds.add(item.id)
                if (previous != null && (time > previous.time || item.id !in previous.idsAtTime)) unread++
            }
            check(seen.size > sizeBefore) { "市场消息分页未前进" }
            offset += batch.size
            batch = page(current, offset)
        }
        return Head(MarketNotificationReadMark(headTime, headIds), unread)
    }

    private companion object {
        const val PAGE_SIZE = 50
    }
}
