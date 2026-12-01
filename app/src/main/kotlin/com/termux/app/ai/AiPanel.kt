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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
 *
 * Dismissing was reported as harder than opening, which is backwards: a panel that is hard to get rid of
 * is worse than one that is hard to summon. It is still a gesture that has to be meant, though, because
 * the panel is where the transcript is read: 32dp with the vertical-dominance check in
 * [EdgeSwipe.shouldClose] is deliberate without needing a long drag across a panel that is only a third
 * of the screen wide.
 */
private val DISMISS_SWIPE_THRESHOLD = 32.dp

/**
 * How much the vertical drift may contribute to a dismiss swipe, relative to the horizontal travel.
 *
 * A drag that wanders down as much as it goes right is a scroll, not a push towards the edge.
 */
private const val DISMISS_MAX_VERTICAL_RATIO = 0.67f

/**
 * Delay before the dismiss gesture is armed after the panel appears.
 *
 * The panel opens on a leftward drag that is still under the finger, and the next thing many people do
 * is swipe again to read on. Without a pause, the tail of that second swipe — or the same gesture
 * settling — lands on a panel that has only just mounted and closes it again, which reads as "I opened
 * the assistant and it left immediately". A quarter second is below the time it takes to react to the
 * panel appearing, so it costs nothing in practice.
 */
private const val DISMISS_ARM_DELAY_MS = 250L

/**
 * Widest a message bubble may get, as a fraction of the panel.
 *
 * Below 1 so a bubble never touches the far edge, which is what keeps it readable as a bubble and
 * makes the side it hangs from obvious. Applied through [androidx.compose.foundation.layout.widthIn]
 * on a wrap-content box, so short messages stay short.
 */
private const val BUBBLE_MAX_WIDTH_FRACTION = 0.86f

