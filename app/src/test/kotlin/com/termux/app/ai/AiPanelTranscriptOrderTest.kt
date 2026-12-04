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

/**
 * The transcript must still read oldest-at-top after the list was made bottom-up.
 *
 * This exists because the fix is genuinely easy to get backwards. Reversing the data *and* the layout
 * are two sign flips that cancel, so any single one of them being wrong renders the conversation upside
 * down — the newest message at the top and the reply above the question it answers. Nothing in the
 * scroll tests would notice: index 0 at offset 0 looks exactly the same either way.
 *
 * So this asserts on pixels rather than on state. A user bubble and an assistant bubble are drawn in
 * different palette roles, so their vertical positions identify which one is on top.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class AiPanelTranscriptOrderTest {

    private companion object {
        const val W = 380
        const val H = 700
    }

    private fun render(state: SessionState, terminalState: TerminalState = TerminalState.Idle(1200L)): Bitmap {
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
                    terminalState = terminalState,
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
        // A bounded drain: the panel's running state draws no infinite animation here, but keeping the
        // bound matches the other render tests and cannot hang.
        org.robolectric.shadows.ShadowLooper.idleMainLooper(16, java.util.concurrent.TimeUnit.MILLISECONDS)

        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        return bitmap
    }

    /** The first row containing [color], scanning only the transcript band. */
    private fun firstRowOf(bitmap: Bitmap, color: Int): Int {
        val rgb = color and 0xFFFFFF
        // Skip the header band and the composer, which use the same surface family.
        for (y in 60 until (bitmap.height - 90)) {
            if ((0 until bitmap.width).any { x -> (bitmap.getPixel(x, y) and 0xFFFFFF) == rgb }) {
                return y
            }
        }
        return -1
    }

    /**
     * The first row carrying bright text.
     *
     * The assistant's reply is no longer drawn in a filled bubble, so it is located by its own glyphs:
     * the body colour on a dark panel is far brighter than both the surface and the user's bubble tint.
     */
    private fun firstBrightTextRow(bitmap: Bitmap): Int {
        for (y in 60 until (bitmap.height - 90)) {
            for (x in 0 until bitmap.width) {
                val px = bitmap.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                if ((r + g + b) / 3 > 200) return y
            }
        }
        return -1
    }

    @Test
    fun `the oldest message is drawn above the newest`() {
        // User then assistant: the question must be above the answer.
        val bitmap = render(
            SessionState(
                messages = listOf(
                    TurnMessage(role = ChatMsg.ROLE_USER, text = "问题在上"),
                    TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = "回答在下"),
                ),
                isRunning = false,
            ),
        )

        // The user's bubble is the accent container; the reply is plain bright text on the surface.
        val userRow = firstRowOf(bitmap, TermuxUiColorScheme.DARK.primaryContainer)
        val assistantRow = firstBrightTextRow(bitmap)

        assertTrue(
            "Both the question and the answer must be drawn to compare their order; " +
                "userRow=$userRow assistantRow=$assistantRow",
            userRow >= 0 && assistantRow >= 0,
        )
        assertTrue(
            "The user's question must be drawn above the assistant's reply. A reversed list that " +
                "flips the wrong sign renders the conversation upside down and every scroll " +
                "assertion still passes. userRow=$userRow assistantRow=$assistantRow",
            userRow < assistantRow,
        )
    }
}
