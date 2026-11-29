package com.termux.app.terminal

import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests for the session panel's structure, expansion rules and lifetime.
 *
 * The panel used to be a dialog with a three-button bar and a five-entry "More" popup, and a session could
 * only be renamed by a long-press nothing advertised. The redesign moved every action to a level that
 * matches what it acts on, so what is worth pinning is the routing: one row open at a time, the expansion
 * following the session rather than the slot, and no popup window anywhere.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SessionListPanelTest {

    /** Rows and callbacks the panel can drive, recorded instead of asserted against a live service. */
    private class Recorder : SessionListPanelController.Listener {
        var clicks = mutableListOf<Int>()
        var rowActions = mutableListOf<Pair<SessionRowAction, String>>()
        var panelActions = mutableListOf<SessionPanelAction>()
        var newRequested = 0
        var firstOpen = true
        var markUsedCount = 0
        var rowsToReturn = listOf(
            SessionRow("a", 1, "main", "idle", null, null, isCurrent = true, isRunning = false, isError = false),
            SessionRow("b", 2, "build", "running", null, null, isCurrent = false, isRunning = true, isError = false),
        )
        var titleToReturn = "Sessions  ·  2"

        override fun onSessionClicked(index: Int) { clicks.add(index) }
        override fun onRowAction(action: SessionRowAction, sessionId: String) { rowActions.add(action to sessionId) }
        override fun onPanelAction(action: SessionPanelAction) { panelActions.add(action) }
        override fun onNewSessionRequested() { newRequested++ }
        override fun rows(): List<SessionRow> = rowsToReturn
        override fun title(): String = titleToReturn
        override fun isFirstOpen(): Boolean = firstOpen
        override fun markUsed() { markUsedCount++; firstOpen = false }
    }

    private class Harness {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val container = FrameLayout(activity)
        val recorder = Recorder()

        /**
         * A zero sheet width keeps hide() synchronous: the animated path defers the collapse to an
         * end-action, which is what the production animation does and not what these assertions are about.
         */
        val controller = SessionListPanelController(activity, container, PanelSide.LEFT, 0).apply {
            listener = recorder
        }

        init {
            activity.addContentView(container, FrameLayout.LayoutParams(-1, -1))
        }
    }

    /** The sheet's children, in the order the panel builds them. */
    private fun panelView(activity: AppCompatActivity, side: PanelSide = PanelSide.LEFT) =
        SessionListPanelView(activity, side)

    /** Rows live in the scroll view's container, after the empty-state label at index 0. */
    private fun rowsOf(panel: SessionListPanelView): List<View> {
        val scroll = panel.children().filterIsInstance<ScrollView>().first()
        val stack = scroll.getChildAt(0) as LinearLayout
        return (1 until stack.childCount).map { stack.getChildAt(it) }
    }

    /** The expansion strip of a row: its last child. */
    private fun actionsOf(row: View): LinearLayout = (row as LinearLayout).getChildAt(row.childCount - 1) as LinearLayout

    /** The header overflow's strip, the second child of the sheet. */
    private fun headerActionsOf(panel: SessionListPanelView): LinearLayout = panel.children()[1] as LinearLayout

    private fun SessionListPanelView.children(): List<View> =
        (0 until childCount).map { getChildAt(it) }

    /** Labels of the buttons inside an expansion strip, in order. */
    private fun labelsOf(bar: LinearLayout): List<String> =
        (0 until bar.childCount).map { (bar.getChildAt(it) as TextView).text.toString() }

    // ---- structure

    @Test
    fun `the sheet hosts no popup window and no list widget`() {
        // The whole point of the redesign: a popup is a separate window with elevation, and its shadow
        // straddled the panel edge. The ListView went for the same reason — an inline expansion inside it
        // needs multiple view types and a position map that breaks on insert.
        val h = Harness()
        h.controller.show()
        val panel = h.controller.panelView()
        val names = collectClassNames(panel)
        assertTrue(
            "the sheet must not host a popup: $names",
            names.none { it.contains("Popup", ignoreCase = true) },
        )
        assertTrue(
            "the rows are stacked, not recycled: $names",
            names.none { it.endsWith("ListView") },
        )
    }

    private fun collectClassNames(view: View): List<String> = buildList {
        add(view.javaClass.name)
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) addAll(collectClassNames(view.getChildAt(i)))
        }
    }

    @Test
    fun `the header carries the title and two icon buttons`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        panel.submit(listOf(SessionRow("a", 1, "main", "idle", null, null, true, false, false)))
        panel.setTitle("Sessions  ·  1")

        val header = panel.children().first() as LinearLayout
        assertEquals("Sessions  ·  1", (header.getChildAt(0) as TextView).text)
        assertEquals(3, header.childCount)
        assertEquals(View.VISIBLE, header.visibility)
    }

    @Test
    fun `the footer holds one filled primary button`() {
        // The bar this replaces had three text buttons of equal weight, so nothing said which action was
        // the one usually wanted.
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        val footer = panel.children().last() as LinearLayout
        assertEquals(1, footer.childCount)
        val new = footer.getChildAt(0)
        assertEquals("New session", new.contentDescription)
        assertTrue("the primary button must be filled, not bare text", new.background != null)
        // The plus icon is what makes it findable without reading, so it has to be there.
        assertTrue(
            "the button should carry an icon and a label",
            (new as LinearLayout).childCount == 2 && new.getChildAt(1) is TextView,
        )
    }

    // ---- expansion rules

    @Test
    fun `opening a row's actions shows rename and finish`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        panel.submit(listOf(SessionRow("a", 1, "main", "idle", null, null, false, false, false)))
        panel.toggleRow("a")

        val bar = actionsOf(rowsOf(panel)[0])
        assertEquals(View.VISIBLE, bar.visibility)
        assertEquals(2, bar.childCount)
        // The exact labels, because "what the row offers" is the design: an extra or renamed entry is a
        // change to it, not an implementation detail.
        assertEquals(listOf("Rename", "Finish"), labelsOf(bar))
    }

    @Test
    fun `only one row is open at a time`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        panel.submit(
            listOf(
                SessionRow("a", 1, "main", "idle", null, null, false, false, false),
                SessionRow("b", 2, "build", "idle", null, null, false, false, false),
            ),
        )
        panel.toggleRow("a")
        panel.toggleRow("b")

        assertEquals("b", panel.expandedRowId)
        assertEquals(View.GONE, actionsOf(rowsOf(panel)[0]).visibility)
        assertEquals(View.VISIBLE, actionsOf(rowsOf(panel)[1]).visibility)
    }

    @Test
    fun `toggling the same row closes it`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        panel.submit(listOf(SessionRow("a", 1, "main", "idle", null, null, false, false, false)))
        panel.toggleRow("a")
        panel.toggleRow("a")
        assertEquals(null, panel.expandedRowId)
        assertEquals(View.GONE, actionsOf(rowsOf(panel)[0]).visibility)
    }

    @Test
    fun `opening a row closes the header overflow and vice versa`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        panel.submit(
            listOf(
                SessionRow("a", 1, "main", "idle", null, null, false, false, false),
                SessionRow("b", 2, "build", "idle", null, null, false, false, false),
            ),
        )

        panel.toggleHeader()
        assertTrue(panel.headerExpanded)
        panel.toggleRow("a")
        assertFalse("a row and the overflow cannot both be open", panel.headerExpanded)

        panel.toggleHeader()
        assertEquals("the row closes instead", null, panel.expandedRowId)
    }

    @Test
    fun `the expansion follows the session, not the position`() {
        // The panel stays open while sessions come and go. A position-based expansion would move onto
        // whichever session landed in that slot after an insert.
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        panel.submit(
            listOf(
                SessionRow("a", 1, "main", "idle", null, null, false, false, false),
                SessionRow("b", 2, "build", "idle", null, null, false, false, false),
            ),
        )
        panel.toggleRow("b")

        panel.submit(
            listOf(
                SessionRow("z", 1, "fresh", "idle", null, null, false, false, false),
                SessionRow("a", 2, "main", "idle", null, null, false, false, false),
                SessionRow("b", 3, "build", "idle", null, null, false, false, false),
            ),
        )

        assertEquals("b", panel.expandedRowId)
        val rows = rowsOf(panel)
        assertEquals(3, rows.size)
        assertEquals(View.VISIBLE, actionsOf(rows[2]).visibility)
        assertEquals(View.GONE, actionsOf(rows[0]).visibility)
    }

    @Test
    fun `a vanished session drops the expansion instead of moving it`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        panel.submit(
            listOf(
                SessionRow("a", 1, "main", "idle", null, null, false, false, false),
                SessionRow("b", 2, "build", "idle", null, null, false, false, false),
            ),
        )
        panel.toggleRow("b")
        panel.submit(listOf(SessionRow("a", 1, "main", "idle", null, null, false, false, false)))
        assertEquals(null, panel.expandedRowId)
    }

    @Test
    fun `the header overflow offers only templates with a single session`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        panel.submit(listOf(SessionRow("a", 1, "main", "idle", null, null, false, false, false)))
        panel.toggleHeader()
        assertEquals(1, headerActionsOf(panel).childCount)
    }

    @Test
    fun `the header overflow gains both bulk actions with more than one session`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        panel.submit(
            listOf(
                SessionRow("a", 1, "main", "idle", null, null, false, false, false),
                SessionRow("b", 2, "build", "idle", null, null, false, false, false),
            ),
        )
        panel.toggleHeader()
        val bar = headerActionsOf(panel)
        assertEquals(3, bar.childCount)
        assertEquals(View.VISIBLE, bar.visibility)
        assertEquals(
            listOf("New from template", "Finish other sessions", "Finish all sessions"),
            labelsOf(bar),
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
    fun `a row action reports the session id`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        val got = mutableListOf<Pair<SessionRowAction, String>>()
        panel.onRowAction = { a, id -> got.add(a to id) }
        panel.submit(listOf(
            SessionRow("b", 1, "gone", "exit 1", null, null, false, false, true),
            SessionRow("c", 2, "other", "idle", null, null, false, false, false),
        ))
        panel.toggleRow("b")

        // Two sessions means isOnlySession is false, so a dead row offers both rename and remove;
        // remove is the second button.
        actionsOf(rowsOf(panel)[0]).getChildAt(1).let { (it as TextView).performClick() }
        assertEquals(1, got.size)
        assertEquals(SessionRowAction.REMOVE, got[0].first)
        assertEquals("b", got[0].second)
    }

    @Test
    fun `a header action closes the overflow before firing`() {
        val panel = panelView(
            Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        )
        val order = mutableListOf<String>()
        panel.onPanelAction = { order.add("action:$it") }
        panel.submit(
            listOf(
                SessionRow("a", 1, "main", "idle", null, null, false, false, false),
                SessionRow("b", 2, "build", "idle", null, null, false, false, false),
            ),
        )
        panel.toggleHeader()
        val bar = headerActionsOf(panel)
        bar.getChildAt(0).let { (it as TextView).performClick() }
        assertFalse(panel.headerExpanded)
        assertEquals(listOf("action:NEW_FROM_TEMPLATE"), order)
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
        // The design decision lives in the resource: clear would show no dim at all, opaque would hide the
        // terminal the panel exists to be read against. Asserted on the colour rather than on the live
        // drawable, whose alpha is what the fade animator is driving.
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val alpha = android.graphics.Color.alpha(
            androidx.core.content.ContextCompat.getColor(activity, com.termux.R.color.panel_scrim),
        )
        assertTrue("scrim alpha was $alpha", alpha in 1..254)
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
    fun `hiding collapses the panel and clears any expansion`() {
        val h = Harness()
        h.controller.show()
        h.controller.panelView().toggleRow("a")
        h.controller.hide()
        assertFalse(h.controller.isVisible())
        assertEquals(View.GONE, h.container.visibility)
        assertEquals(null, h.controller.panelView().expandedRowId)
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
        val title = (panel.children().first() as LinearLayout).getChildAt(0) as TextView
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
    fun `the hint shows on first open and never again`() {
        val h = Harness()
        h.controller.show()
        val hint = { h.controller.panelView().children()[2] }
        assertEquals(View.VISIBLE, hint().visibility)

        // Any interaction retires it, and immediately rather than on the next refresh: waiting for a
        // session change would leave it up through the very visit that taught the user the gesture.
        (rowsOf(h.controller.panelView())[0] as LinearLayout).getChildAt(0).performClick()
        assertEquals(View.GONE, hint().visibility)
        assertEquals(1, h.recorder.markUsedCount)

        h.controller.refresh()
        assertEquals(View.GONE, hint().visibility)
        assertEquals("used once is enough", 1, h.recorder.markUsedCount)
    }

    @Test
    fun `tapping a row marks the panel used`() {
        val h = Harness()
        h.controller.show()
        (rowsOf(h.controller.panelView())[0] as LinearLayout).getChildAt(0).performClick()
        assertEquals(1, h.recorder.markUsedCount)
        assertEquals(listOf(0), h.recorder.clicks)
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
    fun `the header close button hides the panel`() {
        val h = Harness()
        h.controller.show()
        val header = h.controller.panelView().children().first() as LinearLayout
        header.getChildAt(2).performClick()
        assertFalse(h.controller.isVisible())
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
