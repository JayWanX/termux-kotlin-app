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
import com.termux.app.terminal.PanelChrome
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
 * Tests the assistant header's controls after it was reduced to two actions.
 *
 * The header used to carry export, clear and close. Export moved into the history view's per-row menu and
 * close was removed outright — the panel has a dismiss gesture and the back key — leaving New and History.
 * That is what makes the band fit at all: the panel is 36% of the screen, so a phone leaves ~128dp of
 * content space and three 32dp buttons plus a title never fit.
 *
 * Asserted by measurement rather than by eye, because the failure mode here is a title silently squeezed to
 * "Ass…" rather than an exception.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class AiPanelExportTest {

    private companion object {
        const val W = 380
        const val H = 700
    }

    private fun render(state: SessionState, name: String, width: Int = W): Bitmap {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val host = FrameLayout(activity)
        activity.setContentView(host)
        val view = ComposeView(activity).apply {
            layoutParams = FrameLayout.LayoutParams(width, H)
            setViewTreeLifecycleOwner(activity)
            setViewTreeSavedStateRegistryOwner(activity)
            setViewTreeViewModelStoreOwner(activity)
            setContent {
                AiPanel(
                    state = state,
                    terminalState = TerminalState.Idle(900L),
                    onSend = {}, onStop = {}, onConfirm = {}, onReset = {}, onClose = {},
                    compact = true,
                    palette = TermuxUiColorScheme.DARK,
                )
            }
        }
        host.addView(view)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, H)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        val bitmap = Bitmap.createBitmap(width, H, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/panel-render").apply { mkdirs() }.resolve(name).outputStream()
            .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    private fun conversation() = SessionState(
        messages = listOf(
            TurnMessage(role = ChatMsg.ROLE_USER, text = "看看当前目录"),
            TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = "目录里有 12 个条目。"),
        ),
    )

    /**
     * Splits the *trailing* controls' ink into clusters.
     *
     * Only x ≥ half the width is scanned, and that restriction is load-bearing: the title also puts ink in
     * this band, and its letters are far enough from the buttons that a whole-header scan makes the
     * title-to-button gap the largest one — which raises the split threshold and merges the two icons into
     * a single cluster. Scanning the right half measures the controls and nothing else.
     *
     * The split point is half the largest gap rather than a constant, because the gap sizes are bimodal:
     * strokes within one glyph sit a pixel or two apart, while the space between two 32dp buttons is tens
     * of pixels.
     */
    private fun headerIconColumns(bitmap: Bitmap): List<List<Int>> {
        val surface = TermuxUiColorScheme.DARK.surface and 0xFFFFFF
        val dividerY = dividerRow(bitmap)
        if (dividerY < 0) return emptyList()

        val columns = (bitmap.width / 2 until bitmap.width).filter { x ->
            (0 until dividerY).any { y -> (bitmap.getPixel(x, y) and 0xFFFFFF) != surface }
        }
        if (columns.isEmpty()) return emptyList()

        val gaps = columns.zipWithNext { a, b -> b - a }.filter { it > 1 }
        val between = gaps.maxOrNull()?.let { largest -> largest / 2 } ?: Int.MAX_VALUE

        val clusters = mutableListOf<MutableList<Int>>()
        var previous = Int.MIN_VALUE
        for (x in columns) {
            if (previous == Int.MIN_VALUE || x - previous > between) clusters += mutableListOf<Int>()
            clusters.last() += x
            previous = x
        }
        return clusters
    }

    /**
     * The leftmost column carrying header *glyph* ink.
     *
     * This is how the title's presence is measured: with the title the ink starts at the leading inset,
     * without it the first thing drawn is a button, well to the right.
     *
     * A pixel counts as glyph ink only when it is neither the panel surface nor transparent. Transparency
     * has to be excluded explicitly: the sheet's rounded corners leave fully transparent pixels on the
     * leading edge of every row near the top, and those are "not the surface colour" — counting them made
     * the narrow panel report ink at column 0.
     */
    private fun leftmostInkColumn(bitmap: Bitmap): Int {
        val surface = TermuxUiColorScheme.DARK.surface and 0xFFFFFF
        val dividerY = dividerRow(bitmap)
        if (dividerY < 0) return -1
        for (x in 0 until bitmap.width) {
            val hasInk = (0 until dividerY).any { y ->
                val px = bitmap.getPixel(x, y)
                val opaque = (px ushr 24) == 0xFF
                opaque && (px and 0xFFFFFF) != surface
            }
            if (hasInk) return x
        }
        return -1
    }

    /**
     * The y of the rule under the header.
     *
     * Found as the first row that is almost entirely painted, rather than the first row with no surface
     * pixel at all. The stricter test fails on a narrow panel: the sheet's rounded corners leave a few
     * transparent pixels on every row in the body, so "no surface pixel" never becomes true and the scan
     * returns nothing. The divider is opaque edge to edge, so a 90% threshold identifies it and nothing
     * else in the band does.
     */
    private fun dividerRow(bitmap: Bitmap): Int {
        val surface = TermuxUiColorScheme.DARK.surface and 0xFFFFFF
        val band = (0 until minOf(120, bitmap.height))
        return band.firstOrNull { y ->
            val painted = (0 until bitmap.width).count { x ->
                (bitmap.getPixel(x, y) and 0xFFFFFF) != surface
            }
            painted >= bitmap.width * 9 / 10
        } ?: -1
    }

    @Test
    fun `the header offers exactly two controls`() {
        // New and History. Export moved to the history rows; close was removed.
        val count = headerIconColumns(render(conversation(), "header-two-controls.png")).size
        assertEquals("the header must offer new and history only", 2, count)
    }

    @Test
    fun `the controls are present even on an empty panel`() {
        // Both stay usable with no transcript: new starts fresh, history may hold earlier conversations.
        val count = headerIconColumns(render(SessionState(), "header-empty.png")).size
        assertEquals(2, count)
    }

    @Test
    fun `a running turn does not change the header controls`() {
        // Status and stop moved into the send button, so the header is identical whether a turn is in
        // flight or not. This is what stops the icons beside it from jumping mid-turn.
        val idle = headerIconColumns(render(conversation(), "header-idle.png")).size
        val running = headerIconColumns(
            render(conversation().copy(isRunning = true), "header-running.png"),
        ).size
        assertEquals("the header must not reshape when a turn starts", idle, running)
    }

    @Test
    fun `the narrow panel drops the title rather than squeezing it`() {
        // At a real phone's panel width (36% of 411dp ≈ 148dp) the title does not fit beside two buttons.
        // Dropping it leaves the two controls and nothing else.
        val narrow = render(conversation(), "header-narrow.png", width = 148)
        assertEquals(2, headerIconColumns(narrow).size)
        // With no title, the leftmost header ink belongs to the first button — well right of the inset.
        val narrowLeft = leftmostInkColumn(narrow)
        assertTrue("no ink found on the narrow header", narrowLeft > 0)

        // Wide enough for both: the title appears at the leading inset, left of where any control sits.
        val wide = render(conversation(), "header-wide.png", width = 320)
        val wideLeft = leftmostInkColumn(wide)
        assertTrue(
            "a wide panel must draw the title at the leading edge; narrow starts at $narrowLeft, " +
                "wide at $wideLeft",
            wideLeft < narrowLeft,
        )
        // The controls are still there, unchanged, on the wide header.
        assertEquals(2, headerIconColumns(wide).size)
    }

    @Test
    fun `the two header controls share one tint`() {
        // Same palette role; a differently tinted icon is the exact complaint the old close button had.
        val bitmap = render(conversation(), "header-tint.png")
        val surface = TermuxUiColorScheme.DARK.surface and 0xFFFFFF
        val dividerY = dividerRow(bitmap)
        assertTrue("no divider row found", dividerY > 0)

        val darkness = headerIconColumns(bitmap).map { cluster ->
            cluster
                .flatMap { x -> (0 until dividerY).map { y -> bitmap.getPixel(x, y) and 0xFFFFFF } }
                .filter { it != surface }
                .maxOf { pixel -> luma(surface) - luma(pixel) }
        }
        assertEquals("expected two icons", 2, darkness.size)
        val spread = darkness.max() - darkness.min()
        assertTrue(
            "both header icons must be drawn at the same strength, got contrast $darkness (spread $spread)",
            spread <= 25,
        )
    }

    private fun luma(colour: Int): Int =
        ((colour shr 16 and 0xFF) * 299 + (colour shr 8 and 0xFF) * 587 + (colour and 0xFF) * 114) / 1000

    @Test
    fun `the header keeps the shared band height`() {
        // Both sheets can be open at once, so a header of a different height puts the two titles on two
        // different baselines.
        val bitmap = render(conversation(), "header-band.png")
        val dividerY = dividerRow(bitmap)
        assertTrue("no divider row found", dividerY > 0)
        val density = 1f // Robolectric renders at density 1 for these bounds.
        val expected = (PanelChrome.HEADER_HEIGHT_DP * density).toInt()
        assertTrue(
            "header band was ${dividerY}px, expected ~${expected}px",
            kotlin.math.abs(dividerY - expected) <= 2,
        )
    }
}
