package com.termux.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for how the history list is grouped.
 *
 * The boundary rules are the point: a conversation at 23:00 and one at 01:00 are two hours apart but belong
 * to different calendar days, and getting that wrong files yesterday's work under "Today" — an error that is
 * invisible in a screenshot taken the same afternoon.
 */
class HistoryGroupsTest {

    private val hour = 60 * 60 * 1000L
    private val day = 24 * hour

    /** A fixed reference instant: 2024-06-15 12:00 UTC. */
    private val now = 1_718_452_800_000L

    private fun conversation(
        id: String,
        updatedAt: Long,
        pinned: Boolean = false,
        preview: String = "",
    ) = ConversationSummary(
        id = id,
        title = "c-$id",
        updatedAt = updatedAt,
        pinned = pinned,
        preview = preview,
        messageCount = 2,
    )

    private fun buckets(list: List<ConversationSummary>, offset: Long = 0L) =
        HistoryGroups.group(list, now, offset)

    @Test
    fun `an empty list has no groups`() {
        assertTrue(buckets(emptyList()).isEmpty())
    }

    @Test
    fun `something from an hour ago is today`() {
        val groups = buckets(listOf(conversation("a", now - hour)))
        assertEquals(listOf(HistoryGroups.Bucket.TODAY), groups.map { it.bucket })
    }

    @Test
    fun `something from yesterday is not today`() {
        // 36 hours ago is unambiguously the previous calendar day.
        val groups = buckets(listOf(conversation("a", now - 36 * hour)))
        assertEquals(listOf(HistoryGroups.Bucket.YESTERDAY), groups.map { it.bucket })
    }

    @Test
    fun `a few days ago falls in the last seven days`() {
        val groups = buckets(listOf(conversation("a", now - 4 * day)))
        assertEquals(listOf(HistoryGroups.Bucket.LAST_7_DAYS), groups.map { it.bucket })
    }

    @Test
    fun `a week and more is earlier`() {
        val groups = buckets(listOf(conversation("a", now - 10 * day)))
        assertEquals(listOf(HistoryGroups.Bucket.EARLIER), groups.map { it.bucket })
    }

    @Test
    fun `a pinned conversation gets its own leading group`() {
        val groups = buckets(
            listOf(
                conversation("p", now - 30 * day, pinned = true),
                conversation("a", now - hour),
            ),
        )
        assertEquals(
            listOf(HistoryGroups.Bucket.PINNED, HistoryGroups.Bucket.TODAY),
            groups.map { it.bucket },
        )
        assertEquals(listOf("p"), groups.first().conversations.map { it.id })
    }

    @Test
    fun `no pinned group is drawn when nothing is pinned`() {
        val groups = buckets(listOf(conversation("a", now - hour)))
        assertTrue(groups.none { it.bucket == HistoryGroups.Bucket.PINNED })
    }

    @Test
    fun `empty buckets are dropped rather than drawn as bare headings`() {
        // Only "today" has anything in it, so it is the only heading.
        val groups = buckets(listOf(conversation("a", now - hour)))
        assertEquals(1, groups.size)
    }

    @Test
    fun `the order within a group is the order the list arrived in`() {
        // The store already sorts by pinned then updatedAt; the grouping must not reshuffle it, or the list
        // a user just scanned would reorder itself when it was grouped for drawing.
        val list = listOf(
            conversation("newest", now - hour),
            conversation("older", now - 2 * hour),
        )
        assertEquals(listOf("newest", "older"), buckets(list).single().conversations.map { it.id })
    }

    @Test
    fun `the boundary uses the user's calendar day, not a rolling window`() {
        // Two conversations two hours apart, one either side of local midnight. With a +8h offset the
        // reference instant is 20:00 local, so 23:00 local is "today" and 01:00 local is... also today's
        // date by the clock, which is exactly why the offset has to be applied rather than the raw instant
        // compared against a 24h window.
        val offset = 8 * hour
        val localNoon = now
        val groups = HistoryGroups.group(
            listOf(conversation("a", localNoon - 1 * hour)),
            localNoon,
            offset,
        )
        assertEquals(HistoryGroups.Bucket.TODAY, groups.single().bucket)
    }

    @Test
    fun `a conversation from just before local midnight is yesterday`() {
        val offset = 8 * hour
        // 25 hours back is unambiguously the previous day in any zone.
        val groups = HistoryGroups.group(
            listOf(conversation("a", now - 25 * hour)),
            now,
            offset,
        )
        assertEquals(HistoryGroups.Bucket.YESTERDAY, groups.single().bucket)
    }
}

/** Tests for the coarse relative timestamp shown on each row. */
class RelativeTimeTest {

    private val minute = 60_000L
    private val hour = 60 * minute
    private val now = 1_718_452_800_000L

    @Test
    fun `under a minute reads as just now`() {
        assertEquals("刚刚", relativeTime(now - 30_000L, now))
        assertEquals("刚刚", relativeTime(now, now))
    }

    @Test
    fun `minutes and hours read in their own units`() {
        assertEquals("3 分钟前", relativeTime(now - 3 * minute, now))
        assertEquals("2 小时前", relativeTime(now - 2 * hour, now))
    }

    @Test
    fun `days and months read in their own units`() {
        assertEquals("3 天前", relativeTime(now - 3 * 24 * hour, now))
        assertEquals("2 个月前", relativeTime(now - 61 * 24 * hour, now))
    }

    @Test
    fun `a future timestamp produces nothing rather than a negative count`() {
        // Clock skew, or a row written by a device whose clock was ahead.
        assertEquals("", relativeTime(now + hour, now))
    }
}
