package com.termux.app.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.termux.R
import com.termux.app.terminal.ComposerSpec
import com.termux.app.terminal.ComposerTint
import com.termux.app.terminal.PanelChrome
import com.termux.app.terminal.TerminalPalette
import com.termux.app.ui.compose.theme.LocalTermuxPalette
import com.termux.app.ui.compose.theme.TermuxTheme
import com.termux.app.ui.settings.data.Theme
import com.termux.shared.terminal.TerminalState
import com.termux.shared.theme.TermuxUiColorScheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Travel that counts as a deliberate dismiss swipe inside the panel.
 */
private val DISMISS_SWIPE_THRESHOLD = 32.dp

/**
 * How much the vertical drift may contribute to a dismiss swipe, relative to the horizontal travel.
 */
private const val DISMISS_MAX_VERTICAL_RATIO = 0.67f

/**
 * Delay before the dismiss gesture is armed after the panel appears.
 */
private const val DISMISS_ARM_DELAY_MS = 250L

/**
 * Widest a message bubble may get, as a fraction of the panel.
 */
private const val BUBBLE_MAX_WIDTH_FRACTION = 0.86f

/**
 * How much of a tool step's detail the row shows before eliding.
 */
private const val TRUNCATED_DETAIL_CHARS = 120

/** How long the copy button shows its confirmation before returning to "Copy". */
private const val COPY_CONFIRM_MS = 1400L

/**
 * The assistant panel.
 *
 * A plain function of [SessionState]: the panel owns no conversation of its own, so the same state can
 * be rendered in a test without a live model or a terminal.
 *
 * Rendered as a side panel rather than a full-screen sheet: the point of the assistant is to act on the
 * terminal, so the terminal has to stay visible while reading its replies. On narrow screens the panel
 * takes a fraction of the width for the same reason.
 *
 * Wrapped in [TermuxTheme] so it follows the active terminal theme rather than falling back to the
 * Material default, which would show a bright white sheet inside an otherwise dark app.
 */
