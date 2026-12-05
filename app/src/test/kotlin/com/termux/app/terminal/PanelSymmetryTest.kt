package com.termux.app.terminal

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.termux.app.ai.AiPanel
import com.termux.app.ai.ChatMsg
import com.termux.app.ai.SessionState
import com.termux.app.ai.TurnMessage
import com.termux.shared.terminal.SessionInfo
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

/**
 * Pins the two panels against each other by rendering both and comparing pixels.
 *
 * Every complaint about this pair has been about something a unit test normally cannot see: a close
 * button in a different colour, a gap above the body present on one side and not the other, a title on a
 * different baseline. Asserting the constants only proves the constants agree; these compare what was
 * actually drawn.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class PanelSymmetryTest {

    private companion object {
        const val PANEL_W = 400
        const val PANEL_H = 700
        const val PANEL_BG = 0xFF101214.toInt()
    }

    private fun sessionPanel(): Bitmap {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val panel = SessionListPanelView(activity, PanelSide.LEFT, TermuxUiColorScheme.DARK).apply {
            submit(
                SessionRowBuilder.build(
                    sessions = listOf(
                        SessionInfo("h1", "", 1, true, null, null, false, TerminalState.Idle(900L)),
                    ),
                    names = listOf("main"),
                    currentIndex = 0,
                ),
            )
            setTitle("Sessions  ·  1")
                // Wired so the settings control is visible. It is hidden when nothing is listening,
                // which is the correct behaviour but would leave this test measuring an empty corner.
                onOpenSettings = {}
            measure(
                View.MeasureSpec.makeMeasureSpec(PANEL_W, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(PANEL_H, View.MeasureSpec.EXACTLY),
            )
            layout(0, 0, PANEL_W, PANEL_H)
        }
        val bitmap = Bitmap.createBitmap(PANEL_W, PANEL_H, Bitmap.Config.ARGB_8888)
        panel.draw(Canvas(bitmap))
        return bitmap
    }

    private fun assistantPanel(): Bitmap {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val host = android.widget.FrameLayout(activity)
        activity.setContentView(host)
        val view = ComposeView(activity).apply {
            layoutParams = android.widget.FrameLayout.LayoutParams(PANEL_W, PANEL_H)
            setViewTreeLifecycleOwner(activity)
            setViewTreeSavedStateRegistryOwner(activity)
            setViewTreeViewModelStoreOwner(activity)
            setContent {
                AiPanel(
                    state = SessionState(
                        messages = listOf(TurnMessage(role = ChatMsg.ROLE_USER, text = "hello")),
                    ),
                    terminalState = TerminalState.Idle(900L),
                    onSend = {}, onStop = {}, onConfirm = {}, onReset = {}, onClose = {},
                    palette = TermuxUiColorScheme.DARK,
                    openedAtMs = 0L,
                )
            }
        }
        host.addView(view)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(PANEL_W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(PANEL_H, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, PANEL_W, PANEL_H)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val bitmap = Bitmap.createBitmap(PANEL_W, PANEL_H, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        return bitmap
    }

    /** The first row below the header rule that has ink anywhere across the panel. */
    private fun firstBodyRow(bitmap: Bitmap, afterY: Int): Int {
        for (y in afterY + 1 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                if ((bitmap.getPixel(x, y) and 0xFFFFFF) != (PANEL_BG and 0xFFFFFF)) return y
            }
        }
        return -1
    }

    /** The y of the header rule: the first full row painted in the divider colour. */
    private fun dividerRow(bitmap: Bitmap): Int {
        val divider = TermuxUiColorScheme.DARK.outline and 0xFFFFFF
        for (y in 0 until 120) {
            if ((bitmap.getPixel(PANEL_W / 2, y) and 0xFFFFFF) == divider) return y
        }
        return -1
    }

    @Test
    fun `both panels put their divider at the same height`() {
        val left = dividerRow(sessionPanel())
        val right = dividerRow(assistantPanel())
        assertTrue("left panel has no divider row", left > 0)
        assertTrue("right panel has no divider row", right > 0)
        assertEquals("the two headers must be the same height", left, right)
    }

    @Test
    fun `both panels leave the same gap between the divider and their body`() {
        // The user asked for the session list to have the same breathing room under its title as the
        // assistant's transcript. Measured on the drawn pixels across the full width, because a shared
        // padding constant only proves the intent and a container that clips its padding defeats it
        // silently. Scanning the whole row rather than one column: the assistant's first bubble is
        // right-aligned, so a left-hand column legitimately sees nothing there.
        val leftImage = sessionPanel()
        val rightImage = assistantPanel()
        val leftDivider = dividerRow(leftImage)
        val rightDivider = dividerRow(rightImage)
        val leftBody = firstBodyRow(leftImage, leftDivider)
        val rightBody = firstBodyRow(rightImage, rightDivider)
        assertEquals(
            "gap under the header must match: left=$leftBody right=$rightBody",
            leftBody - leftDivider,
            rightBody - rightDivider,
        )
    }

    @Test
    fun `both panels draw their header glyph in the same colour`() {
        // Both buttons are the same size and the same vector; the only way they can differ is the tint,
        // and they did: the assistant's icon inherited `onSurface` while the session list's was tinted
        // `onSurfaceMuted`, which put a bright X beside a dim one.
        val expected = TermuxUiColorScheme.DARK.onSurfaceMuted and 0xFFFFFF
        listOf("session" to sessionPanel(), "assistant" to assistantPanel()).forEach { (name, bitmap) ->
            val found = collectInkColours(bitmap, PANEL_W - 40, 10, PANEL_W - 4, 46)
            assertTrue("$name header glyph drew nothing", found.isNotEmpty())
            assertTrue(
                "$name header glyph colour $found must include the muted role " +
                    "(#${Integer.toHexString(expected)})",
                found.any { (colour, _) ->
                    // Antialiased edges are blends; the core stroke must be the role itself.
                    colour == expected
                },
            )
        }
    }

    @Test
    fun `the assistant puts user messages on the right and replies on the left`() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val host = android.widget.FrameLayout(activity)
        activity.setContentView(host)
        val view = ComposeView(activity).apply {
            layoutParams = android.widget.FrameLayout.LayoutParams(PANEL_W, PANEL_H)
            setViewTreeLifecycleOwner(activity)
            setViewTreeSavedStateRegistryOwner(activity)
            setViewTreeViewModelStoreOwner(activity)
            setContent {
                AiPanel(
                    state = SessionState(
                        messages = listOf(
                            TurnMessage(role = ChatMsg.ROLE_USER, text = "u"),
                            TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = "a"),
                        ),
                    ),
                    terminalState = TerminalState.Idle(900L),
                    onSend = {}, onStop = {}, onConfirm = {}, onReset = {}, onClose = {},
                    palette = TermuxUiColorScheme.DARK,
                    openedAtMs = 0L,
                )
            }
        }
        host.addView(view)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(PANEL_W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(PANEL_H, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, PANEL_W, PANEL_H)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        val bitmap = Bitmap.createBitmap(PANEL_W, PANEL_H, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))

        // The user bubble is the primaryContainer tint; the assistant's reply is flat text on the panel
        // surface, so it is located by its bright glyphs rather than by a fill.
        val userColour = TermuxUiColorScheme.DARK.primaryContainer and 0xFFFFFF
        val userSpan = widestSpanOf(bitmap, userColour)
        assertTrue("no user bubble found", userSpan != null)
        assertTrue(
            "the user's bubble must hang from the right edge: $userSpan",
            userSpan!!.second >= PANEL_W - 24,
        )
        assertTrue(
            "the user's bubble must be clear of the left edge: $userSpan",
            userSpan.first > PANEL_W / 4,
        )
        val replyLeft = firstBrightInkColumn(bitmap)
        assertTrue("no assistant reply drawn", replyLeft >= 0)
        assertTrue(
            "the assistant's reply must start at the left edge: $replyLeft",
            replyLeft <= 24,
        )
    }

    /** The leftmost column carrying body-bright text, which is where the flat reply starts. */
    private fun firstBrightInkColumn(bitmap: Bitmap): Int {
        for (x in 0 until bitmap.width) {
            for (y in 60 until bitmap.height) {
                val px = bitmap.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                if ((r + g + b) / 3 > 200) return x
            }
        }
        return -1
    }

    /** The widest run of [colour] found on any single row, as first..last. */
    private fun widestSpanOf(bitmap: Bitmap, colour: Int): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null
        for (y in 0 until bitmap.height) {
            var first = -1
            var last = -1
            for (x in 0 until bitmap.width) {
                if ((bitmap.getPixel(x, y) and 0xFFFFFF) == colour) {
                    if (first < 0) first = x
                    last = x
                }
            }
            if (first >= 0 && (best == null || (last - first) > (best!!.second - best!!.first))) {
                best = first to last
            }
        }
        return best
    }

    private fun collectInkColours(
        bitmap: Bitmap,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
    ): List<Pair<Int, Int>> {
        val counts = HashMap<Int, Int>()
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val colour = bitmap.getPixel(x, y) and 0xFFFFFF
                if (colour != (PANEL_BG and 0xFFFFFF)) counts[colour] = (counts[colour] ?: 0) + 1
            }
        }
        return counts.entries
            .sortedByDescending { it.value }
            .take(6)
            .map { it.key to it.value }
    }
}