/**
 * How much of a tool step's detail the row shows before eliding.
 *
 * Short enough that the row stays a row, long enough that an ordinary `ls` or a one-line result is
 * complete without opening the dialog. Only applied to steps that have full text behind them; a step
 * with nothing more to show keeps its whole detail, since truncating it would promise a dialog.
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
    /**
     * Writes the transcript out. A no-op default so the panel still composes in tests and in any caller
     * that has no exporter wired — the header simply does not offer the action then.
     */
    onExport: () -> Unit = {},
    onToggleSteps: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    openedAtMs: Long = 0L,
    palette: TermuxUiColorScheme.Scheme? = null,
    theme: Theme? = null,
    /**
     * The transcript's scroll state. Exposed so tests can read where the list actually scrolled to.
     *
     * A screenshot cannot answer that — the pixels of a pinned-at-top list and a following list look
     * the same in a single frame — and the previous round of scroll tests passed while the panel was
     * visibly broken on a device precisely because they never looked at this value.
     */
    listState: LazyListState = rememberLazyListState(),
) {
    TermuxTheme(palette = palette, theme = theme) {

        // Whether the transcript should keep the newest text in view. See [FollowTailState].
        //
        // One object holds the decision; the composable only feeds it two kinds of input. Keeping the
        // transitions in a tested class is what stops the several competing effects this used to have
        // from drifting apart.
        val followState = remember { mutableStateOf(FollowTailState()) }

        LaunchedEffect(listState) {
            // Feed the follow rule from the drag stream only. Touches are the one input that means
            // "the user took over", and they are distinguishable from our own scrolls: `scrollToItem`
            // never emits a DragInteraction.
            listState.interactionSource.interactions.collect { interaction ->
                if (interaction is DragInteraction.Start) {
                    followState.value = followState.value.onDragStart()
                }
            }
        }

        LaunchedEffect(listState) {
            // Suspended or not, the rule needs to know when the viewport is back at the live edge so it
            // can re-arm following after the user scrolls down again.
            //
            // Reads `firstVisibleItemIndex` and `firstVisibleItemScrollOffset` rather than
            // `layoutInfo`. Both are observable state and both are updated by the scroll machinery, so
            // this flow actually re-emits; `layoutInfo` is not snapshot state and a flow built on it
            // silently never fires — the mistake that made an earlier version of this fix do nothing at
            // all.
            //
            // The test is exact — index 0 at offset 0 — because the list is laid out bottom-up (see the
            // LazyColumn below). "The live edge" is then one well-defined position rather than a
            // tolerance around one, so there is no slack to tune and no pixel arithmetic to get wrong.
            snapshotFlow {
                listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
            }.collect { atTail ->
                followState.value = followState.value.onPositionChanged(atTail)
            }
        }
        // Saveable so a rotation or activity recreation does not discard a half-typed question.
        var input by rememberSaveable { mutableStateOf("") }
        // Clearing the transcript throws away the whole conversation, so it asks first. Confirmation is
        // kept as local UI state: it has no bearing on the session, and the session's own state is
        // already busy enough expressing what the model is doing.
        var confirmReset by remember { mutableStateOf(false) }
        val dismissThreshold = with(LocalDensity.current) { DISMISS_SWIPE_THRESHOLD.toPx() }
        val touchSlopPx = LocalViewConfiguration.current.touchSlop
        var dismissDrag by remember { mutableFloatStateOf(0f) }
        var dismissDragY by remember { mutableFloatStateOf(0f) }
        // The panel opens under a finger that is still moving, so the dismiss gesture starts disarmed and
        // is enabled once the opening gesture is over. Keyed on the show time rather than on first
        // composition, because hiding the panel keeps the Compose tree alive and the second opening needs
        // the same pause as the first. See [DISMISS_ARM_DELAY_MS].
        var dismissArmed by remember { mutableStateOf(false) }
        LaunchedEffect(openedAtMs) {
            // Reset first: the state survives a hide/show because the Compose tree does, so without this
            // the pause would only ever apply to the first opening.
            dismissArmed = false
            kotlinx.coroutines.delay(DISMISS_ARM_DELAY_MS)
            dismissArmed = true
        }

        // The transcript, newest first, to match the reversed LazyColumn below.
        //
        // `asReversed` rather than `reversed()`: it is a view over the same list, so it allocates
        // nothing per recomposition — which matters here, because during streaming this runs once per
        // token.
        val reversedMessages = remember(state.messages) { state.messages.asReversed() }

        // The one effect that keeps the newest text on screen.
        //
        // It decides only *when* to jump, never *how far*. That separation is the whole refactor: the
        // list is laid out bottom-up (see the LazyColumn below), so the live edge is one exact
        // position — index 0, offset 0 — and growth, a shrinking viewport and an expanded tool section
        // all leave that position pointing at the same pixels. There is no overflow to compute, no
        // tolerance to tune, and no second effect to keep in step.
        //
        // Long-lived on purpose. An earlier version keyed this effect on the message text length, so
        // every streamed token cancelled it and started another; a `scrollBy` interrupted halfway left
        // the list between two positions and the next token corrected it again. That is what the
        // reported flicker was. This one is launched once and observes instead.
        //
        // `rememberUpdatedState` is required, not stylistic: the effect is launched once, so it would
        // otherwise close over the `state` it was created with and never see a single delta.
        val currentState by rememberUpdatedState(state)
        LaunchedEffect(listState) {
            snapshotFlow {
                // Only observable reads here. `listState.layoutInfo` would be a trap: it is not
                // snapshot state, so a flow that reads it never wakes up.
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
                // Already watching the live edge: touching the scroll position here would request a
                // remeasure for every token and reintroduce the jitter this fixed. Growth at the tail
                // is followed for free by the bottom-up layout.
                if (isAtLiveEdge(listState)) return@collect
                listState.scrollToItem(0)
            }
        }

        // A newly sent message is brought into view: it is the user's own action, and its reply is
        // about to stream into the bubble the user is now watching. This is also the one thing that
        // re-arms following while the user is reading history — see [FollowTailState.onNewMessage].
        LaunchedEffect(state.messages.size) {
            if (state.messages.isNotEmpty()) {
                followState.value = followState.value.onNewMessage()
                listState.scrollToItem(0)
            }
        }

        Surface(
            modifier = modifier.fillMaxSize(),
            // A slight rounding and elevation make the panel read as a sheet sliding over the terminal
            // rather than as a second window fighting it for the screen.
            shape = RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp),
            shadowElevation = 8.dp,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.fillMaxSize()) {
                // Everything above the input dismisses the panel on a rightward swipe. The input bar and
                // the confirmation bar are left out so that moving the cursor in the text field, or
                // tapping Allow, can never be mistaken for the dismiss gesture.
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
                        terminalState = terminalState,
                        onReset = { confirmReset = true },
                        onStop = onStop,
                        onClose = onClose,
                        onExport = onExport,
                        compact = compact,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        // The top inset is the shared gap under the header rule, so the transcript
                        // begins at the same distance from the title as the session list's rows do.
                        contentPadding = PaddingValues(
                            start = 10.dp,
                            end = 10.dp,
                            top = PanelChrome.BODY_PADDING_DP.dp,
                            bottom = 10.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        // Laid out bottom-up, newest first, and this is the load-bearing decision in
                        // this panel.
                        //
                        // A normal top-down transcript has one anchor — the first visible item — and
                        // every event in this panel breaks it. When the last message grows, when the
                        // composer takes a second line, when the keyboard opens, when a tool section
                        // expands, the viewport gets shorter and Compose keeps that same top item
                        // pinned, so the newest text slides under the fold: the reported "it scrolls
                        // upward on its own" on all four occasions.
                        //
                        // Bottom-up inverts it. Index 0 is the newest message and sits at the live
                        // edge, so growth extends *away* from the anchor and the tail cannot leave the
                        // viewport. Nothing has to be scrolled to keep it there, which matters: the
                        // previous fixes all tried to correct the scroll position after the layout had
                        // already moved, and every token fought them.
                        //
                        // It also makes "am I at the live edge" exact — index 0 at offset 0 — instead
                        // of a tolerance in pixels that has to be guessed.
                        reverseLayout = true,
                    ) {
                        itemsIndexed(reversedMessages, key = { _, m -> m.id }) { index, message ->
                            MessageBubble(
                                message = message,
                                compact = compact,
                                // Index 0 is the newest message, because the list is reversed: it is
                                // the one a running turn is appending to. Telling the bubble makes it
                                // hold its width and render plainly while text arrives, instead of
                                // re-measuring and re-parsing on every token.
                                isStreaming = state.isRunning && index == 0,
                                onToggleSteps = onToggleSteps,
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
 *
 * Rendered as a Compose dialog rather than an AlertDialog so it inherits the panel's palette: the panel
 * can follow the app theme independently of the system, and a platform dialog on top of it would be the
 * one element that does not match.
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
 *
 * The pointer is only claimed once the drag has moved horizontally past the touch slop, so taps and
 * vertical scrolling inside the panel still reach the children underneath. Claiming is also refused when
 * the drag is going down as much as it is going right: that is a scroll, and taking it would freeze the
 * transcript under the reader's finger.
 *
 * Written against the pointer API rather than `detectHorizontalDragGestures` because the vertical travel
 * has to be seen to tell the two apart, and the horizontal-only helper discards it.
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
                    // Only a claimed drag consumes the release; consuming every tap would swallow the
                    // header buttons and the transcript's own clicks.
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
                        // Vertical or diagonal: leave it to the list and wait for the next gesture.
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
    terminalState: TerminalState,
    onReset: () -> Unit,
    onStop: () -> Unit,
    onClose: () -> Unit,
    onExport: () -> Unit,
    compact: Boolean,
) {
    // One line, exactly like the session list's header: "Assistant · idle" against "Sessions · 4".
    //
    // This was two lines — a title with the terminal state underneath. Both headers are 56dp and both
    // sheets can be on screen at once, so a two-line title block centred in that band put this title
    // ~9dp above the session list's. Matching the font sizes was not enough; the baselines still did
    // not line up, and that is what "the two sides are not symmetrical" looked like. The state is
    // genuinely useful, so it is folded into the same line rather than dropped.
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
        Row(
            modifier = Modifier.weight(1f),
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
                modifier = Modifier.weight(1f, fill = false),
            )
            // The state, in the muted role at the same size, so it reads as one line with a quiet
            // suffix rather than as a heading with a caption.
            Text(
                text = headerState(state, terminalState),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = PanelChrome.TITLE_SIZE_SP.sp,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (state.isRunning) {
            // A static dot, not `CircularProgressIndicator`.
            //
            // The spinner is an infinite animation: it requests a new frame for as long as it is
            // composed. That is fine on a device, but it makes the panel impossible to render in a test —
            // draining the looper never finishes, because the queue is never empty. Diagnosing that cost
            // far more than the spinner is worth, and the information it carries here is just "a turn is
            // running", which the muted "· running 3/12" in the title already states.
            //
            // A pulsing dot was considered and rejected for the same reason: it is still an animation.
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
            // Export sits to the left of Clear, so the destructive action stays furthest from the thumb
            // and nearest the close button — the same ordering the two already had relative to each
            // other. Same HeaderIconButton, so it is indistinguishable in size, tint and hit area.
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

/**
 * The palette role every header icon in this panel is drawn in.
 *
 * `onSurfaceMuted`, the same role the session list's close button is tinted with. Without it the icons
 * inherited `LocalContentColor` — which resolves to `onSurface`, a full-strength text colour — so the
 * assistant's X was `#E6E8EA` beside the session list's `#7A8087`. Two identical glyphs, at the same
 * size, in two different colours, which is exactly what was reported.
 */
@Composable
private fun headerIconTint(): Color = Color(LocalTermuxPalette.current.onSurfaceMuted)

/** The muted suffix on the header line: `· idle`, or ` · running 3/12` while a turn is in flight. */
private fun headerState(state: SessionState, terminalState: TerminalState): String = buildString {
    append(" · ")
    append(describeTerminalState(terminalState))
    if (state.isRunning) {
        append(" ${state.round}/${state.maxRounds}")
    }
}

/**
 * A compact, consistently sized icon button for the panel header.
 *
 * 32dp with an 18dp glyph, matching the session list's close button. The two headers are compared
 * directly by the user when both panels are open, and a 30dp/17dp button beside a 32dp/18dp one reads
 * as a mistake rather than as two deliberate sizes.
 */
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
    compact: Boolean,
    /**
     * True while a turn is still appending to this message.
     *
     * Streaming changes two things. The bubble holds a stable width instead of wrapping to its content,
     * because a bubble that grows one measurement at a time visibly twitches as each token arrives. And
     * the body is rendered as plain text instead of being re-parsed as Markdown, because Markwon re-lays
     * out a whole TextView on every delta and the parse cost grows with the reply.
     */
    isStreaming: Boolean = false,
    onToggleSteps: (String) -> Unit,
) {
    val isUser = message.role == ChatMsg.ROLE_USER
    val alignment = if (isUser) Alignment.End else Alignment.Start
    // Both sides get a filled bubble. The user's is the accent colour so it is unmistakable at a
    // glance which half of the conversation it belongs to; the assistant's is a quiet tint of the
    // surface, because a long reply in the accent colour would be a block of shouting.
    val background = if (isUser) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val textColor = if (isUser) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = alignment) {
        if (message.reasoningChars > 0) {
            ReasoningSection(
                chars = message.reasoningChars,
                elapsedMs = message.reasoningMs,
                compact = compact,
            )
        }
        if (message.steps.isNotEmpty()) {
            StepsSection(
                message = message,
                compact = compact,
                onToggle = { onToggleSteps(message.id) },
            )
        }
        if (message.text.isNotBlank()) {
            // The cap has to be resolved from the panel's own width, which is only known during
            // layout: a bubble of a fixed fraction of an unknown width cannot be expressed.
            BoxWithConstraints(
                Modifier.fillMaxWidth(),
                // The alignment has to be repeated here, and this is what was wrong before: this box
                // fills the width, so the column's horizontalAlignment only positions the box itself,
                // not the bubble inside it. Without a content alignment the bubble fell to the start
                // of a full-width box, and every message — the user's included — sat on the left.
                contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                val maxBubbleWidth = maxWidth * BUBBLE_MAX_WIDTH_FRACTION
                Box(
                    modifier = Modifier
                        // Sized by its content, capped so it never reaches the far edge.
                        // `wrapContentWidth` is what makes a two-word message a two-word bubble; a
                        // fixed fraction gave every message the same slab regardless of length, which
                        // is why short replies looked padded and long ones looked identical.
                        //
                        // Not while streaming, though: the bubble is then re-measured on every token, so
                        // its right edge creeps outwards in steps and its text re-wraps as the width
                        // changes. Holding the cap's width for the duration makes growth vertical only,
                        // which is stable to look at. The final measurement snaps back to `wrapContent`
                        // once the turn ends.
                        .then(
                            if (isStreaming) {
                                Modifier.width(maxBubbleWidth)
                            } else {
                                Modifier.wrapContentWidth().widthIn(max = maxBubbleWidth)
                            },
                        )
                        .background(background, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    if (isUser) {
                        // User input is shown verbatim; rendering it as Markdown would mangle commands.
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = textColor,
                        )
                    } else if (isStreaming) {
                        // Plain text while it streams. Re-parsing Markdown per token re-lays-out the whole
                        // TextView each time, and half-typed fences make the block structure change under
                        // the reader. Once the turn ends this becomes `AssistantMarkdown`, which is where
                        // code blocks and their copy buttons appear.
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = textColor,
                        )
                    } else {
                        AssistantMarkdown(message.text)
                    }
                }
            }
        }
    }
}

/**
 * Renders an assistant reply, giving fenced code blocks their own chrome.
 *
 * Markwon renders a fence as a tinted strip of monospace text. That is legible but offers nothing: no
 * indication of which language it is, no separation from the prose around it, and — the part that was
 * asked for — no way to lift the command out. Commands are what a terminal assistant mostly produces, so
 * copying one is the common case, and a long-press selection on a scrolling bubble is a poor way to do it.
 *
 * Prose still goes through [MarkdownText]; only fences are lifted out. Splitting first also means the
 * code block is laid out by Compose, so it can have rounded corners and a header, which the Markwon
 * renderer cannot express inside a single TextView.
 *
 * **Not full-width.** The column wraps its content so the surrounding bubble can size itself to the
 * reply; `fillMaxWidth` here propagated outwards and forced every reply into a full-width slab, which
 * silently undid the bubble's `wrapContentWidth`. A `CodeBlock` and an `AndroidView` both measure
 * greedily on their own, so the outer bound is still the bubble's cap — this only stops Markdown from
 * *demanding* the maximum.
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
 *
 * The header exists so the block reads as code rather than as a quotation, and so the copy button has a
 * place to live that does not cover the text. The button confirms itself briefly: a copy with no feedback
 * is indistinguishable from a copy that failed, and this one is a single tap away from being wasted.
 */
@Composable
private fun CodeBlock(language: String, code: String) {
    val context = LocalContext.current
    // Reset when the block's content changes, so the confirmation belongs to the tap that caused it.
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
        // Horizontally scrollable as well as wrapping: a long shell line must not be re-flowed into
        // something that no longer matches what the user would paste.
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
 * The collapsible list of tool steps for one message.
 *
 * Collapsed by default and reduced to a single summary line. Tool steps are diagnostic detail, and a
 * dozen expanded command lines would bury the reply the user actually asked for.
 *
 * The summary is a tinted chip rather than a line of text: it has to read as one tappable object. The
 * expanded rows then sit on a quieter surface with a coloured status dot, so the shape of the
 * transcript (reply, then detail) stays clear.
 *
 * **The summary row never turns red.** It used to, and that was wrong: one failed step among six drew
 * the whole block as an error banner in a colour reserved for problems with the reply as a whole. A
 * failed `edit` is an ordinary thing to see — the model tried, the tool refused, the turn carried on —
 * and the failure is already stated twice: in the "1 failed" count on this row, and in red on the step
 * that actually failed. Repeating it as an alarmed full-width block made a normal event look like the
 * turn had gone wrong.
 */
@Composable
private fun StepsSection(
    message: TurnMessage,
    compact: Boolean,
    onToggle: () -> Unit,
) {
    // Which step's full text is open, if any. Local to this message: two expanded steps in two replies
    // must be able to open independently, and a single panel-wide value would make the second open
    // close the first.
    var detailStep by remember(message.id) { mutableStateOf<TurnStep?>(null) }
    val context = LocalContext.current

    detailStep?.let { step ->
        ToolDetailDialog(step = step, onDismiss = { detailStep = null })
    }

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(7.dp))
                // Always the quiet surface, whatever the steps did. See the note above.
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                .clickable(onClick = onToggle)
                .padding(horizontal = 7.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (message.stepsExpanded) {
                    Icons.Filled.ExpandLess
                } else {
                    Icons.Filled.ExpandMore
                },
                contentDescription = if (message.stepsExpanded) {
                    "Hide tool steps"
                } else {
                    "Show tool steps"
                },
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                // The localized overload: this row is user-visible text, and the plain
                // `stepsSummary` property is only the English default used by plain-JVM tests.
                text = message.stepsSummary(context),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!message.stepsExpanded && !compact) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = message.steps.lastOrNull()?.label.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    // outline is a divider colour, not a text colour: it disappears on the panel
                    // surface. Muted-on-surface keeps the row legible while staying secondary.
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (message.stepsExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                message.steps.forEach { step ->
                    ToolStepRow(
                        step = step,
                        compact = compact,
                        onShowFull = { detailStep = step },
                    )
                }
            }
        }
    }
}

/**
 * One collapsed line saying the model thought before answering, and for how long.
 *
 * Deliberately not expandable and deliberately not the text. The user's report was that the thinking
 * appears in the message bubble and makes it jitter: a chain of thought is hundreds of words streamed a
 * token at a time, so the bubble re-measures and re-wraps on every delta. A side panel is also the wrong
 * place to read it — the reply is what the panel is for.
 *
 * The elapsed time is shown because "thought for a moment" alone cannot tell a two-second deliberation
 * from a forty-second one, and the second is worth knowing when a turn feels slow. The character count
 * follows it for the same reason, one step less precise: it is enough to tell that the setting is on and
 * doing something without putting the thought itself on screen.
 */
@Composable
private fun ReasoningSection(chars: Int, elapsedMs: Long, compact: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(7.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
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
            text = stringResource(R.string.assistant_reasoning_section),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            // Always shown, even compact: the duration is the part that explains a slow turn, and it is
            // three characters of text.
            text = if (compact) {
                formatDuration(elapsedMs)
            } else {
                "${formatDuration(elapsedMs)} · $chars"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Formats a duration the way a person reads one at a glance.
 *
 * Sub-second durations are reported as `<1s` rather than `0s`: a model that thought for 200ms did think,
 * and rounding it to zero would make the row look broken.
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

@Composable
private fun ToolStepRow(step: TurnStep, compact: Boolean, onShowFull: () -> Unit) {
    // The dot is the only status indicator on this row, so the three states have to be three visibly
    // different colours.
    //
    // They were not: the running state used `secondary`, and this app's theme maps `secondary` to the
    // *same* value as `primary` (`secondary = primary` in TermuxTheme). A step still in flight and a
    // step that had finished therefore drew an identical dot, and the row gave no indication of which
    // was which until it was over. Muted grey for in-flight reads clearly against both the accent and
    // the error colour, and matches how the rest of the panel shows "not yet resolved".
    val dot = when {
        step.isError -> MaterialTheme.colorScheme.error
        step.finished -> MaterialTheme.colorScheme.primary
        else -> Color(LocalTermuxPalette.current.onSurfaceMuted)
    }
    // Only a step with more behind it is tappable, so the affordance never promises a dialog that would
    // just repeat the row.
    val tappable = step.hasMore

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
            .then(if (tappable) Modifier.clickable(onClick = onShowFull) else Modifier)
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
                    // to discover that there is more — which is exactly what was reported.
                    text = if (tappable && step.detail.length > TRUNCATED_DETAIL_CHARS) {
                        step.detail.take(TRUNCATED_DETAIL_CHARS) + "…"
                    } else {
                        step.detail.take(if (compact) 80 else 220)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    // Same reason as the collapsed label: outline has almost no contrast against the
                    // panel surface, so detail lines were being drawn but not read.
                    color = if (step.isError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                    },
                    fontFamily = FontFamily.Monospace,
                    maxLines = if (compact) 2 else 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // No per-step status glyph at the end of the row.
        //
        // The leading dot already carries the status, in colour, and it is the first thing the eye
        // lands on: primary when finished, muted while running, error when the tool refused. A ✕ or
        // ✓ trailing every row said the same thing a second time and pushed the row's real content —
        // the label and the result — leftwards. The one thing kept from that attempt was giving a
        // failure the same *shape* of signal as a success rather than only a different colour, which
        // the dot does by being filled in every state.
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
 *
 * The row has to stay two lines, but that truncation used to be the only copy of the value: a long
 * command or a multi-line result could not be read anywhere in the panel, which is what the request to
 * "see the complete content and result" was about.
 *
 * A dialog rather than an inline expansion because these can be hundreds of lines, and expanding one
 * inside a side panel would push the reply it belongs to out of view — the opposite of helpful when the
 * point is to compare a command with what it did.
 */
@Composable
private fun ToolDetailDialog(step: TurnStep, onDismiss: () -> Unit) {
    val context = LocalContext.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            // Near-full width so long lines and column-aligned output stay readable; a narrower dialog
            // turned `ps` output and diffs into an unreadable wrap.
            modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
        ) {
            Column(Modifier.padding(14.dp)) {
                Text(
                    text = step.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = FontFamily.Monospace,
                    color = if (step.isError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                // Scrollable: a file edit's arguments can be longer than the screen.
                Box(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                ) {
                    // SelectionContainer is what actually makes the text selectable. Without it a
                    // Compose Text is inert no matter what the surrounding layout looks like — the
                    // comment on this block claimed the text was selectable and it was not, which is why
                    // the request was to "support selecting and copying".
                    SelectionContainer {
                        Text(
                            text = step.fullText,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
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
                            copyToClipboard(context, step.fullText)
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
 *
 * **Not an error banner.** This used to sit on `MaterialTheme.colorScheme.errorContainer`, which read as
 * a full-width alarm — a block of saturated red behind a label, a command and two buttons. Two things
 * were wrong with that. The colour was never part of this app's palette: `TermuxUiColorScheme` has no
 * `errorContainer` role, so the role fell through to Material's default `#93000A`, which has no
 * relationship to the muted `#D99A9A` every other error in the app is drawn in. And a pending approval
 * is not an error — it is a normal step in a turn, waiting for the user. Shouting at it made the panel
 * feel broken at the moment the user most needs to read what they are approving.
 *
 * The band now uses the panel's own surface and the accent comes from the palette's `error` role, spent
 * on the icon alone. The icon is the thing that wants attention, so it carries it at full strength while
 * everything else stays in the ordinary text roles — vivid where it matters, calm everywhere else.
 */
@Composable
private fun ConfirmationBar(summary: String, onConfirm: (Boolean) -> Unit) {
    // The icon and label share one accent: the palette's error hue, saturated up.
    //
    // Not the plain `error` role. That one is deliberately desaturated — it is drawn as body text for
    // failed tool results, where a vivid red would be hard to read a whole sentence of. Here it is a
    // single glyph and two words that have to catch the eye before the user taps Allow, so the hue is
    // kept and only the saturation is raised. `saturate` holds the lightness, so the contrast against
    // the band is unchanged and the colour is recognisably the same one the rest of the app uses.
    val accent = Color(TerminalPalette.saturate(LocalTermuxPalette.current.error, 0.75f))
    // A tinted band rather than a flat surface: it has to be visible as a separate region between the
    // transcript and the composer without becoming a second visual weight.
    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.fillMaxWidth().padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.GppMaybe,
                    contentDescription = null,
                    // Full strength and saturated, unlike every other icon in the panel at 0.7–0.8
                    // alpha: this is the one glyph that has to be noticed before the user taps Allow.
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
                // The command itself in ordinary text, not red: what needs reviewing is the command,
                // and a full sentence of alert colour is harder to read than it is alarming.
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
                    // Allow is the affirmative action, so it carries the accent; Deny stays neutral
                    // rather than being drawn as the destructive one, which it is not — declining just
                    // stops the command.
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
    // Measured rather than assumed: the field grows with the text, and the send button has to follow it.
    var fieldHeight by remember { mutableIntStateOf(0) }
    val centered = ComposerLayout.sendButtonCentered(fieldHeight, density)

    val fill = Color(ComposerTint.fill(palette))
    val stroke = Color(ComposerTint.stroke(palette))
    val focusStroke = Color(ComposerTint.focusStroke(palette))
    val textColor = Color(ComposerTint.text(palette))
    val hintColor = Color(ComposerTint.hint(palette))
    val canSend = enabled && value.isNotBlank()

    // The border brightens to the accent while the field has focus. This was present before the field
    // became a BasicTextField and was dropped in that rewrite; it is the only cue that typing will go
    // into this field rather than the terminal behind it, so it is not decorative.
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(ComposerSpec.OUTER_PADDING_DP.dp),
        // Centred against a single line, bottom-aligned once the field wraps: a centred button next to a
        // four-line field ends up floating halfway up the text, which is harder to hit than it looks.
        verticalAlignment = if (centered) Alignment.CenterVertically else Alignment.Bottom,
    ) {
        // A BasicTextField in a decorated box rather than an OutlinedTextField. Material's outlined
        // field has a 56dp minimum height baked into its decoration box, and the terminal's composer
        // is 40dp, so the two could not be made to match as long as one of them was Material's. Drawing
        // the field here also means the border and fill come from the same ComposerTint functions that
        // paint the terminal's composer, instead of from two independently typed colour literals.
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
                            // Same accent strength as the session panel's "New session" outline, so
                            // "focused" and "actionable" are expressed at one strength rather than two.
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
 *
 * The disabled state is a separate pair of colours rather than the accent at reduced alpha: the
 * assistant's button is disabled whenever the field is empty, which is most of the time, and a faint
 * accent still reads as a live control. The terminal's composer uses the same two states, so the two
 * buttons look identical whatever the field contains.
 *
 * Drawn as a bare box rather than with `FilledIconButton`: Material's button paints its own container
 * in its own disabled colour, which would override the palette here and dim the glyph a second time.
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
    // Resolved above the Box because the semantics lambda is not a composable scope.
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

/** Compact, human-readable rendering of a terminal state. */
fun describeTerminalState(state: TerminalState): String = when (state) {
    TerminalState.NoSession -> "no session"
    is TerminalState.Dead -> "exited" + (state.exitStatus?.let { " ($it)" } ?: "")
    is TerminalState.Busy -> "running"
    is TerminalState.Idle -> "idle"
}

/**
 * Whether the transcript is showing its live edge — the newest message.
 *
 * Exact, with no tolerance, and that is only possible because the list is laid out bottom-up. Index 0
 * is the newest message, so "at the live edge" means it starts exactly at the anchor with nothing
 * scrolled past it. A top-down list would need a tolerance here, and a tolerance is where the previous
 * version went wrong: eight pixels of slack meant a small upward nudge still counted as "at the tail",
 * following did not disengage, and the next token dragged the transcript back down.
 *
 * An empty list counts as at the live edge: there is nothing to follow yet.
 */
internal fun isAtLiveEdge(state: LazyListState): Boolean =
    state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0

/**
 * The inputs the transcript's follow rule reacts to.
 *
 * A single value rather than several reads inside one `snapshotFlow` block, so the flow's `distinct`
 * behaviour is well defined: `scrollToItem` must not run once per token, only when one of these
 * actually changes.
 */
internal data class FollowSignal(
    /** Whether following is currently armed; see [FollowTailState]. */
    val following: Boolean,
    /** How many messages there are, so the first one arriving can trigger a jump. */
    val messageCount: Int,
    /** Length of the last message's text, which is what streaming changes. */
    val lastMessageTextLength: Int,
    /**
     * Shape of the tool steps across all messages — count and expanded flag per message.
     *
     * Expanding a section changes the transcript's height without changing any text, and the user
     * reported that toggling one scrolled the panel.
     */
    val stepsSignature: String,
)

/**
 * Decides whether the transcript should keep chasing the newest text.
 *
 * Extracted from [AiPanel] so the transitions can be tested as plain logic. The rule is: follow the
 * tail until the user drags the list away, stay put while they read, resume once they return to the
 * bottom, and always jump for a message the user just sent.
 *
 * The subtle part is [draggedAwayFromTail]. A naive "resume when at the bottom" re-arms following on
 * the very next position callback after a small nudge, so the next token immediately drags the
 * transcript back and scrolling away by a few pixels becomes impossible. Requiring the user to have
 * actually left the bottom first is what makes the gesture usable.
 */
internal class FollowTailState {

    /** True while new text should scroll itself into view. */
    var following: Boolean = true
        private set

    /** True once a drag has carried the viewport off the live edge. */
    private var draggedAwayFromTail: Boolean = false

    /**
     * Records the start of a real touch drag; our own scrolls never call this.
     *
     * Returns self so the composable can assign it back to the `mutableStateOf` holder, which is what
     * makes `following` observable without keeping a parallel boolean beside it.
     */
    fun onDragStart(): FollowTailState = apply {
        following = false
        draggedAwayFromTail = false
    }

    /**
     * Records that the scroll position changed.
     *
     * @param atTail whether [isAtLiveEdge] reports true for the new position.
     */
    fun onPositionChanged(atTail: Boolean): FollowTailState = apply {
        if (atTail) {
            // Only a user who left and came back asks to follow again.
            if (draggedAwayFromTail) following = true
        } else if (!following) {
            draggedAwayFromTail = true
        }
    }

    /** The user sent a message: bring it into view and follow its reply. */
    fun onNewMessage(): FollowTailState = apply {
        following = true
        draggedAwayFromTail = false
    }
}

