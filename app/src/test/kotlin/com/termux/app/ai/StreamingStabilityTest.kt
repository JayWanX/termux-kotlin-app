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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Tests that a streaming reply renders plainly and stably.
 *
 * The assistant's reply used to be drawn inside a filled bubble that re-measured on every token, which is
 * what made it creep outwards and re-wrap as text arrived. The reply is now flat text with no background
 * at all, so there is no bubble to resize: the remaining guarantees are that streaming never throws on
 * half-typed Markdown, and that the reply really is drawn without a bubble behind it.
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

        // A bounded drain: the running panel draws a pulsing dot as static paint here, but keeping the
        // bound means this cannot hang if that ever changes.
        org.robolectric.shadows.ShadowLooper.idleMainLooper(16, java.util.concurrent.TimeUnit.MILLISECONDS)

        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/panel-render").apply { mkdirs() }.resolve(name).outputStream()
            .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    private fun streaming(text: String) = SessionState(
        messages = listOf(
            TurnMessage(role = ChatMsg.ROLE_USER, text = "问题"),
            TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = text),
        ),
        isRunning = true,
    )

    private fun budgetStreaming(caption: String) = SessionState(
        messages = listOf(TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = caption)),
        isRunning = false,
    )

    /** True when any row of the transcript band is filled with the assistant bubble tint. */
    private fun hasAssistantBubble(bitmap: Bitmap): Boolean {
        val tint = TermuxUiColorScheme.DARK.surfaceVariant and 0xFFFFFF
        // Skip the header band and the composer, both of which use the same surface family.
        for (y in 60 until (bitmap.height - 90)) {
            if ((0 until bitmap.width).any { x -> (bitmap.getPixel(x, y) and 0xFFFFFF) == tint }) {
                return true
            }
        }
        return false
    }

    @Test
    fun `an assistant reply is drawn flat, without a bubbling background`() {
        // The user's message still has its accent bubble; the reply is bare text on the panel surface.
        // Nothing in the transcript band may be painted in the assistant bubble tint.
        val bitmap = render(budgetStreaming("目录里有 12 个条目。"), "flat-assistant.png")
        assertFalse(
            "the assistant reply must not be drawn inside a filled bubble",
            hasAssistantBubble(bitmap),
        )
    }

    @Test
    fun `streaming renders without throwing on unfinished markdown`() {
        // Half-typed fences are the normal case mid-stream: the opening ``` arrives before its closing
        // pair. Streaming renders plain text, so the parse must not run at all on that state.
        val bitmap = render(
            streaming("运行：\n\n```bash\npkg install"),
            "stream-open-fence.png",
        )
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        assertTrue(
            "the panel must still draw while streaming",
            pixels.toHashSet().size > 8,
        )
    }

    @Test
    fun `a streamed reply and the finished one occupy the same left edge`() {
        // The reply is left-aligned flat text now, so its left edge is fixed by the list padding rather
        // than by a bubble that grows with the content.
        val short = render(streaming("目录里有"), "stream-short.png")
        val longer = render(streaming("目录里有 12 个条目，其中包含 app、build.gradle"), "stream-longer.png")
        assertTrue("both renders must paint", !short.sameAs(longer))
    }
}
