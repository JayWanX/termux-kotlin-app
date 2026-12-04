package com.termux.app.terminal

import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests for the session panel's structure, routing and lifetime.
 *
 * The redesign put every action on the row it acts on — refresh and close sit beside the name, there is
 * no inline expansion, no overflow popup, and no shadow. What is worth pinning is the routing: one footer
 * button, one title, and rows that report their id when refreshed or closed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SessionListPanelTest {

    /** Rows and callbacks the panel can drive, recorded instead of asserted against a live service. */
    private class Recorder : SessionListPanelController.Listener {
        var clicks = mutableListOf<Int>()                                  // session indexes tapped
        var actions = mutableListOf<Pair<String, SessionRowAction>>()      // (session id, action)
        var newRequested = 0
        var settingsRequested = 0
        var rowsToReturn = listOf(
            SessionRow("a", 1, "main", "idle", null, null, isCurrent = true, isRunning = false, isError = false),
            SessionRow("b", 2, "build", "running", null, null, isCurrent = false, isRunning = true, isError = false),
        )
        var titleToReturn = "Sessions  ·  2"

        var scaleFactor = 1f

        override fun onSessionClicked(index: Int) { clicks.add(index) }
        override fun onRowAction(sessionId: String, action: SessionRowAction) {
            actions.add(sessionId to action)
        }
        override fun onNewSessionRequested() { newRequested++ }
        override fun onOpenSettingsRequested() { settingsRequested++ }
        override fun rows(): List<SessionRow> = rowsToReturn
        override fun title(): String = titleToReturn
    }

    private class Harness {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val container = FrameLayout(activity)
        val recorder = Recorder()

        val controller = SessionListPanelController(activity, container, PanelSide.LEFT, 0).apply {
            listener = recorder
        }

        init {
            activity.addContentView(container, FrameLayout.LayoutParams(-1, -1))
        }
    }

    /** The sheet's children, in the order the panel builds them: title, hint, scroll, footer. */
    private fun panelView(activity: AppCompatActivity, side: PanelSide = PanelSide.LEFT) =
        SessionListPanelView(activity, side)

    /** Rows live in the scroll view's container, after the empty-state label at index 0. */
    private fun rowsOf(panel: SessionListPanelView): List<View> {
        val scroll = panel.children().filterIsInstance<ScrollView>().first()
        val stack = scroll.getChildAt(0) as LinearLayout
        return (1 until stack.childCount).map { stack.getChildAt(it) }
    }

    private fun SessionListPanelView.children(): List<View> =
        (0 until childCount).map { getChildAt(it) }

    /** The button inside [row] whose content description is [description], e.g. "Refresh". */
    private fun actionOf(row: View, description: String): View {
        val found = collectViews(row).firstOrNull { it.contentDescription?.toString() == description }
        assertNotNull("no control labelled \"$description\" in the row", found)
        return found!!
    }

    private fun collectViews(view: View): List<View> = buildList {
        add(view)
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) addAll(collectViews(view.getChildAt(i)))
        }
    }

    // ---- structure

    @Test
    fun `the sheet hosts no popup window and no list widget`() {
        val h = Harness()
        h.controller.show()
        val panel = h.controller.panelView()
        val names = collectClassNames(panel)
        assertTrue("the sheet must not host a popup: $names", names.none { it.contains("Popup", ignoreCase = true) })
        assertTrue("the rows are stacked, not recycled: $names", names.none { it.endsWith("ListView") })
    }

    private fun collectClassNames(view: View): List<String> = buildList {
        add(view.javaClass.name)
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) addAll(collectClassNames(view.getChildAt(i)))
        }
    }

    @Test
    fun `the header carries the title, settings and a collapse control`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        panel.submit(listOf(SessionRow("a", 1, "main", "idle", null, null, true, false, false)))
        panel.setTitle("Sessions  ·  1")

        val header = panel.children().first() as LinearLayout
        val title = header.getChildAt(0) as TextView
        assertEquals("Sessions  ·  1", title.text.toString())

        // The collapse control is what actually puts the sheet away. Hiding used to depend entirely on a
        // swipe that a user has no way to discover — and its glyph was an X, which said "destroy" about a
        // panel that is one swipe away from coming back.
        val collapse = header.getChildAt(2)
        assertEquals("Collapse panel", collapse.contentDescription)
        var collapsed = false
        panel.onDismissRequest = { collapsed = true }
        collapse.performClick()
        assertTrue("the collapse control must hide the panel", collapsed)
    }

    @Test
    fun `the header offers a way into settings`() {
        // Settings must be reachable from chrome the toolbar cannot turn off. The toolbar's MORE key used
        // to be the only touch entry, and "show toolbar" is itself a setting — switching it off stranded
        // the user with no way back to the switch.
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        var opened = 0
        panel.onOpenSettings = { opened++ }

        val header = panel.children().first() as LinearLayout
        val settings = header.getChildAt(1)
        assertEquals("Settings", settings.contentDescription)
        assertEquals(View.VISIBLE, settings.visibility)

        settings.performClick()
        assertEquals("the header control must open settings", 1, opened)
    }

    @Test
    fun `an unwired panel hides the settings control instead of showing a dead one`() {
        // A button that is present and inert is worse than an absent one: it claims a capability.
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        val header = panel.children().first() as LinearLayout
        assertEquals(View.GONE, header.getChildAt(1).visibility)

        panel.onOpenSettings = { }
        assertEquals(View.VISIBLE, header.getChildAt(1).visibility)
    }

    @Test
    fun `the header title is left-aligned beside the close button`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        val header = panel.children().first() as LinearLayout
        val title = header.getChildAt(0) as TextView
        // Left, not centred: the X now occupies the trailing edge, and a centred title with a button
        // beside it reads as misaligned rather than balanced.
        assertEquals(Gravity.START or Gravity.CENTER_VERTICAL, title.gravity)
    }

    @Test
    fun `the footer holds one filled primary button`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        val footer = panel.children().last() as LinearLayout
        assertEquals(1, footer.childCount)
        val new = footer.getChildAt(0)
        assertEquals("New session", new.contentDescription)
        assertTrue("the primary button must be filled, not bare text", new.background != null)
        assertTrue(
            "the button should carry an icon and a label",
            (new as LinearLayout).childCount == 2 && new.getChildAt(1) is TextView,
        )
    }

    // ---- routing

    @Test
    fun `tapping a row reports its position and keeps the panel open`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        val clicked = mutableListOf<Int>()
        panel.onSessionClick = { clicked.add(it) }
        panel.submit(
            listOf(
                SessionRow("a", 1, "main", "idle", null, null, true, false, false),
                SessionRow("b", 2, "build", "idle", null, null, false, false, false),
            ),
        )

        (rowsOf(panel)[1] as LinearLayout).getChildAt(0).performClick()
        assertEquals(listOf(1), clicked)
    }

    @Test
    fun `a row's actions are hidden until it is expanded`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        panel.submit(listOf(
            SessionRow("b", 1, "build", "idle", null, null, false, false, false),
            SessionRow("c", 2, "other", "idle", null, null, false, false, false),
        ))
        val row = rowsOf(panel)[0] as SessionRowView
        // The strip exists but is collapsed: toggling flips a visibility rather than rebuilding the
        // row, which is what keeps the reveal from flashing.
        assertEquals(View.GONE, row.actionsBar.visibility)

        panel.toggleExpanded("b")
        val expanded = rowsOf(panel)[0] as SessionRowView
        assertEquals(View.VISIBLE, expanded.actionsBar.visibility)
    }

    @Test
    fun `expanding one row collapses the other`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        panel.submit(listOf(
            SessionRow("b", 1, "build", "idle", null, null, false, false, false),
            SessionRow("c", 2, "other", "idle", null, null, false, false, false),
        ))
        panel.toggleExpanded("b")
        panel.toggleExpanded("c")

        assertEquals("c", panel.expandedRowId)
        assertEquals(View.GONE, (rowsOf(panel)[0] as SessionRowView).actionsBar.visibility)
        assertEquals(View.VISIBLE, (rowsOf(panel)[1] as SessionRowView).actionsBar.visibility)
    }

    @Test
    fun `toggling the same row twice collapses it again`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        panel.submit(listOf(SessionRow("b", 1, "build", "idle", null, null, false, false, false)))
        panel.toggleExpanded("b")
        assertEquals("b", panel.expandedRowId)
        panel.toggleExpanded("b")
        assertNull(panel.expandedRowId)
    }

    @Test
    fun `long-pressing a row expands it`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        panel.submit(listOf(SessionRow("b", 1, "build", "idle", null, null, false, false, false)))
        val summary = (rowsOf(panel)[0] as LinearLayout).getChildAt(0)
        assertTrue("the summary must handle long-press", summary.performLongClick())
        assertEquals("b", panel.expandedRowId)
    }

    @Test
    fun `refreshing a row reports its id and action`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        val got = mutableListOf<Pair<String, SessionRowAction>>()
        panel.onRowAction = { id, action -> got.add(id to action) }
        panel.submit(listOf(
            SessionRow("b", 1, "gone", "exit 1", null, null, false, false, true),
            SessionRow("c", 2, "other", "idle", null, null, false, false, false),
        ))
        panel.toggleExpanded("b")
        // Found by their label rather than by child index: the row's internal layout is an
        // implementation detail, the label is what tells the user which action the button performs.
        actionOf(rowsOf(panel)[0], "Restart").performClick()
        assertEquals(listOf("b" to SessionRowAction.REFRESH), got)
    }

    @Test
    fun `finishing a live row reports its id`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        val got = mutableListOf<Pair<String, SessionRowAction>>()
        panel.onRowAction = { id, action -> got.add(id to action) }
        panel.submit(listOf(
            SessionRow("b", 1, "build", "running", null, null, false, true, false),
            SessionRow("c", 2, "other", "idle", null, null, false, false, false),
        ))
        panel.toggleExpanded("b")
        actionOf(rowsOf(panel)[0], "Finish").performClick()
        assertEquals(listOf("b" to SessionRowAction.FINISH), got)
    }

    @Test
    fun `a dead row offers remove, not finish`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        panel.submit(listOf(
            SessionRow("b", 1, "gone", "exit 1", null, null, false, false, true),
            SessionRow("c", 2, "other", "idle", null, null, false, false, false),
        ))
        panel.toggleExpanded("b")
        val labels = collectViews(rowsOf(panel)[0])
            .mapNotNull { it.contentDescription?.toString() }
        assertTrue("a dead row must be removable: $labels", "Remove" in labels)
        assertFalse("a dead row has nothing to finish: $labels", "Finish" in labels)
    }

    @Test
    fun `the only session offers no remove`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        panel.submit(listOf(SessionRow("b", 1, "gone", "exit 1", null, null, false, false, true)))
        panel.toggleExpanded("b")
        val labels = collectViews(rowsOf(panel)[0])
            .mapNotNull { it.contentDescription?.toString() }
        assertFalse("closing the last session would leave an empty panel: $labels", "Remove" in labels)
    }

    // ---- lifetime

    @Test
    fun `show makes both the scrim and the sheet visible`() {
        val h = Harness()
        assertEquals(View.GONE, h.container.visibility)
        h.controller.show()
        assertEquals("the scrim must be visible", View.VISIBLE, h.container.visibility)
        assertEquals("the sheet must be visible", View.VISIBLE, h.controller.panelView().visibility)
        assertTrue(h.controller.isVisible())
    }

    @Test
    fun `the scrim colour is translucent, neither clear nor opaque`() {
        // Derived from the terminal palette now, not read from a colour resource: a fixed scrim was a
        // grey film over a light terminal.
        val alpha = android.graphics.Color.alpha(TerminalPalette.scrim(TerminalPalette.fallback))
        assertTrue("scrim alpha was $alpha", alpha in 1..254)
    }

    @Test
    fun `a light terminal gets a lighter scrim than a dark one`() {
        val dark = android.graphics.Color.alpha(TerminalPalette.scrim(TerminalPalette.darkPalette()))
        val light = android.graphics.Color.alpha(
            TerminalPalette.scrim(TerminalPalette.fromBackground(0xFFFFFFFFL)),
        )
        assertTrue("dark=$dark light=$light", light < dark)
    }

    @Test
    fun `the scrim starts clear so a hidden container cannot dim anything`() {
        val h = Harness()
        assertEquals(0, h.container.background?.alpha ?: -1)
    }

    @Test
    fun `tapping the scrim hides the panel`() {
        val h = Harness()
        h.controller.show()
        h.container.performClick()
        assertFalse(h.controller.isVisible())
    }

    @Test
    fun `hiding clears the panel`() {
        val h = Harness()
        h.controller.show()
        h.controller.hide()
        assertFalse(h.controller.isVisible())
        assertEquals(View.GONE, h.container.visibility)
    }

    @Test
    fun `toggling twice returns to hidden`() {
        val h = Harness()
        h.controller.toggle()
        assertTrue(h.controller.isVisible())
        h.controller.toggle()
        assertFalse(h.controller.isVisible())
    }

    @Test
    fun `show binds the rows and the title`() {
        val h = Harness()
        h.controller.show()
        val panel = h.controller.panelView()
        assertEquals(2, panel.rows.size)
        assertEquals("main", panel.rows[0].name)
        val header = panel.children().first() as LinearLayout
        val title = header.getChildAt(0) as TextView
        assertEquals(h.recorder.titleToReturn, title.text.toString())
    }

    @Test
    fun `refresh picks up sessions that appeared while the panel was open`() {
        val h = Harness()
        h.controller.show()
        h.recorder.rowsToReturn = h.recorder.rowsToReturn + SessionRow(
            "c", 3, "edit", "idle", null, null, false, false, false,
        )
        h.controller.refresh()
        assertEquals(3, h.controller.panelView().rows.size)
    }

    @Test
    fun `the primary button creates a session without closing the panel`() {
        val h = Harness()
        h.controller.show()
        val footer = h.controller.panelView().children().last() as LinearLayout
        footer.getChildAt(0).performClick()
        assertEquals(1, h.recorder.newRequested)
        assertTrue(h.controller.isVisible())
    }

    @Test
    fun `dispose detaches the sheet`() {
        val h = Harness()
        h.controller.show()
        assertTrue(h.container.childCount > 0)
        h.controller.dispose()
        assertEquals(0, h.container.childCount)
    }

    // ---- edge gesture (unchanged by the redesign, still worth pinning)

    @Test
    fun `the left edge is measured from the left`() {
        val h = Harness()
        val density = h.activity.resources.displayMetrics.density
        val zone = SessionListPanelController.EDGE_ZONE_DP * density
        assertTrue(h.controller.wantsEdgeGesture(4f, 1080))
        assertTrue(h.controller.wantsEdgeGesture(zone - 1f, 1080))
        assertFalse(h.controller.wantsEdgeGesture(zone + 1f, 1080))
        assertFalse(h.controller.wantsEdgeGesture(1076f, 1080))
    }

    @Test
    fun `the edge exclusion matches the accepted zone`() {
        val h = Harness()
        val density = h.activity.resources.displayMetrics.density
        assertEquals(
            SessionListPanelController.EDGE_ZONE_DP * density,
            h.controller.edgeExclusionWidth().toFloat(),
            1f,
        )
    }
}

