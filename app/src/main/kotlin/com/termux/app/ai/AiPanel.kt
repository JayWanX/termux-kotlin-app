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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Visibility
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

/** How long the copy button shows its confirmation before returning to "Copy". */
private const val COPY_CONFIRM_MS = 1400L

/**
 * How often a streaming reply is re-parsed while it is still arriving.
 *
 * Fast enough that the text never looks a whole word behind the model, slow enough that re-measuring a
 * `TextView` does not compete with the terminal for frames. A little over 8 renders a second.
 */
private const val STREAM_MARKDOWN_THROTTLE_MS = 120L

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
    /** Starts a new conversation, leaving the current one in history. */
    onNewConversation: () -> Unit = {},
    /** Opens the conversation history. */
    onOpenHistory: () -> Unit = {},
    /** True while the panel is showing the history list instead of the transcript. */
    historyMode: Boolean = false,
    /** The stored conversations, as the history list shows them. */
    conversations: List<ConversationSummary> = emptyList(),
    /** The conversation currently open, marked in the list. */
    currentConversationId: String? = null,
    onOpenConversation: (String) -> Unit = {},
    onDeleteConversation: (String) -> Unit = {},
    onExportConversation: (String) -> Unit = {},
    onTogglePinConversation: (String, Boolean) -> Unit = { _, _ -> },
    /** Leaves history mode and returns to the transcript. */
    onCloseHistory: () -> Unit = {},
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
                    if (historyMode) {
                        // The same sheet switches body rather than opening a second one: a dialog would
                        // stack a modal over the panel, covering the transcript from the wrong layer.
                        ConversationHistoryView(
                            summaries = conversations,
                            currentId = currentConversationId,
                            onOpen = onOpenConversation,
                            onNewConversation = onNewConversation,
                            onDelete = onDeleteConversation,
                            onExport = onExportConversation,
                            onTogglePin = onTogglePinConversation,
                            onBack = onCloseHistory,
                        )
                    } else {
                        PanelHeader(
                            onNewConversation = onNewConversation,
                            onOpenHistory = onOpenHistory,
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
                                    isStreaming = state.isRunning && index == 0 &&
                                        message.role == ChatMsg.ROLE_ASSISTANT,
                                    streamMarkdown = state.streamMarkdown,
                                )
                            }
                        }
                    }
                }

                // The composer belongs to the transcript. In history mode the panel's own footer action is
                // "new conversation", so leaving the input bar visible would offer two ways to start one
                // and leave a text field that cannot send anything.
                if (!historyMode) {
                    state.pendingConfirmation?.let { summary ->
                        ConfirmationBar(summary = summary, onConfirm = onConfirm)
                    }

                    InputBar(
                        value = input,
                        enabled = !state.isRunning && state.pendingConfirmation == null,
                        running = state.isRunning,
                        onValueChange = { input = it },
                        onSend = {
                            val text = input.trim()
                            if (text.isNotEmpty()) {
                                input = ""
                                onSend(text)
                            }
                        },
                        onStop = onStop,
                    )
                }
            }
        }
    }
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
    onNewConversation: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    // Two controls, no title on a phone, and no close button at all.
    //
    // The width is the constraint that decides this. The panel is 36% of the screen, so a 411dp phone gives
    // it ~148dp and the header has ~128dp of content space. "Assistant" at 15sp bold is ~66dp and two
    // 32dp buttons are 64dp - 130dp, which does not fit. Dropping the *title* on a narrow panel costs
    // nothing, because the sheet is single-purpose and the two icons say what it is; squeezing the title to
    // "Ass…" would cost the header its meaning.
    //
    // The close button is gone entirely: the panel has a dismiss gesture, and a permanent 32dp control for
    // something used once per visit was the least valuable thing in this band. The back key covers
    // discoverability (see AiPanelController).
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(PanelChrome.HEADER_HEIGHT_DP.dp)
            .padding(
                start = PanelChrome.HEADER_START_PADDING_DP.dp,
                end = PanelChrome.HEADER_END_PADDING_DP.dp,
            ),
    ) {
        val roomForTitle = maxWidth >= PanelChrome.TITLE_VISIBLE_MIN_WIDTH_DP.dp
        Row(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (roomForTitle) {
                Text(
                    "Assistant",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = PanelChrome.TITLE_SIZE_SP.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Takes the slack either way, so the controls stay pinned to the trailing edge.
            Spacer(Modifier.weight(1f))
            HeaderIconButton(
                icon = {
                    Icon(
                        Icons.Outlined.Add,
                        contentDescription = stringResource(R.string.action_new_conversation),
                        tint = headerIconTint(),
                    )
                },
                onClick = onNewConversation,
            )
            HeaderIconButton(
                icon = {
                    Icon(
                        Icons.Outlined.History,
                        contentDescription = stringResource(R.string.assistant_history),
                        tint = headerIconTint(),
                    )
                },
                onClick = onOpenHistory,
            )
        }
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
    streamMarkdown: Boolean = true,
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
                            streaming = isStreaming,
                            streamMarkdown = streamMarkdown,
                        )
                    }
                }
            } else {
                // A message built without blocks — older state, or a hand-written one in a test. There is
                // no recorded order to honour, so the steps go above the text.
                message.steps.forEach { step -> ToolStepRow(step = step) }
                if (message.text.isNotBlank()) {
                    AssistantText(
                        text = message.text,
                        streaming = isStreaming,
                        streamMarkdown = streamMarkdown,
                    )
                }
            }
        }
    }
}

