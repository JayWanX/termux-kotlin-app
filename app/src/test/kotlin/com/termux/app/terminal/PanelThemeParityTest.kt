package com.termux.app.terminal

import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import com.termux.shared.terminal.SessionInfo
import com.termux.shared.terminal.TerminalState
import com.termux.shared.theme.TermuxUiColorScheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Pins that the dark and light palettes differ in colour and in nothing else.
 *
 * A theme that changes the layout is a bug that is invisible in code review and obvious to the user the
 * moment they change their terminal theme: the same panel, with the same rows and the same actions, must
 * measure to the same rectangles whichever palette is in use. Only the colours are allowed to differ.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class PanelThemeParityTest {

    private fun rows() = SessionRowBuilder.build(
        sessions = listOf(
            SessionInfo("s1", "~/projects", 100, true, null, "/data/data/com.termux/files/home", false, TerminalState.Idle(1L)),
            SessionInfo("s2", "", 101, true, null, null, false, TerminalState.Busy(0, 0)),
            SessionInfo("s3", "", 102, false, 127, null, false, TerminalState.Dead(127)),
        ),
        names = listOf("main", "build", "crashed"),
        currentIndex = 0,
    )

    /** Every view's bounds and class name, in draw order. */
    private fun geometry(view: View, out: MutableList<String>, depth: Int = 0) {
        out.add("$depth:${view.javaClass.simpleName}:${view.left},${view.top},${view.right},${view.bottom}:${view.visibility}")
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) geometry(view.getChildAt(i), out, depth + 1)
        }
    }

    private fun build(palette: TermuxUiColorScheme.Scheme, expandedId: String?): List<String> {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val panel = SessionListPanelView(activity, PanelSide.LEFT, palette)
        panel.submit(rows())
        panel.setTitle("Sessions  ·  3")
        expandedId?.let { panel.toggleExpanded(it) }
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY),
        )
        panel.layout(0, 0, 720, 1280)
        return buildList { geometry(panel, this) }
    }

    @Test
    fun `both palettes lay the collapsed panel out identically`() {
        assertEquals(build(TermuxUiColorScheme.DARK, null), build(TermuxUiColorScheme.LIGHT, null))
    }

    @Test
    fun `both palettes lay an expanded row out identically`() {
        // The expanded row is the tallest variation: an action strip with different label widths is
        // exactly where a theme could leak into layout through a colour-derived size.
        assertEquals(build(TermuxUiColorScheme.DARK, "s1"), build(TermuxUiColorScheme.LIGHT, "s1"))
    }

    @Test
    fun `both palettes lay a dead row's actions out identically`() {
        assertEquals(build(TermuxUiColorScheme.DARK, "s3"), build(TermuxUiColorScheme.LIGHT, "s3"))
    }
}