/**
 * Tests for the dismiss drag inside the panel.
 *
 * The sheet watches the touch stream rather than stealing it, so the rules worth pinning are the direction
 * sign and the cooldown after opening: the panel appears under a finger that is still moving, and a gesture
 * that closes it again reads as "it opened and left on its own".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SessionListPanelDismissTest {

    private fun activity() = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()

    private fun panel(side: PanelSide = PanelSide.LEFT): Pair<SessionListPanelView, MutableList<Unit>> {
        val view = SessionListPanelView(activity(), side)
        val requests = mutableListOf<Unit>()
        view.onDismissRequest = { requests.add(Unit) }
        return view to requests
    }

    private fun drag(view: SessionListPanelView, fromX: Float, fromY: Float, toX: Float, toY: Float) {
        view.dispatchTouchEvent(MotionEvent.obtain(0, 10, MotionEvent.ACTION_DOWN, fromX, fromY, 0))
        view.dispatchTouchEvent(MotionEvent.obtain(0, 20, MotionEvent.ACTION_MOVE, (fromX + toX) / 2, (fromY + toY) / 2, 0))
        view.dispatchTouchEvent(MotionEvent.obtain(0, 30, MotionEvent.ACTION_MOVE, toX, toY, 0))
        view.dispatchTouchEvent(MotionEvent.obtain(0, 40, MotionEvent.ACTION_UP, toX, toY, 0))
    }

    @Test
    fun `a left panel dismisses on a leftward drag`() {
        val (view, requests) = panel()
        drag(view, 300f, 400f, 180f, 400f)
        assertEquals(1, requests.size)
    }

    @Test
    fun `a left panel does not dismiss on a rightward drag`() {
        val (view, requests) = panel()
        drag(view, 180f, 400f, 300f, 400f)
        assertTrue("dragging further into the screen must not close it", requests.isEmpty())
    }

    @Test
    fun `a right panel dismisses on a rightward drag`() {
        val (view, requests) = panel(PanelSide.RIGHT)
        drag(view, 300f, 400f, 420f, 400f)
        assertEquals(1, requests.size)
    }

    @Test
    fun `a diagonal drag through the list does not dismiss`() {
        val (view, requests) = panel()
        drag(view, 300f, 400f, 220f, 560f)
        assertTrue("a scroll must not close the panel", requests.isEmpty())
    }

    @Test
    fun `a tap does not dismiss`() {
        val (view, requests) = panel()
        view.dispatchTouchEvent(MotionEvent.obtain(0, 10, MotionEvent.ACTION_DOWN, 300f, 400f, 0))
        view.dispatchTouchEvent(MotionEvent.obtain(0, 40, MotionEvent.ACTION_UP, 301f, 400f, 0))
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `the dismiss gesture is ignored until the panel is ready`() {
        val (view, requests) = panel()
        view.canDismiss = { false }
        drag(view, 300f, 400f, 100f, 400f)
        assertTrue("a drag during the opening cooldown must not close it", requests.isEmpty())

        view.canDismiss = { true }
        drag(view, 300f, 400f, 100f, 400f)
        assertEquals(1, requests.size)
    }
}