/**
 * Renders one chunk of assistant output.
 *
 * Markdown is rendered whether or not the turn is still running. It used to fall back to plain text while
 * streaming, on the theory that re-parsing per token was too expensive — but the visible cost of that
 * fallback was a single re-layout at the end of every turn, which moves the text the user is reading.
 * Rendering incrementally instead removes that jump; the parse cost is contained by
 * [throttledMarkdown] and by [AssistantMarkdown] caching per block.
 *
 * With [streamMarkdown] off the old fallback is exactly what comes back: plain text until the turn ends,
 * then one reformat. That is the escape hatch for a device that cannot afford the incremental parse.
 */
@Composable
private fun AssistantText(text: String, streaming: Boolean, streamMarkdown: Boolean) {
    if (text.isBlank()) return
    when {
        streaming && streamMarkdown -> AssistantMarkdown(throttledMarkdown(text))
        streaming -> Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )

        else -> AssistantMarkdown(text)
    }
}

/**
 * The reply text, re-sampled at a fixed interval while it is still growing.
 *
 * The throttling is what makes incremental rendering affordable: a reply can arrive at hundreds of tokens
 * per second, and re-measuring a `TextView` that often competes with the terminal for frames.
 *
 * Deliberately a fixed-rate poll rather than `debounce`. `debounce` waits for a quiet gap, and a model that
 * streams steadily never leaves one — the reply would then not appear at all until the turn ended, which is
 * the behaviour being removed here.
 *
 * The poll stops when the turn does: the caller renders [text] directly once [streaming] is false, so the
 * final render is always the complete reply rather than whatever the last tick happened to catch.
 */
@Composable
private fun throttledMarkdown(text: String): String {
    var shown by remember { mutableStateOf(text) }
    val latest by rememberUpdatedState(text)
    LaunchedEffect(Unit) {
        while (true) {
            delay(STREAM_MARKDOWN_THROTTLE_MS)
            shown = latest
        }
    }
    return shown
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
    // No duration at all while the model is still thinking.
    //
    // A live counter was tried and removed: it only advances when a token arrives, so it freezes for
    // seconds at a time on a model that pauses — which reads as a stuck UI rather than as progress. The
    // row now says one short word and then, once, the real total.
    val title = if (block.finished) {
        stringResource(R.string.assistant_reasoning_done, localizedDuration(block.elapsedMs))
    } else {
        stringResource(R.string.assistant_reasoning_thinking)
    }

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
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }

    if (showDetail) {
        TextDetailDialog(
            title = title,
            text = block.text,
            onDismiss = { showDetail = false },
        )
    }
}

/**
 * Formats a duration the way a person reads one at a glance, in the user's language.
 *
 * Three cases, and the sub-second one is the reason this is not simply "seconds with one decimal": a model
 * that deliberated for 200ms did think, and rounding that to `0.2s` or to "under a second" both report the
 * one thing the user cares about — that the turn was fast — less precisely than milliseconds do.
 *
 * The units live in string resources rather than being concatenated here, so a translation can word the
 * row naturally instead of inheriting English word order.
 */
