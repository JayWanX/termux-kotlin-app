package com.termux.app.ai

import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.termux.shared.terminal.TerminalState
import com.termux.shared.theme.TermuxUiColorScheme
import org.robolectric.Robolectric

/**
 * Shared scaffolding for the tests that read the panel's real scroll position.
 *
 * ## Why each test needs its own class
 *
 * Robolectric only renders a Compose tree once per JVM. A second `ComposeView` mounted in the same
 * test class measures at zero and reports `totalItemsCount == 0`, so a second scroll test in the same
 * class silently asserts nothing. That was established by mounting three panels in one class and
 * printing the item count: `60, 0, 0`. Each test that needs a real list therefore lives in its own
 * class, instantiating this harness once.
 *
 * ## Why the transcript is many short user messages
 *
 * An assistant reply is rendered through an `AndroidView`-hosted `TextView`, which Robolectric measures
 * at zero height. A single long reply therefore produces an empty list. User bubbles are plain Compose
 * `Text` and measure correctly, so they are what makes the transcript actually overflow. The scroll
 * machinery under test is identical for either kind of content.
 */
internal class PanelScrollHarness(
    panelWidth: Int = 360,
    initialHeight: Int = 420,
) {
    var state by mutableStateOf(SessionState())
    var listState: LazyListState? = null

    private val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
    private val height = initialHeight
    private val width = panelWidth

    val view: ComposeView = ComposeView(activity).apply {
        layoutParams = FrameLayout.LayoutParams(panelWidth, initialHeight)
        setViewTreeLifecycleOwner(activity)
        setViewTreeSavedStateRegistryOwner(activity)
        setViewTreeViewModelStoreOwner(activity)
        setContent {
            val injected = rememberLazyListState()
            listState = injected
            AiPanel(
                state = state,
                terminalState = TerminalState.Idle(silenceMs = 1000L),
                onSend = {},
                onStop = {},
                onConfirm = {},
                onReset = {},
                onClose = {},
                compact = true,
                palette = TermuxUiColorScheme.DARK,
                listState = injected,
            )
        }
    }

    init {
        val host = FrameLayout(activity)
        activity.setContentView(host)
        host.addView(view)
        layout()
    }

    /** Lays the panel out at [h] pixels tall and runs one main-looper pass. */
    fun layout(h: Int = height) {
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, h)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
    }

    /** A transcript of [count] short messages, tall enough to overflow the panel. */
    fun streamingMessages(count: Int = 60, running: Boolean = true): SessionState = SessionState(
        messages = (0 until count).map { i ->
            TurnMessage(
                id = "m$i",
                role = ChatMsg.ROLE_USER,
                text = "第 $i 条消息：这是一段用于撑高列表的文本内容，需要足够长以便换行。",
            )
        },
        isRunning = running,
    )

    /**
     * Applies [next] and lets the composition settle.
     *
     * Several passes, because recomposition, layout and the follow effect are separate here: Robolectric
     * does not run the choreographer, so each has to be driven by hand.
     */
    fun apply(next: SessionState, passes: Int = 4) {
        state = next
        repeat(passes) { layout() }
    }

    /** Applies [next] and lays out at a new height, for viewport-resize tests. */
    fun applyAtHeight(next: SessionState, h: Int, passes: Int = 4) {
        state = next
        repeat(passes) { layout(h) }
    }

    fun requireListState(): LazyListState =
        listState ?: throw AssertionError("The panel never created a LazyListState")

    /**
     * Asserts the transcript is packed against the bottom of the list, i.e. it is laid out bottom-up.
     *
     * This is the only observable that distinguishes the two layouts, and it was found by measuring
     * rather than by assuming: with the same three short messages in a 420px panel, a bottom-up list
     * placed them at offsets 94/156/218 and a top-down one at 0/62/124. Both report
     * `firstVisibleItemIndex == 0` at the live edge, so index and offset alone cannot tell them apart —
     * which is why this checks where the content actually sits.
     *
     * A short transcript is required: a full one leaves no slack, and both layouts then fill the
     * viewport identically.
     */
    fun assertPackedToBottom() {
        val info = requireListState().layoutInfo
        val first = info.visibleItemsInfo.firstOrNull()
            ?: throw AssertionError("Nothing was laid out")
        if (first.offset <= info.beforeContentPadding) {
            throw AssertionError(
                "The transcript must be laid out bottom-up (newest at the bottom of the viewport); " +
                    "the first item sits at offset=${first.offset} with " +
                    "beforeContentPadding=${info.beforeContentPadding}, which is a top-packed list",
            )
        }
    }

    /** Fails loudly when the transcript is not tall enough for the assertion to mean anything. */
    fun assertOverflows() {
        val ls = requireListState()
        val info = ls.layoutInfo
        if (info.totalItemsCount <= info.visibleItemsInfo.size) {
            throw AssertionError(
                "The transcript must overflow the panel for this assertion to mean anything; " +
                    "totalItems=${info.totalItemsCount} visible=${info.visibleItemsInfo.size}",
            )
        }
    }
}
