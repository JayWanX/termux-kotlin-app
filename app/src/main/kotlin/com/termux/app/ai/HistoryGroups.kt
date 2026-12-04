package com.termux.app.ai

/**
 * Orders the conversation history into the groups the panel draws.
 *
 * Kept pure and Android-free so the grouping rules are testable without a screen: which group a
 * conversation falls into depends on the current time, and getting that boundary wrong puts yesterday's
 * work under "Today" — the kind of error that is invisible in a screenshot taken the same afternoon.
 */
object HistoryGroups {

    /** One heading and the conversations under it. */
    data class Group(
        /** Which bucket this is; the panel resolves it to a localized heading. */
        val bucket: Bucket,
        val conversations: List<ConversationSummary>,
    )

    /** The day buckets, in the order they are drawn. */
    enum class Bucket { PINNED, TODAY, YESTERDAY, LAST_7_DAYS, EARLIER }

    private const val DAY_MS = 24 * 60 * 60 * 1000L

    /**
     * Splits [conversations] into groups, preserving their incoming order within each group.
     *
     * @param now the reference instant.
     * @param zoneOffsetMs the local offset from UTC, so "today" means the user's calendar day rather than a
     *   rolling 24 hours. A conversation at 23:00 and one at 01:00 belong to different days even though
     *   they are two hours apart.
     */
    fun group(
        conversations: List<ConversationSummary>,
        now: Long,
        zoneOffsetMs: Long = 0L,
    ): List<Group> {
        if (conversations.isEmpty()) return emptyList()

        val pinned = conversations.filter { it.pinned }
        val rest = conversations.filterNot { it.pinned }

        val today = dayIndex(now, zoneOffsetMs)
        val buckets = linkedMapOf(
            Bucket.TODAY to mutableListOf<ConversationSummary>(),
            Bucket.YESTERDAY to mutableListOf(),
            Bucket.LAST_7_DAYS to mutableListOf(),
            Bucket.EARLIER to mutableListOf(),
        )

        rest.forEach { conversation ->
            val age = today - dayIndex(conversation.updatedAt, zoneOffsetMs)
            when {
                age <= 0L -> buckets.getValue(Bucket.TODAY) += conversation
                age == 1L -> buckets.getValue(Bucket.YESTERDAY) += conversation
                age in 2L..6L -> buckets.getValue(Bucket.LAST_7_DAYS) += conversation
                else -> buckets.getValue(Bucket.EARLIER) += conversation
            }
        }

        return buildList {
            if (pinned.isNotEmpty()) add(Group(Bucket.PINNED, pinned))
            buckets.forEach { (bucket, items) ->
                // An empty bucket is dropped rather than drawn as a heading with nothing under it.
                if (items.isNotEmpty()) add(Group(bucket, items))
            }
        }
    }

    /** Days since the epoch in the given zone, so two instants on the same calendar day compare equal. */
    private fun dayIndex(epochMs: Long, zoneOffsetMs: Long): Long =
        Math.floorDiv(epochMs + zoneOffsetMs, DAY_MS)
}
