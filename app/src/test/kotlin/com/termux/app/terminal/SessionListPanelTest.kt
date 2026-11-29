package com.termux.app.terminal

import android.view.MotionEvent
import android.widget.FrameLayout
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
 * Tests for the session list panel's mount and lifetime.
 *
 * The panel is an overlay inside the terminal's own layout, and the failure mode this guards is the one
 * the assistant hit first: the view exists in the tree but is never drawn, because the container or the
 * child was left GONE. Both are asserted, along with the refresh path that keeps the list honest while it
 * is open — which the dialog never had to do, since it closed on the switch.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SessionListPanelTest {

    /** Rows and callbacks the panel can drive, recorded instead of asserted against a live service. */
    private class Recorder : SessionListPanelController.Listener {
        var clicks = mutableListOf<Int>()
        var longClicks = mutableListOf<Int>()
        var actions = mutableListOf<SessionListAction>()
        var rowsToReturn = listOf(
            SessionRow(1, "main", "idle", null, null, isCurrent = true, isRunning = false, isError = false),
            SessionRow(2, "build", "running", null, null, isCurrent = false, isRunning = true, isError = false),
        )
        var titleToReturn = "Session list  ·  2"

        override fun onSessionClicked(index: Int) { clicks.add(index) }
        override fun onSessionLongClicked(index: Int): Boolean { longClicks.add(index); return true }
        override fun onAction(action: SessionListAction, anchor: android.view.View) { actions.add(action) }
        override fun rows(): List<SessionRow> = rowsToReturn
        override fun title(): String = titleToReturn
    }

    private class Harness {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val container = FrameLayout(activity)
        val recorder = Recorder()
        val controller = SessionListPanelController(activity, container).apply { listener = recorder }

        init {
            // The container is added by the activity in production; a zero-width container is what the
            // hide path treats as "nothing to animate", which keeps these assertions synchronous.
            activity.addContentView(container, FrameLayout.LayoutParams(-1, -1))
        }
    }

    @Test
    fun `show makes both the container and the sheet visible`() {
        val h = Harness()
        assertFalse(h.container.isShown)
        h.controller.show()
        assertTrue("container must be visible", h.container.visibility == android.view.View.VISIBLE)
        assertTrue("sheet must be visible", h.controller.panelView().visibility == android.view.View.VISIBLE)
        assertTrue(h.controller.isVisible())
    }

    @Test
    fun `hiding an unanimated panel collapses it immediately`() {
        val h = Harness()
        h.controller.show()
        h.controller.hide()
        assertFalse(h.controller.isVisible())
        assertTrue(h.container.visibility == android.view.View.GONE)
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
        val adapter = h.controller.panelView().list.adapter as SessionListAdapter
        assertEquals(2, adapter.count)
        assertEquals("main", adapter.getItem(0).name)
        assertEquals(h.recorder.titleToReturn, (h.controller.panelView().getChildAt(0) as android.widget.TextView).text)
    }

    @Test
    fun `refresh picks up sessions that appeared while the panel was open`() {
        val h = Harness()
        h.controller.show()
        h.recorder.rowsToReturn = h.recorder.rowsToReturn + SessionRow(
            3, "edit", "idle", null, null, isCurrent = false, isRunning = false, isError = false,
        )
        h.controller.refresh()
        assertEquals(3, (h.controller.panelView().list.adapter as SessionListAdapter).count)
    }

    @Test
    fun `dispose detaches the sheet`() {
        val h = Harness()
        h.controller.show()
        assertTrue(h.container.childCount > 0)
        h.controller.dispose()
        assertEquals(0, h.container.childCount)
    }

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
    fun `a left panel opens on a rightward drag only`() {
        val h = Harness()
        val density = h.activity.resources.displayMetrics.density
        val threshold = SessionListPanelController.OPEN_THRESHOLD_DP * density
        assertTrue(h.controller.shouldOpen(threshold + 1f, 0f))
        assertFalse(h.controller.shouldOpen(-(threshold + 1f), 0f))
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
 * The sheet watches the list's own drag rather than stealing it, so the rules worth pinning are the
 * direction sign and the cooldown after opening: the panel appears under a finger that is still moving,
 * and a gesture that closes it again reads as "it opened and left on its own".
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
