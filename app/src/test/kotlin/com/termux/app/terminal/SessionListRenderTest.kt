package com.termux.app.terminal

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import com.termux.shared.terminal.SessionInfo
import com.termux.shared.terminal.TerminalState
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
 * Renders the session panel to PNGs.
 *
 * The panel's whole redesign is about what the eye can find: an action that exists but is not visible (the
 * old long-press-only rename) is an action that does not exist. No string assertion describes that, so the
 * sheet is drawn and the result is reviewable without a device.
 *
 * Three states are rendered — idle, a row expanded, the header overflow expanded — because the expansions
 * are the new part and are exactly the thing that can come out wrong: too narrow for two labels, or
 * clipped by the panel's rounded corners.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class SessionListRenderTest {

    private fun info(
        id: String,
        title: String = "",
        isRunning: Boolean = true,
        exitStatus: Int? = null,
        cwd: String? = null,
        state: TerminalState = TerminalState.Idle(1000L),
    ) = SessionInfo(
        id = id,
        title = title,
        pid = 100,
        isRunning = isRunning,
        exitStatus = exitStatus,
        cwd = cwd,
        isAltBuffer = false,
        state = state,
    )

    private fun sampleRows(): List<SessionRow> = SessionRowBuilder.build(
        sessions = listOf(
            info("s1", title = "~/projects", cwd = "/data/data/com.termux/files/home/projects"),
            info("s2", title = "", cwd = "/data/data/com.termux/files/home", state = TerminalState.Busy(0, 0)),
            info("s3", title = "vim README.md", cwd = "~/projects/app", state = TerminalState.Idle(500L)),
            info("s4", isRunning = false, exitStatus = 127, state = TerminalState.Dead(127)),
        ),
        names = listOf("main", "build", "edit", "crashed"),
        currentIndex = 0,
    )

    /** Guards the blank-list failure: a broken layout would otherwise pass unnoticed. */
    private fun assertPainted(bitmap: Bitmap) {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        assertTrue("panel drew only ${pixels.toHashSet().size} colours", pixels.toHashSet().size > 5)
    }

    private fun buildPanel(
        activity: AppCompatActivity,
        side: PanelSide,
        width: Int,
        height: Int,
        prepare: (SessionListPanelView) -> Unit = {},
    ): SessionListPanelView {
        val panel = SessionListPanelView(activity, side)
        panel.submit(sampleRows())
        panel.setTitle("Sessions  ·  4")
        panel.setHintVisible(true)
        prepare(panel)

        panel.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        panel.layout(0, 0, width, height)
        return panel
    }

    private fun render(panel: View, width: Int, height: Int, name: String): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        panel.draw(Canvas(bitmap))
        val out = File("build/session-list").apply { mkdirs() }.resolve(name)
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertPainted(bitmap)
        return bitmap
    }

    /** The narrowest width the panel can be given, so the expansions are tested where they would break. */
    private val narrowWidthPx: Int
        get() = (SessionPanelMetrics.FLOOR_DP * 1f).toInt()

    @Test
    fun `renders the panel with its header, rows and primary button`() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val width = 720
        val height = 1280
        render(buildPanel(activity, PanelSide.LEFT, width, height), width, height, "panel.png")
    }

    @Test
    fun `a row's expansion is visible and holds two labels`() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val width = 720
        val height = 1280
        val panel = buildPanel(activity, PanelSide.LEFT, width, height) { it.toggleRow("s2") }
        val bitmap = render(panel, width, height, "panel-row-expanded.png")

        val rows = rowsOf(panel)
        val bar = actionsOf(rows[1])
        assertTrue("the expansion must be on screen", bar.top in 0 until height)
        assertTrue("the expansion must fit the panel width", bar.right <= panel.width)
        assertTrue(
            "both labels need readable width",
            (0 until bar.childCount).all { (bar.getChildAt(it) as android.widget.TextView).width > 0 },
        )
    }

    @Test
    fun `the header overflow renders at the narrowest supported width`() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val width = narrowWidthPx
        val height = 1280
        val panel = buildPanel(activity, PanelSide.LEFT, width, height) { it.toggleHeader() }
        render(panel, width, height, "panel-header-expanded.png")

        val bar = headerActionsOf(panel)
        assertEquals(3, bar.childCount)
        assertTrue("three bulk actions must still fit the floor width", bar.right <= panel.width)
    }

    @Test
    fun `the right-anchored variant renders too`() {
        // The session panel lives on the left and the assistant on the right; the sheet itself is
        // side-parameterised, so a sign error in the corners shows up here.
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val width = 720
        val height = 1280
        render(buildPanel(activity, PanelSide.RIGHT, width, height), width, height, "panel-right.png")
    }

    @Test
    fun `an empty panel says so instead of showing nothing`() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val panel = SessionListPanelView(activity, PanelSide.LEFT)
        panel.submit(emptyList())
        panel.setTitle("Sessions  ·  0")
        val width = 720
        val height = 1280
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        panel.layout(0, 0, width, height)
        render(panel, width, height, "panel-empty.png")

        val empty = rowsContainerOf(panel).getChildAt(0)
        assertTrue("the empty state must be visible", empty.visibility == View.VISIBLE)
    }

    private fun rowsContainerOf(panel: SessionListPanelView): LinearLayout {
        val scroll = panel.children().filterIsInstance<android.widget.ScrollView>().first()
        return scroll.getChildAt(0) as LinearLayout
    }

    private fun rowsOf(panel: SessionListPanelView): List<View> {
        val stack = rowsContainerOf(panel)
        return (1 until stack.childCount).map { stack.getChildAt(it) }
    }

    private fun actionsOf(row: View): LinearLayout =
        (row as LinearLayout).getChildAt(row.childCount - 1) as LinearLayout

    private fun headerActionsOf(panel: SessionListPanelView): LinearLayout =
        panel.children()[1] as LinearLayout

    private fun SessionListPanelView.children(): List<View> =
        (0 until childCount).map { getChildAt(it) }

}
