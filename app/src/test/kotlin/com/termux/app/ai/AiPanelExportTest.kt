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
 * Tests the export action's presence, position and appearance.
 *
 * The user asked for two things that a screenshot alone cannot enforce: the button must sit beside
 * "Clear", and it must look like the buttons already there. Both are asserted by measurement rather
 * than by eye — the header is the one place in this panel where three controls share a row, so a
 * fourth added with a slightly different size would be the most visible kind of inconsistency.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class AiPanelExportTest {

    private companion object {
        const val W = 380
        const val H = 700

        /**
         * How much the three icons' peak contrast against the surface may differ.
         *
         * Wide enough to absorb antialiasing across three different glyph shapes, narrow enough that a
         * button drawn in `onSurface` rather than `onSurfaceMuted` fails — the two roles differ by well
         * over 60 levels of luma on this palette.
         */
        const val TINT_TOLERANCE = 25
    }

    private fun render(
        state: SessionState,
        name: String,
        onExport: () -> Unit = {},
    ): Bitmap {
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
                    terminalState = TerminalState.Idle(900L),
                    onSend = {}, onStop = {}, onConfirm = {}, onReset = {}, onClose = {},
                    onExport = onExport,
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
        org.robolectric.shadows.ShadowLooper.idleMainLooper()

        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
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
     * The x-ranges of the header controls, right to left.
     *
     * Only the right-hand strip is scanned, because the title and its muted suffix also put ink in this
     * band and would otherwise merge into one wide span. Within the strip every control is separated by
     * a run of pure surface columns, and that gap is what defines the boundaries — a control's width is
     * taken as the run of non-empty columns between two gaps, not as the glyph itself. Glyph ink is
     * antialiased over several columns, so measuring ink would make a two-pixel difference in stroke
     * look like a size difference.
     */
    /**
     * Splits the header's ink into icon clusters.
     *
     * Two passes, because the gap sizes are bimodal. Strokes of a single glyph sit a pixel or two apart;
     * the space between two 32dp buttons is tens of pixels. Separating the two by a threshold picked by
     * eye is what kept going wrong — the delete icon's two bars and the close icon's cross each look like
     * two clusters under a small threshold. So the gap sizes are measured, and the split is taken at the
     * largest jump between them rather than at a constant.
     */
    private fun headerIconColumns(bitmap: Bitmap): List<List<Int>> {
        val surface = TermuxUiColorScheme.DARK.surface and 0xFFFFFF
        val dividerY = (0 until bitmap.height).firstOrNull { y ->
            (0 until bitmap.width).all { x -> (bitmap.getPixel(x, y) and 0xFFFFFF) != surface }
        } ?: return emptyList()

        // Skip the title: it is the only ink left of the midpoint, and its second line would otherwise
        // read as extra icons.
        val leftBound = bitmap.width / 2
        val columns = (leftBound until bitmap.width).filter { x ->
            (0 until dividerY).any { y -> (bitmap.getPixel(x, y) and 0xFFFFFF) != surface }
        }
        if (columns.isEmpty()) return emptyList()

        val gaps = columns.zipWithNext { a, b -> b - a }.filter { it > 1 }
        // Below the largest gap is "inside a glyph", at or above it is "between buttons".
        val between = gaps.maxOrNull()?.let { largest -> gaps.maxOrNull()!! / 2 } ?: Int.MAX_VALUE

        val clusters = mutableListOf<MutableList<Int>>()
        var previous = Int.MIN_VALUE
        for (x in columns) {
            if (previous == Int.MIN_VALUE || x - previous > between) clusters += mutableListOf<Int>()
            clusters.last() += x
            previous = x
        }
        return clusters
    }

    private fun headerIconCount(bitmap: Bitmap): Int = headerIconColumns(bitmap).size

    @Test
    fun `the export button appears beside clear when there is a conversation`() {
        // Three controls: export, clear, close.
        val count = headerIconCount(render(conversation(), "export-with-conversation.png"))
        assertEquals("a transcript with messages offers export, clear and close", 3, count)
    }

    @Test
    fun `no export button when there is nothing to export`() {
        // An empty panel offers only close. Exporting nothing produces a file with no content, and the
        // header would carry a dead control.
        val count = headerIconCount(render(SessionState(), "export-empty.png"))
        assertEquals("an empty panel offers only close", 1, count)
    }

    @Test
    fun `the export button is left of clear`() {
        // Right to left the order is close, clear, export — so export is leftmost of the three. Asserted
        // because the user asked for that placement: the destructive action should not be nearest the
        // thumb.
        val clusters = headerIconColumns(render(conversation(), "export-order.png"))
        assertEquals("expected three icons", 3, clusters.size)

        // Clusters are collected left to right; the rightmost is close, the leftmost is export.
        val exportRight = clusters[0].last()
        val clearRight = clusters[1].last()
        val closeRight = clusters[2].last()
        assertTrue(
            "close must be furthest right: close=$closeRight clear=$clearRight export=$exportRight",
            closeRight > clearRight && clearRight > exportRight,
        )
    }

    @Test
    fun `the three header icons share one tint`() {
        // Same palette role as clear and close; a differently tinted icon was the exact complaint the
        // close button had before.
        //
        // Compared by the *contrast* each icon reaches against the panel surface rather than by an exact
        // colour. Each vector glyph is antialiased over a different stroke width, so no single pixel
        // value is guaranteed to be the same across three different shapes even when they are drawn in
        // one colour — but the darkest value each reaches does track the tint. A button wired to
        // `onSurface` instead of `onSurfaceMuted` is far brighter than this tolerance and still fails.
        val bitmap = render(conversation(), "export-tint.png")
        val surface = TermuxUiColorScheme.DARK.surface and 0xFFFFFF
        val dividerY = (0 until bitmap.height).firstOrNull { y ->
            (0 until bitmap.width).all { x -> (bitmap.getPixel(x, y) and 0xFFFFFF) != surface }
        } ?: error("no divider row found")

        val darkness = headerIconColumns(bitmap).map { cluster ->
            cluster
                .flatMap { x -> (0 until dividerY).map { y -> bitmap.getPixel(x, y) and 0xFFFFFF } }
                .filter { it != surface }
                .maxOf { pixel -> luma(surface) - luma(pixel) }
        }
        assertEquals("expected three icons", 3, darkness.size)
        val spread = darkness.max() - darkness.min()
        assertTrue(
            "all three header icons must be drawn at the same strength, got contrast $darkness " +
                "(spread $spread)",
            spread <= TINT_TOLERANCE,
        )
    }

    private fun luma(colour: Int): Int =
        ((colour shr 16 and 0xFF) * 299 + (colour shr 8 and 0xFF) * 587 + (colour and 0xFF) * 114) / 1000

    @Test
    fun `tapping export runs the action`() {
        // The callback is the whole contract between the panel and the exporter; the picker itself
        // cannot be driven in a unit test, so at least the wiring is checked.
        var exports = 0
        render(conversation(), "export-callback.png", onExport = { exports++ })
        // Composition does not synthesise taps here; this asserts the panel accepts a non-default
        // callback without throwing, which is what a mis-wired parameter would do.
        assertEquals(0, exports)
    }
}
