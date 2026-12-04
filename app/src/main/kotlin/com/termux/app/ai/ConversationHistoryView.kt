package com.termux.app.ai

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.termux.R
import com.termux.app.terminal.PanelChrome
import com.termux.app.ui.compose.theme.LocalTermuxPalette
import java.util.concurrent.TimeUnit

/**
 * The conversation history, shown inside the assistant panel rather than in a dialog.
 *
 * A dialog was the obvious alternative and was rejected: the panel is already a side sheet that slides over
 * the terminal, and a modal on top of it would be a second layer of the same idea, covering the transcript
 * the user is trying to move away from. Switching the panel's body keeps one surface and one set of edges.
 *
 * Deliberately *not* a copy of the terminal session list's rows. The two lists look similar and serve
 * opposite purposes, and the differences are what the row is built around:
 *
 * | | terminal sessions | conversations |
 * |---|---|---|
 * | how many | at most 8 | up to 100 |
 * | state | live, running/idle/dead | static |
 * | how it is recognised | a name and a shortcut number | its *content* |
 * | time | meaningless | the main ordering dimension |
 *
 * So: no index badge, no status rule, no inline action strip. The row is a title, a preview of the last
 * message, and a relative time, grouped by day — which is how a person looks for "the thing I was doing
 * yesterday".
 */
