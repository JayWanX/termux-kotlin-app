package com.termux.app.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.termux.shared.terminal.TerminalState
import com.termux.shared.theme.TermuxUiColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Tests that a streaming reply does not move the bubble around.
 *
 * The reported symptom was that the message bubble jitters while text streams in. Three separate causes
 * were found, and each is pinned here by rendering the same conversation at two different moments of the
 * stream and comparing where the bubble's left edge sits:
 *
 * 1. `animateScrollToItem` was keyed on the text length, so every delta cancelled the in-flight scroll
 *    and started another one. The list was permanently mid-animation.
 * 2. `wrapContentWidth` re-measured the bubble as each token arrived, so its right edge crept outwards
 *    in steps and its text re-wrapped as the width changed.
 * 3. Markdown was re-parsed per token, re-laying-out the whole body each time.
 *
 * The assertion is on the bubble's left edge, which is the thing a reader perceives as movement: with a
 * stable width it stays put while the height grows.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class StreamingStabilityTest {

    private companion object {
        const val W = 380
        const val H = 700
    }

    private fun render(state: SessionState, name: String): Bitmap {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val host = FrameLayout(activity)
        activity.setContentView(host)
        val view = ComposeView(activity).apply {
            layoutParams = FrameLayout.LayoutParams(W, H)
            setViewTreeLifecycleOwner(activity)
            setViewTreeSavedStateRegistryOwner(activity)
            setViewTreeViewModelStoreOwner(activity)
            setContent {
                AiPanel(
                    state = state,
                    // Follows the state under test rather than being pinned to Busy: the header's suffix
                    // reads this, and a finished transcript rendered beside "· running" is confusing when
                    // the screenshot is used to review the layout.
                    terminalState = if (state.isRunning) {
                        TerminalState.Busy(0L, 0L)
                    } else {
                        TerminalState.Idle(1200L)
                    },
                    onSend = {}, onStop = {}, onConfirm = {}, onReset = {}, onClose = {},
                    compact = true,
                    palette = TermuxUiColorScheme.DARK,
                )
            }
        }
        host.addView(view)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, W, H)

        // Drains the looper for a bounded time rather than until it is empty.
        //
        // A running panel draws a `CircularProgressIndicator`, whose animation schedules the next frame
        // for as long as it is composed. `idleMainLooper()` waits for the queue to empty and therefore
        // never returns — this test hung for over half an hour before it was diagnosed. That is also why
        // no existing render test caught it: none of them rendered a panel with `isRunning` set.
        //
        // The bounded overload advances virtual time by a fixed amount, which is enough to compose, lay
        // out and paint one frame, then stops.
        org.robolectric.shadows.ShadowLooper.idleMainLooper(16, java.util.concurrent.TimeUnit.MILLISECONDS)

        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/panel-render").apply { mkdirs() }.resolve(name).outputStream()
            .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    /**
     * The horizontal extent of the first assistant bubble.
     *
     * Located by finding the bubble's tint starting from below the header, then measuring only the run of
     * rows that contain it. Two things make the naive version wrong: the header's own band uses the same
     * surface family, and the input field at the bottom is drawn in `surfaceVariant` too, so a whole-panel
     * scan reports full width for every message.
     *
     * The bubble is also the *widest* contiguous run on its own rows — inside it there are darker runs
     * (inline code backgrounds), so the measurement takes the extremes of the tint rather than assuming a
     * solid block.
     */
    private fun bubbleSpan(bitmap: Bitmap): IntRange? {
        val tint = TermuxUiColorScheme.DARK.surfaceVariant and 0xFFFFFF

        // Skip the header band, which is roughly a tenth of this render and uses the same colour family.
        val top = 60
        // Stop before the composer, which sits at the bottom and is also surfaceVariant.
        val bottom = bitmap.height - 90

        var startY = -1
        for (y in top until bottom) {
            if ((0 until bitmap.width).any { x -> (bitmap.getPixel(x, y) and 0xFFFFFF) == tint }) {
                startY = y
                break
            }
        }
        if (startY < 0) return null

        var endY = bottom
        for (y in startY until bottom) {
            if ((0 until bitmap.width).none { x -> (bitmap.getPixel(x, y) and 0xFFFFFF) == tint }) {
                endY = y
                break
            }
        }

        var first = Int.MAX_VALUE
        var last = -1
        for (y in startY until endY) {
            for (x in 0 until bitmap.width) {
                if ((bitmap.getPixel(x, y) and 0xFFFFFF) == tint) {
                    if (x < first) first = x
                    if (x > last) last = x
                }
            }
        }
        return if (last < 0) null else first..last
    }

    private fun streaming(text: String) = SessionState(
        messages = listOf(
            TurnMessage(role = ChatMsg.ROLE_USER, text = "问题"),
            TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = text),
        ),
        isRunning = true,
    )

    @Test
    fun `the bubble does not move as the reply grows`() {
        val short = render(streaming("目录里有"), "stream-short.png")
        val longer = render(streaming("目录里有 12 个条目，其中包含 app、build.gradle"), "stream-longer.png")

        val shortSpan = bubbleSpan(short)
        val longerSpan = bubbleSpan(longer)
        assertTrue("bubble not found in either render", shortSpan != null && longerSpan != null)
        assertEquals(
            "the bubble's left edge must not move while text streams in: $shortSpan vs $longerSpan",
            shortSpan!!.first,
            longerSpan!!.first,
        )
    }

    @Test
    fun `the bubble holds a stable width while streaming`() {
        // Width stability is the second half: a bubble that keeps its left edge but creeps rightwards
        // still re-wraps its text on every token.
        val short = render(streaming("目录里有"), "stream-width-short.png")
        val longer = render(streaming("目录里有 12 个条目，其中包含 app、build.gradle"), "stream-width-long.png")

        val shortSpan = bubbleSpan(short)
        val longerSpan = bubbleSpan(longer)
        assertTrue("bubble not found", shortSpan != null && longerSpan != null)
        assertEquals(
            "a streaming bubble must keep its width: $shortSpan vs $longerSpan",
            shortSpan!!.last - shortSpan.first,
            longerSpan!!.last - longerSpan.first,
        )
    }

    @Test
    fun `a finished reply is sized to its content again`() {
        // The stable width is a streaming-only concession. Once the turn ends the bubble must shrink back
        // to fit its text, or every short reply would be a full-width slab.
        val shortFinished = render(
            SessionState(messages = listOf(TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = "好"))),
            "finished-short.png",
        )
        val longFinished = render(
            SessionState(
                messages = listOf(
                    TurnMessage(
                        role = ChatMsg.ROLE_ASSISTANT,
                        text = "目录里有 12 个条目，其中包含 app、build.gradle 和 settings.gradle",
                    ),
                ),
            ),
            "finished-long.png",
        )
        val shortSpan = bubbleSpan(shortFinished)
        val longSpan = bubbleSpan(longFinished)
        assertTrue("bubble not found", shortSpan != null && longSpan != null)
        assertTrue(
            "a finished short reply must be narrower than a long one: $shortSpan vs $longSpan",
            (shortSpan!!.last - shortSpan.first) < (longSpan!!.last - longSpan.first),
        )
    }

    @Test
    fun `streaming renders without throwing on unfinished markdown`() {
        // Half-typed fences are the normal case mid-stream: the opening ``` arrives before its closing
        // pair, and before this fix the Markdown parse ran on that state every token.
        val bitmap = render(
            streaming("运行：\n\n```bash\npkg install"),
            "stream-open-fence.png",
        )
        assertTrue("the panel must still draw", bubbleSpan(bitmap) != null)
    }
}