@Composable
private fun localizedDuration(elapsedMs: Long): String = when {
    elapsedMs < 100L -> stringResource(R.string.assistant_reasoning_millis, elapsedMs.toInt())

    elapsedMs < 60_000L -> {
        // One decimal, trimmed: `3.2s`, but `3s` rather than `3.0s`.
        val tenths = (elapsedMs + 50L) / 100L
        val text = if (tenths % 10L == 0L) {
            (tenths / 10L).toString()
        } else {
            "${tenths / 10L}.${tenths % 10L}"
        }
        stringResource(R.string.assistant_reasoning_seconds, text)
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
    elapsedMs < 100L -> "${elapsedMs}ms"
    elapsedMs < 60_000L -> {
        val tenths = (elapsedMs + 50L) / 100L
        if (tenths % 10L == 0L) "${tenths / 10L}s" else "${tenths / 10L}.${tenths % 10L}s"
    }
    else -> {
        val totalSeconds = (elapsedMs + 500L) / 1000L
        "${totalSeconds / 60L}m ${totalSeconds % 60L}s"
    }
}

/**
 * One tool step: a single line, in the same shape as the reasoning row above it.
 *
 * The row used to be two lines — a label and a truncated result under it — which at twelve steps turned
 * the transcript into a wall of grey text and buried the reply. One line per call keeps the *shape* of the
 * turn legible: the user can see at a glance how many things the model did without reading any of them.
 *
 * The status is carried by the icon's colour rather than by a separate dot. A dot plus an icon is two
 * elements saying one thing, and with the row down to one line there is no longer room for both.
 *
 * The trailing expand glyph is gone for the same reason. The whole row is the target, and its meaning is
 * already conveyed by the icon, so `semantics` carries the click for accessibility instead.
 */
@Composable
private fun ToolStepRow(step: TurnStep) {
    var showDetail by remember(step) { mutableStateOf(false) }
    // Only a step with more behind it is tappable, so the affordance never promises a dialog that would
    // just repeat the row.
    val tappable = step.hasMore

    val tint = when {
        step.isError -> MaterialTheme.colorScheme.error
        step.finished -> MaterialTheme.colorScheme.primary
        // In flight. The muted role rather than `secondary`: this theme maps secondary to primary, so a
        // running step and a finished one drew the identical colour.
        else -> Color(LocalTermuxPalette.current.onSurfaceMuted)
    }
    val textColor = if (step.isError) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    if (showDetail) {
        ToolDetailDialog(step = step, onDismiss = { showDetail = false })
    }

    // Resolved here because the semantics lambda is not a composable scope.
    val showFullLabel = stringResource(R.string.assistant_show_full_output)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(7.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .then(
                if (tappable) {
                    Modifier
                        .clickable { showDetail = true }
                        .semantics { contentDescription = step.label + " · " + showFullLabel }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 7.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = toolIcon(step.tool),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = step.label,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            // One line, ellipsised by Compose. A long path or a long command must not wrap: a wrapping row
            // is what made the tool section tall enough to hide the reply.
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * The icon for a tool.
 *
 * Every tool gets one that says what it does rather than that it is a tool: a document for reading, a
 * crossed-out bin for deleting, a terminal prompt for running a command. An unknown tool falls back to a
 * wrench — the generic "did something" glyph — so a tool added without an entry here still renders instead
 * of crashing or showing nothing.
 */
private fun toolIcon(tool: String): androidx.compose.ui.graphics.vector.ImageVector = when (tool) {
    "read_file" -> Icons.Outlined.Description
    "write_file" -> Icons.Outlined.NoteAdd
    "edit_file" -> Icons.Outlined.EditNote
    "multi_edit" -> Icons.Outlined.PlaylistAdd
    "list_files" -> Icons.Outlined.FolderOpen
    "move_file" -> Icons.Outlined.DriveFileMove
    "delete_file" -> Icons.Outlined.DeleteOutline
    "send_command" -> Icons.Outlined.Terminal
    "send_key" -> Icons.Outlined.Keyboard
    "read_terminal" -> Icons.Outlined.Visibility
    else -> Icons.Outlined.Build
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
    /** True while a turn is running, which turns the send button into a stop button. */
    running: Boolean,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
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
        SendButton(
            canSend = canSend,
            running = running,
            palette = palette,
            onSend = onSend,
            onStop = onStop,
        )
    }
}

/**
 * The circular action button at the end of the composer.
 *
 * One button, three states: it sends when there is something to send, it stops while a turn is running, and
 * it is inert when the field is empty. Modelling stop as this button rather than as a header control is what
 * mainstream agent clients do, and it buys two things here: the header is freed of a control that changed
 * shape mid-turn (which made the icons beside it jump), and "the thing that started the turn is the thing
 * that ends it" needs no explaining.
 *
 * The disabled state is a separate pair of colours rather than the accent at reduced alpha: this button is
 * disabled whenever the field is empty, which is most of the time, and a faint accent still reads as a live
 * control. Drawn as a bare box rather than with `FilledIconButton`, which paints its own container in its
 * own disabled colour and would override the palette here.
 */
@Composable
private fun SendButton(
    canSend: Boolean,
    running: Boolean,
    palette: TermuxUiColorScheme.Scheme,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    // Stop is always live: a turn that is running must be interruptible even with an empty field.
    val live = running || canSend
    val fill = when {
        running -> Color(ComposerTint.sendFill(palette))
        canSend -> Color(ComposerTint.sendFill(palette))
        else -> Color(ComposerTint.sendFillDisabled(palette))
    }
    val glyph = when {
        running -> Color(ComposerTint.sendGlyph(palette))
        canSend -> Color(ComposerTint.sendGlyph(palette))
        else -> Color(ComposerTint.sendGlyphDisabled(palette))
    }
    val label = if (running) {
        stringResource(R.string.assistant_stop)
    } else {
        stringResource(R.string.terminal_toolbar_text_input_send)
    }
    Box(
        modifier = Modifier
            .size(ComposerSpec.SEND_SIZE_DP.dp)
            .clip(CircleShape)
            .background(fill)
            .clickable(enabled = live) { if (running) onStop() else onSend() }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (running) Icons.Filled.Stop else Icons.Filled.Send,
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
