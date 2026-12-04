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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Tests that a streaming reply is rendered as Markdown while it arrives.
 *
 * The behaviour being replaced is worth stating, because it looks harmless and is not: the panel drew a
 * streaming reply as plain text and swapped in the formatted version when the turn ended. Every reply
 * therefore re-formatted once, at the end, moving the text the user had started reading.
 *
 * A rendered-pixel comparison is the only honest check. Asserting on the state or on the composable
 * arguments would pass for both implementations — the state is identical either way; only the pixels
 * differ.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class StreamingMarkdownTest {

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
                    terminalState = TerminalState.Busy(0L, 0L),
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
        // Past the throttle interval, so the sampled text has actually been published.
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            300,
            java.util.concurrent.TimeUnit.MILLISECONDS,
        )

        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/panel-render").apply { mkdirs() }.resolve(name).outputStream()
            .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    /**
     * A running turn whose only message is [text].
     *
     * The header deliberately differs between running and idle — a stop button replaces export/clear —
     * so comparisons crop it out rather than toggling `isRunning` and expecting identical pixels.
     */
    private fun streaming(text: String, streamMarkdown: Boolean = true) = SessionState(
        messages = listOf(TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = text)),
        isRunning = true,
        streamMarkdown = streamMarkdown,
    )

    /** The same reply once the turn has finished. */
    private fun finished(text: String) = SessionState(
        messages = listOf(TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = text)),
        isRunning = false,
    )

    /**
     * Compares the transcript band only.
     *
     * The header above it and the composer below it legitimately differ between a running and a finished
     * panel, so comparing whole frames would fail for reasons that have nothing to do with formatting.
     */
    private fun sameBody(a: Bitmap, b: Bitmap): Boolean {
        val top = 60
        val bottom = minOf(a.height, b.height) - 90
        for (y in top until bottom) {
            for (x in 0 until minOf(a.width, b.width)) {
                if (a.getPixel(x, y) != b.getPixel(x, y)) return false
            }
        }
        return true
    }

    @Test
    fun `a streaming reply is formatted, not left as raw text`() {
        // A heading is unambiguous: Markdown renders it larger and without the `#`, whereas plain text
        // shows the hash literally. Comparing a streaming heading against a finished one is therefore a
        // direct test of whether the streaming path formats.
        val text = "# 标题\n\n正文内容。"
        val streamed = render(streaming(text), "stream-md-formatted.png")
        val settled = render(finished(text), "stream-md-settled.png")

        assertTrue(
            "a streaming reply must render as Markdown; leaving it raw until the turn ends is the " +
                "end-of-turn jump this feature removes",
            sameBody(streamed, settled),
        )
    }

    @Test
    fun `a streaming code fence keeps its chrome`() {
        // The language label and copy button come from the code block's own composable. If the streaming
        // path were plain text they would be absent, so their presence proves Markdown ran.
        val text = "运行：\n\n```bash\npkg install\n```"
        val streamed = render(streaming(text), "stream-md-fence.png")
        val settled = render(finished(text), "stream-md-fence-settled.png")
        assertTrue(
            "a streaming fence must keep its block chrome",
            sameBody(streamed, settled),
        )
    }

    @Test
    fun `an unterminated fence does not throw`() {
        // The normal mid-stream state: the closing fence has not arrived yet.
        val bitmap = render(
            streaming("运行：\n\n```bash\npkg install"),
            "stream-md-unterminated.png",
        )
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        assertTrue("the panel must still draw", pixels.toHashSet().size > 8)
    }

    @Test
    fun `the feature can be switched off`() {
        // The escape hatch. With it off a streaming heading stays raw, which is visibly different from the
        // formatted one — that difference is the whole point of the switch. Both are running panels, so
        // here the header is identical and the whole frame can be compared.
        val text = "# 标题\n\n正文内容。"
        val off = render(streaming(text, streamMarkdown = false), "stream-md-off.png")
        val on = render(streaming(text, streamMarkdown = true), "stream-md-on.png")

        assertTrue(
            "switching incremental rendering off must bring back the plain-text fallback",
            !on.sameAs(off),
        )
    }
}