@Composable
fun AiPanel(
    state: SessionState,
    terminalState: TerminalState,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onConfirm: (Boolean) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    onExport: () -> Unit = {},
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    openedAtMs: Long = 0L,
    palette: TermuxUiColorScheme.Scheme? = null,
    theme: Theme? = null,
    listState: LazyListState = rememberLazyListState(),
) {
    TermuxTheme(palette = palette, theme = theme) {

        val followState = remember { mutableStateOf(FollowTailState()) }

        LaunchedEffect(listState) {
            listState.interactionSource.interactions.collect { interaction ->
                if (interaction is DragInteraction.Start) {
                    followState.value = followState.value.onDragStart()
                }
            }
        }

        LaunchedEffect(listState) {
            snapshotFlow {
                listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
            }.collect { atTail ->
                followState.value = followState.value.onPositionChanged(atTail)
            }
        }
        var input by rememberSaveable { mutableStateOf("") }
        var confirmReset by remember { mutableStateOf(false) }
        val dismissThreshold = with(LocalDensity.current) { DISMISS_SWIPE_THRESHOLD.toPx() }
        val touchSlopPx = LocalViewConfiguration.current.touchSlop
        var dismissDrag by remember { mutableFloatStateOf(0f) }
        var dismissDragY by remember { mutableFloatStateOf(0f) }
        var dismissArmed by remember { mutableStateOf(false) }
        LaunchedEffect(openedAtMs) {
            dismissArmed = false
            kotlinx.coroutines.delay(DISMISS_ARM_DELAY_MS)
            dismissArmed = true
        }

        // The transcript, newest first, to match the reversed LazyColumn below.
        val reversedMessages = remember(state.messages) { state.messages.asReversed() }

        val currentState by rememberUpdatedState(state)
        LaunchedEffect(listState) {
            snapshotFlow {
                FollowSignal(
                    following = followState.value.following,
                    messageCount = currentState.messages.size,
                    lastMessageTextLength = currentState.messages.lastOrNull()?.text?.length ?: 0,
                    stepsSignature = currentState.messages.joinToString(",") {
                        "${it.steps.size}:${it.stepsExpanded}"
                    },
                )
            }.collect { signal ->
                if (!signal.following || signal.messageCount == 0) return@collect
                if (isAtLiveEdge(listState)) return@collect
                listState.scrollToItem(0)
            }
        }

        LaunchedEffect(state.messages.size) {
            if (state.messages.isNotEmpty()) {
                followState.value = followState.value.onNewMessage()
                listState.scrollToItem(0)
            }
        }

        Surface(
            modifier = modifier.fillMaxSize(),
            shape = RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp),
            shadowElevation = 8.dp,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pointerDismiss(
                            thresholdPx = dismissThreshold,
                            slopPx = touchSlopPx,
                            onDrag = { dx, dy ->
                                dismissDrag += dx
                                dismissDragY += dy
                            },
                            onEnd = {
                                val shouldClose = dismissArmed &&
                                    EdgeSwipe.shouldClose(
                                        accumulatedDx = dismissDrag,
                                        thresholdPx = dismissThreshold,
                                        accumulatedDy = dismissDragY,
                                        maxVerticalRatio = DISMISS_MAX_VERTICAL_RATIO,
                                    )
                                dismissDrag = 0f
                                dismissDragY = 0f
                                if (shouldClose) onClose()
                            },
                            onCancel = {
                                dismissDrag = 0f
                                dismissDragY = 0f
                            },
                        ),
                ) {
                    PanelHeader(
                        state = state,
                        onReset = { confirmReset = true },
                        onStop = onStop,
                        onClose = onClose,
                        onExport = onExport,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(
                            start = 10.dp,
                            end = 10.dp,
                            top = PanelChrome.BODY_PADDING_DP.dp,
                            bottom = 10.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        reverseLayout = true,
                    ) {
                        itemsIndexed(reversedMessages, key = { _, m -> m.id }) { index, message ->
                            MessageBubble(
                                message = message,
                                isStreaming = state.isRunning && index == 0 && message.role == ChatMsg.ROLE_ASSISTANT,
                            )
                        }
                    }
                }

                state.pendingConfirmation?.let { summary ->
                    ConfirmationBar(summary = summary, onConfirm = onConfirm)
                }

                InputBar(
                    value = input,
                    enabled = !state.isRunning && state.pendingConfirmation == null,
                    onValueChange = { input = it },
                    onSend = {
                        val text = input.trim()
                        if (text.isNotEmpty()) {
                            input = ""
                            onSend(text)
                        }
                    },
                )
            }

            if (confirmReset) {
                ClearConversationDialog(
                    onDismiss = { confirmReset = false },
                    onConfirm = {
                        confirmReset = false
                        onReset()
                    },
                )
            }
        }
    }
}

/**
 * Asks before discarding the conversation.
 */
@Composable
private fun ClearConversationDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(R.string.assistant_clear_title),
                style = MaterialTheme.typography.titleSmall
            )
        },
        text = {
            Text(
                stringResource(R.string.assistant_clear_message),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    stringResource(R.string.assistant_clear_confirm),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    stringResource(R.string.action_cancel_generic),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
    )
}

/**
 * Adds the rightward dismiss gesture.
 */
private fun Modifier.pointerDismiss(
    thresholdPx: Float,
    slopPx: Float,
    onDrag: (Float, Float) -> Unit,
    onEnd: () -> Unit,
    onCancel: () -> Unit,
): Modifier = this.pointerInput(thresholdPx, slopPx) {
    awaitPointerEventScope {
        while (true) {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = down.position
            var previous = start
            var claimed = false

            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial)
                    .changes
                    .firstOrNull { it.id == down.id }
                    ?: break
                if (!change.pressed) {
                    if (claimed) {
                        change.consume()
                        onEnd()
                    }
                    break
                }

                val totalX = change.position.x - start.x
                val totalY = change.position.y - start.y
                if (!claimed) {
                    if (kotlin.math.abs(totalX) < slopPx) continue
                    if (kotlin.math.abs(totalX) <= kotlin.math.abs(totalY)) {
                        onCancel()
                        break
                    }
                    claimed = true
                }

                onDrag(change.position.x - previous.x, change.position.y - previous.y)
                previous = change.position
                change.consume()
            }
        }
    }
}

