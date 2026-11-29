package com.termux.app.terminal

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.termux.shared.terminal.SessionInfo
import com.termux.shared.terminal.TerminalState
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the session list to a PNG.
 *
 * The list is where every session is visible at once, and an earlier version put the status, name,
 * index, title, directory and exit code into one joined line — a layout problem that no string assertion
 * describes. Rendering it makes the result reviewable without a device, the same reason the assistant
 * panel is rendered. Both edges are rendered because the sheet is side-parameterised.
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

    /** Guards the blank-list failure: a broken adapter would otherwise pass unnoticed. */
    private fun assertPainted(bitmap: Bitmap) {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        assertTrue("list drew only ${pixels.toHashSet().size} colours", pixels.toHashSet().size > 5)
    }

    @Test
    fun `renders the session list panel with its action bar`() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java).setup()
        val activity = controller.get()

        val adapter = SessionListAdapter(activity)
        adapter.submit(sampleRows())

        // The real panel, so the header, rows and button bar are all in the picture.
        val panel = SessionListPanelView(activity, PanelSide.LEFT)
        panel.list.adapter = adapter
        panel.addView(panel.buildHeader(), 0, LinearLayout.LayoutParams(-1, -2))
        (panel.getChildAt(0) as TextView).text = "Session list  ·  4"

        val width = 720
        val height = 1280
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        panel.layout(0, 0, width, height)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        panel.draw(Canvas(bitmap))

        val out = File("build/session-list").apply { mkdirs() }.resolve("panel.png")
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertPainted(bitmap)
    }

    @Test
    fun `the right-anchored variant renders too`() {
        // The session panel lives on the left and the assistant on the right; the sheet itself is
        // side-parameterised, so a sign error in the corners or the action bar shows up here.
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val panel = SessionListPanelView(activity, PanelSide.RIGHT)
        panel.list.adapter = SessionListAdapter(activity).apply { submit(sampleRows()) }

        val width = 720
        val height = 1280
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        panel.layout(0, 0, width, height)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        panel.draw(Canvas(bitmap))
        val out = File("build/session-list").apply { mkdirs() }.resolve("panel-right.png")
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertPainted(bitmap)
    }
}