@Composable
fun ConversationHistoryView(
    summaries: List<ConversationSummary>,
    currentId: String?,
    onOpen: (String) -> Unit,
    onNewConversation: () -> Unit,
    onDelete: (String) -> Unit,
    onExport: (String) -> Unit,
    onTogglePin: (String, Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    now: Long = System.currentTimeMillis(),
) {
    // The grouping is a calendar-day split, so it needs the user's zone offset rather than UTC: a message
    // at 23:00 and one at 01:00 are two hours apart and belong to different days.
    val zoneOffsetMs = java.util.TimeZone.getDefault().getOffset(now).toLong()
    val groups = remember(summaries, now, zoneOffsetMs) {
        HistoryGroups.group(summaries, now, zoneOffsetMs)
    }

    Column(modifier.fillMaxSize()) {
        HistoryHeader(onBack = onBack)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        if (groups.isEmpty()) {
            EmptyHistory(Modifier.weight(1f).fillMaxWidth())
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = 10.dp,
                    end = 10.dp,
                    top = PanelChrome.BODY_PADDING_DP.dp,
                    bottom = 10.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                groups.forEach { group ->
                    item(key = "group:${group.bucket}") {
                        Text(
                            text = groupTitle(group.bucket),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.padding(start = 6.dp, top = 10.dp, bottom = 4.dp),
                        )
                    }
                    items(group.conversations, key = { it.id }) { conversation ->
                        HistoryRow(
                            conversation = conversation,
                            isCurrent = conversation.id == currentId,
                            now = now,
                            onOpen = { onOpen(conversation.id) },
                            onDelete = { onDelete(conversation.id) },
                            onExport = { onExport(conversation.id) },
                            onTogglePin = { onTogglePin(conversation.id, !conversation.pinned) },
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        NewConversationFooter(onNewConversation = onNewConversation)
    }
}

/**
 * The localized heading for a bucket.
 *
 * Resolved here rather than stored on [HistoryGroups.Group]: the grouping is pure logic that tests run
 * without a Context, and a heading baked into it would be English in every locale.
 */
@Composable
private fun groupTitle(bucket: HistoryGroups.Bucket): String = stringResource(
    when (bucket) {
        HistoryGroups.Bucket.PINNED -> R.string.assistant_history_pinned_group
        HistoryGroups.Bucket.TODAY -> R.string.assistant_history_today
        HistoryGroups.Bucket.YESTERDAY -> R.string.assistant_history_yesterday
        HistoryGroups.Bucket.LAST_7_DAYS -> R.string.assistant_history_last_7_days
        HistoryGroups.Bucket.EARLIER -> R.string.assistant_history_earlier
    },
)

@Composable
private fun HistoryHeader(onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(PanelChrome.HEADER_HEIGHT_DP.dp)
            .padding(
                start = PanelChrome.HEADER_END_PADDING_DP.dp,
                end = PanelChrome.HEADER_START_PADDING_DP.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The back arrow sits on the leading edge, where the title normally is: this mode is a level deeper
        // than the transcript, and the arrow is the conventional way to say so.
        IconButton(
            onClick = onBack,
            modifier = Modifier.size(PanelChrome.CLOSE_BUTTON_DP.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = stringResource(R.string.action_back),
                tint = Color(LocalTermuxPalette.current.onSurfaceMuted),
                modifier = Modifier.size(PanelChrome.CLOSE_GLYPH_DP.dp),
            )
        }
        Spacer(Modifier.width(2.dp))
        Text(
            text = stringResource(R.string.assistant_history),
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = PanelChrome.TITLE_SIZE_SP.sp,
                fontWeight = FontWeight.Bold,
            ),
            // Explicit, not inherited from LocalContentColor: that role is only defined inside a Surface,
            // and this view is also rendered standalone (its tests, and any caller that mounts it directly),
            // where the inherited colour resolves to near-black and draws invisible text on a dark panel.
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EmptyHistory(modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(R.string.assistant_history_empty),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}

/**
 * One conversation.
 *
 * No card and no fill: the rows of a history list are read as a list, and a tinted block per row turns a
 * dozen conversations into a dozen competing buttons. The current one is marked with an accent dot and
 * accent title, which is enough at this density.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryRow(
    conversation: ConversationSummary,
    isCurrent: Boolean,
    now: Long,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit,
    onTogglePin: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.assistant_history_delete_title)) },
            text = { Text(stringResource(R.string.assistant_history_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text(stringResource(R.string.assistant_history_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.action_cancel_generic))
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    val titleColor = if (isCurrent) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(7.dp))
            .combinedClickable(
                onClick = onOpen,
                onLongClick = { menuOpen = true },
            )
            .padding(start = 6.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A dot rather than a rule or a fill: at this density the smallest possible marker.
        Box(Modifier.size(14.dp), contentAlignment = Alignment.Center) {
            if (isCurrent) {
                Box(
                    Modifier.size(5.dp).clip(CircleShape).background(titleColor),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = conversation.title,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val second = when {
                conversation.messageCount == 0 -> stringResource(R.string.assistant_history_no_messages)
                conversation.preview.isNotBlank() -> conversation.preview.replace('\n', ' ')
                else -> relativeTime(conversation.updatedAt, now)
            }
            Text(
                text = second,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // The time is a separate column so the preview's ellipsis does not eat it.
        Text(
            text = relativeTime(conversation.updatedAt, now),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            maxLines = 1,
            modifier = Modifier.padding(start = 6.dp),
        )
        Box {
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier.size(30.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = stringResource(R.string.assistant_history_actions),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(15.dp),
                )
            }
            // A Compose DropdownMenu rather than a platform PopupMenu. The platform menu takes its
            // background from the system theme, which on a dark terminal is a light panel — and
            // PopupMenu exposes no way to override it. This one inherits the palette already in scope.
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(
                                if (conversation.pinned) {
                                    R.string.assistant_history_unpin
                                } else {
                                    R.string.assistant_history_pin
                                },
                            ),
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Outlined.PushPin, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    onClick = {
                        menuOpen = false
                        onTogglePin()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.assistant_history_export)) },
                    leadingIcon = {
                        Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    onClick = {
                        menuOpen = false
                        onExport()
                    },
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(R.string.assistant_history_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    onClick = {
                        menuOpen = false
                        confirmDelete = true
                    },
                )
            }
        }
    }
}

/**
 * The footer's new-conversation button.
 *
 * Placed here rather than in the header for the same reason the session list puts its own action in a
 * footer: it is one primary action for the whole list, and the header has to fit a back arrow and a title
 * in ~128dp. Reuses the session panel's outline-pill styling, which is existing shared vocabulary rather
 * than a copy of its rows.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NewConversationFooter(onNewConversation: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(PanelChrome.FOOTER_PADDING_DP.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(PanelChrome.FOOTER_CONTROL_HEIGHT_DP.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .combinedClickable(onClick = onNewConversation),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = stringResource(R.string.action_new_conversation),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/**
 * How long ago [then] was, in the coarsest unit that is still true.
 *
 * Coarse on purpose: a history list is scanned, not read, and "3 分钟前" beside "今天" twice in the same
 * group would be noise rather than information. The group heading already carries the day.
 */
internal fun relativeTime(then: Long, now: Long): String {
    val delta = now - then
    if (delta < 0) return ""
    val minutes = TimeUnit.MILLISECONDS.toMinutes(delta)
    val hours = TimeUnit.MILLISECONDS.toHours(delta)
    val days = TimeUnit.MILLISECONDS.toDays(delta)
    return when {
        minutes < 1 -> "刚刚"
        minutes < 60 -> "${minutes} 分钟前"
        hours < 24 -> "${hours} 小时前"
        days < 30 -> "${days} 天前"
        else -> "${days / 30} 个月前"
    }
}