@Composable
private fun PanelHeader(
    state: SessionState,
    onReset: () -> Unit,
    onStop: () -> Unit,
    onClose: () -> Unit,
    onExport: () -> Unit,
) {
    // Deliberately just "Assistant": no "· idle" suffix and no "3/12" round counter. Status and progress
    // are conveyed by the running dot/stop button and by the transcript itself.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(PanelChrome.HEADER_HEIGHT_DP.dp)
            .padding(
                start = PanelChrome.HEADER_START_PADDING_DP.dp,
                end = PanelChrome.HEADER_END_PADDING_DP.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Assistant",
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = PanelChrome.TITLE_SIZE_SP.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // Takes all the slack, so the controls stay pinned to the right edge however long the title is.
        // Giving the title the weight instead would have let the icons sit immediately after it.
        Spacer(Modifier.weight(1f))
        if (state.isRunning) {
            Box(
                modifier = Modifier
                    .padding(end = 2.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
            HeaderIconButton(
                icon = {
                    Icon(
                        Icons.Filled.Stop,
                        contentDescription = stringResource(R.string.assistant_stop),
                        tint = headerIconTint(),
                    )
                },
                onClick = onStop,
            )
        } else if (state.messages.isNotEmpty()) {
            HeaderIconButton(
                icon = {
                    Icon(
                        Icons.Filled.Save,
                        contentDescription = stringResource(R.string.assistant_export_conversation),
                        tint = headerIconTint(),
                    )
                },
                onClick = onExport,
            )
            HeaderIconButton(
                icon = {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.assistant_clear_conversation),
                        tint = headerIconTint(),
                    )
                },
                onClick = onReset,
            )
        }
        HeaderIconButton(
            icon = {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.assistant_close_panel),
                    tint = headerIconTint(),
                )
            },
            onClick = onClose,
        )
    }
}

@Composable
private fun headerIconTint(): Color = Color(LocalTermuxPalette.current.onSurfaceMuted)

@Composable
private fun HeaderIconButton(icon: @Composable () -> Unit, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(PanelChrome.CLOSE_BUTTON_DP.dp),
    ) {
        Box(Modifier.size(PanelChrome.CLOSE_GLYPH_DP.dp), contentAlignment = Alignment.Center) { icon() }
    }
}

