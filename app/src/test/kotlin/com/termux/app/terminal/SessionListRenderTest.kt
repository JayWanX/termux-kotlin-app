package com.termux.app.terminal

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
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
import java.io.File

/**
 * Renders the session panel to PNGs.
 *
 * The redesign is about what the eye can find: refresh and close sit beside every name, the title is
 * centred, and the primary button anchors the bottom. No string assertion describes that, so the sheet is
 * drawn and the result is reviewable without a device.
 *
 * Two states are rendered — with sessions and empty — because a broken layout would otherwise pass
 * unnoticed.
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
        rows: List<SessionRow> = sampleRows(),
        title: String = "Sessions  ·  4",
    ): SessionListPanelView {
        val panel = SessionListPanelView(activity, side)
        panel.submit(rows)
        panel.setTitle(title)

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

    @Test
    fun `renders the panel with its header, rows and primary button`() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val width = 720
        val height = 1280
        render(buildPanel(activity, PanelSide.LEFT, width, height), width, height, "panel.png")
    }

    @Test
    fun `renders the light palette`() {
        // The assistant's panel is rendered light and dark elsewhere; this one was only ever drawn in
        // the dark palette, so a colour that only worked on dark could ship unnoticed on this side.
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val width = 720
        val height = 1280
        val panel = SessionListPanelView(activity, PanelSide.LEFT, TermuxUiColorScheme.LIGHT).apply {
            submit(sampleRows())
            setTitle("Sessions  ·  4")
            measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
            )
            layout(0, 0, width, height)
        }
        val bitmap = render(panel, width, height, "panel-light.png")
        // A light panel must actually be light: the assertion above only proves something was drawn.
        val corner = bitmap.getPixel(4, 4)
        assertTrue(
            "light panel corner was #${Integer.toHexString(corner)}",
            (corner shr 16 and 0xFF) > 200 && (corner and 0xFF) > 200,
        )
    }

    @Test
    fun `the right-anchored variant renders too`() {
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

        val scroll = panel.children().filterIsInstance<android.widget.ScrollView>().first()
        val stack = scroll.getChildAt(0) as LinearLayout
        val empty = stack.getChildAt(0)
        assertTrue("the empty state must be visible", empty.visibility == View.VISIBLE)
    }

    private fun SessionListPanelView.children(): List<View> =
        (0 until childCount).map { getChildAt(it) }
}