@Composable
private fun MessageBubble(
    message: TurnMessage,
    isStreaming: Boolean = false,
) {
    val isUser = message.role == ChatMsg.ROLE_USER
    val alignment = if (isUser) Alignment.End else Alignment.Start

    Column(Modifier.fillMaxWidth(), horizontalAlignment = alignment) {
        if (isUser) {
            BoxWithConstraints(
                Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterEnd,
            ) {
                val maxBubbleWidth = maxWidth * BUBBLE_MAX_WIDTH_FRACTION
                Box(
                    modifier = Modifier
                        .wrapContentWidth()
                        .widthIn(max = maxBubbleWidth)
                        .background(
                            MaterialTheme.colorScheme.primaryContainer,
                            RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    // SelectionContainer makes the user's message selectable and copyable.
                    SelectionContainer {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        } else {
            // Assistant content is laid out flat, in the exact order its events arrived. Tool calls and
            // reasoning are interleaved with model output rather than being sorted to the top.
            if (message.blocks.isNotEmpty()) {
                message.blocks.forEach { block ->
                    when (block) {
                        is TurnBlock.Reasoning -> ReasoningSection(block)
                        is TurnBlock.Step -> ToolStepRow(step = block.step)
                        is TurnBlock.Text -> AssistantText(
                            text = block.text,
                            plain = isStreaming,
                        )
                    }
                }
            } else {
                // A message built without blocks — older state, or a hand-written one in a test. There is
                // no recorded order to honour, so the steps go above the text.
                message.steps.forEach { step -> ToolStepRow(step = step) }
                if (message.text.isNotBlank()) {
                    AssistantText(text = message.text, plain = isStreaming)
                }
            }
        }
    }
}

/**
 * Renders one chunk of assistant output as plain text, with no bubble or background.
 */
@Composable
private fun AssistantText(text: String, plain: Boolean) {
    if (text.isBlank()) return
    if (plain) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    } else {
        AssistantMarkdown(text)
    }
}

/**
 * Renders an assistant reply, giving fenced code blocks their own chrome.
 */
@Composable
private fun AssistantMarkdown(markdown: String) {
    val blocks = remember(markdown) { MarkdownBlocks.split(markdown) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlocks.Block.Prose -> MarkdownText(
                    markdown = block.markdown,
                    color = MaterialTheme.colorScheme.onSurface,
                    codeBackground = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    codeColor = MaterialTheme.colorScheme.onSurface,
                    linkColor = MaterialTheme.colorScheme.primary,
                )

                is MarkdownBlocks.Block.Code -> CodeBlock(language = block.language, code = block.code)
            }
        }
    }
}

/**
 * A fenced code block with a language label and a copy button.
 */
@Composable
private fun CodeBlock(language: String, code: String) {
    val context = LocalContext.current
    var copied by remember(code) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = language.ifBlank { "code" },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    copyToClipboard(context, code)
                    copied = true
                    scope.launch {
                        delay(COPY_CONFIRM_MS)
                        copied = false
                    }
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Icon(
                    imageVector = if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                    contentDescription = null,
                    tint = if (copied) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (copied) "Copied" else "Copy",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (copied) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        Text(
            text = code,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
            softWrap = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, bottom = 8.dp),
        )
    }
}

/**
 * One collapsed line saying the model thought before answering, and for how long.
 *
 * Tapping the row opens a dialog with the complete reasoning text, styled exactly like the tool-call
 * detail dialog. The thinking is never poured into the answer bubble.
 */
@Composable
private fun ReasoningSection(block: TurnBlock.Reasoning) {
    var showDetail by remember(block) { mutableStateOf(false) }
    val duration = localizedDuration(block.elapsedMs)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(7.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .clickable { showDetail = true }
            .padding(horizontal = 7.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.Psychology,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = stringResource(R.string.assistant_reasoning_section, duration),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.Filled.OpenInFull,
            contentDescription = stringResource(R.string.assistant_show_full_output),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(13.dp),
        )
    }

    if (showDetail) {
        TextDetailDialog(
            title = stringResource(R.string.assistant_reasoning_section, duration),
            text = block.text,
            onDismiss = { showDetail = false },
        )
    }
}

/**
 * Formats a duration the way a person reads one at a glance, in the user's language.
 *
 * The units live in string resources rather than being concatenated here, so a translation can word the
 * row naturally instead of inheriting English word order.
 */
@Composable
private fun localizedDuration(elapsedMs: Long): String = when {
    elapsedMs < 60_000L -> {
        val seconds = (elapsedMs + 500L) / 1000L
        if (seconds <= 0L) {
            stringResource(R.string.assistant_reasoning_under_second)
        } else {
            stringResource(R.string.assistant_reasoning_seconds, seconds.toInt())
        }
    }

    else -> {
        val totalSeconds = (elapsedMs + 500L) / 1000L
        stringResource(
            R.string.assistant_reasoning_minutes,
            (totalSeconds / 60L).toInt(),
            (totalSeconds % 60L).toInt(),
        )
    }
}

/**
 * Formats a duration the way a person reads one at a glance.
 *
 * Android-free so plain-JVM tests can assert on it. The panel uses [localizedDuration], which adds the
 * user's units.
 */
internal fun formatDuration(elapsedMs: Long): String = when {
    elapsedMs <= 0L -> ""
    elapsedMs < 1000L -> "<1s"
    elapsedMs < 60_000L -> "${(elapsedMs + 500L) / 1000L}s"
    else -> {
        val totalSeconds = (elapsedMs + 500L) / 1000L
        "${totalSeconds / 60L}m ${totalSeconds % 60L}s"
    }
}

/**
 * One tool step, and the dialog that shows its full arguments and result.
 *
 * Each row owns its dialog, so two steps in one reply open independently — a panel-wide value would make
 * the second open close the first.
 */
@Composable
private fun ToolStepRow(step: TurnStep) {
    var showDetail by remember(step) { mutableStateOf(false) }
    val dot = when {
        step.isError -> MaterialTheme.colorScheme.error
        step.finished -> MaterialTheme.colorScheme.primary
        else -> Color(LocalTermuxPalette.current.onSurfaceMuted)
    }
    // Only a step with more behind it is tappable, so the affordance never promises a dialog that would
    // just repeat the row.
    val tappable = step.hasMore

    if (showDetail) {
        ToolDetailDialog(step = step, onDismiss = { showDetail = false })
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
            .then(if (tappable) Modifier.clickable { showDetail = true } else Modifier)
            .padding(horizontal = 7.dp, vertical = 5.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier
                .padding(top = 4.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(dot),
        )
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = step.label,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (step.detail.isNotBlank()) {
                Text(
                    // A truncated row still has to look truncated, otherwise the dialog is the only way
                    // to discover that there is more.
                    text = if (tappable && step.detail.length > TRUNCATED_DETAIL_CHARS) {
                        step.detail.take(TRUNCATED_DETAIL_CHARS) + "…"
                    } else {
                        step.detail.take(220)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (step.isError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                    },
                    fontFamily = FontFamily.Monospace,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (tappable) {
            Icon(
                imageVector = Icons.Filled.OpenInFull,
                contentDescription = stringResource(R.string.assistant_show_full_output),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

/**
 * Shows everything a tool step was given and everything it returned.
 */
@Composable
private fun ToolDetailDialog(step: TurnStep, onDismiss: () -> Unit) {
    TextDetailDialog(
        title = step.label,
        text = step.fullText,
        titleColor = if (step.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        monospace = true,
        onDismiss = onDismiss,
    )
}

/**
 * The shared full-detail dialog, used for both tool calls and reasoning so the two look identical.
 */
@Composable
private fun TextDetailDialog(
    title: String,
    text: String,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    monospace: Boolean = false,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
        ) {
            Column(Modifier.padding(14.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = if (monospace) FontFamily.Monospace else null,
                    color = titleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                ) {
                    SelectionContainer {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = if (monospace) FontFamily.Monospace else null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            copyToClipboard(context, text)
                            onDismiss()
                        },
                    ) { Text(stringResource(R.string.action_copy_generic)) }
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
                }
            }
        }
    }
}

/** Puts [text] on the clipboard. Shared by the dialog and the code-block buttons. */
private fun copyToClipboard(context: android.content.Context, text: String) {
    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
        as? android.content.ClipboardManager ?: return
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Termux", text))
}

/**
 * The approval prompt for a command that needs to be allowed before it runs.
 */
@Composable
private fun ConfirmationBar(summary: String, onConfirm: (Boolean) -> Unit) {
    val accent = Color(TerminalPalette.saturate(LocalTermuxPalette.current.error, 0.75f))
    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.fillMaxWidth().padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.GppMaybe,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    stringResource(R.string.assistant_approval_required),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                )
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 20.dp, top = 4.dp, bottom = 2.dp),
            )
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    onClick = { onConfirm(false) },
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Text(
                        stringResource(R.string.action_deny),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = { onConfirm(true) },
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Text(
                        stringResource(R.string.action_allow),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun InputBar(
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    val density = LocalDensity.current.density
    val palette = LocalTermuxPalette.current
    var fieldHeight by remember { mutableIntStateOf(0) }
    val centered = ComposerLayout.sendButtonCentered(fieldHeight, density)

    val fill = Color(ComposerTint.fill(palette))
    val stroke = Color(ComposerTint.stroke(palette))
    val focusStroke = Color(ComposerTint.focusStroke(palette))
    val textColor = Color(ComposerTint.text(palette))
    val hintColor = Color(ComposerTint.hint(palette))
    val canSend = enabled && value.isNotBlank()

    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(ComposerSpec.OUTER_PADDING_DP.dp),
        verticalAlignment = if (centered) Alignment.CenterVertically else Alignment.Bottom,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .weight(1f)
                .heightIn(
                    min = ComposerSpec.FIELD_MIN_HEIGHT_DP.dp,
                    max = ComposerSpec.FIELD_MAX_HEIGHT_DP.dp,
                )
                .onSizeChanged { fieldHeight = it.height },
            enabled = enabled,
            textStyle = TextStyle(
                color = textColor,
                fontSize = ComposerSpec.TEXT_SIZE_SP.sp,
                lineHeight = (ComposerSpec.TEXT_SIZE_SP * 1.35f).sp,
            ),
            cursorBrush = SolidColor(Color(ComposerTint.cursor(palette))),
            maxLines = 4,
            interactionSource = interactionSource,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { onSend() }),
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(fill, RoundedCornerShape(ComposerSpec.CORNER_RADIUS_DP.dp))
                        .border(
                            width = ComposerSpec.STROKE_DP.dp,
                            color = if (focused) focusStroke else stroke,
                            shape = RoundedCornerShape(ComposerSpec.CORNER_RADIUS_DP.dp),
                        )
                        .padding(
                            horizontal = ComposerSpec.PADDING_HORIZONTAL_DP.dp,
                            vertical = ComposerSpec.PADDING_VERTICAL_DP.dp,
                        ),
                    contentAlignment = Alignment.TopStart,
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = stringResource(R.string.assistant_input_hint),
                            style = TextStyle(
                                color = hintColor,
                                fontSize = ComposerSpec.TEXT_SIZE_SP.sp,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
            },
        )
        Spacer(Modifier.width(ComposerSpec.SEND_GAP_DP.dp))
        SendButton(canSend = canSend, palette = palette, onSend = onSend)
    }
}

/**
 * The circular send button, in both of its states.
 */
@Composable
private fun SendButton(
    canSend: Boolean,
    palette: TermuxUiColorScheme.Scheme,
    onSend: () -> Unit,
) {
    val fill = if (canSend) {
        Color(ComposerTint.sendFill(palette))
    } else {
        Color(ComposerTint.sendFillDisabled(palette))
    }
    val glyph = if (canSend) {
        Color(ComposerTint.sendGlyph(palette))
    } else {
        Color(ComposerTint.sendGlyphDisabled(palette))
    }
    val sendLabel = stringResource(R.string.terminal_toolbar_text_input_send)
    Box(
        modifier = Modifier
            .size(ComposerSpec.SEND_SIZE_DP.dp)
            .clip(CircleShape)
            .background(fill)
            .clickable(enabled = canSend, onClick = onSend)
            .semantics { contentDescription = sendLabel },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Send,
            contentDescription = null,
            tint = glyph,
            modifier = Modifier.size(ComposerSpec.SEND_GLYPH_DP.dp),
        )
    }
}

/**
 * Whether the transcript is showing its live edge — the newest message.
 */
internal fun isAtLiveEdge(state: LazyListState): Boolean =
    state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0

/**
 * The inputs the transcript's follow rule reacts to.
 */
internal data class FollowSignal(
    val following: Boolean,
    val messageCount: Int,
    val lastMessageTextLength: Int,
    val stepsSignature: String,
)

/**
 * Decides whether the transcript should keep chasing the newest text.
 */
internal class FollowTailState {

    var following: Boolean = true
        private set

    private var draggedAwayFromTail: Boolean = false

    fun onDragStart(): FollowTailState = apply {
        following = false
        draggedAwayFromTail = false
    }

    fun onPositionChanged(atTail: Boolean): FollowTailState = apply {
        if (atTail) {
            if (draggedAwayFromTail) following = true
        } else if (!following) {
            draggedAwayFromTail = true
        }
    }

    fun onNewMessage(): FollowTailState = apply {
        following = true
        draggedAwayFromTail = false
    }
}
