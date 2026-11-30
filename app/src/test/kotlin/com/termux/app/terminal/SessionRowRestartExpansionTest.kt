package com.termux.app.terminal

import com.termux.shared.theme.TermuxUiColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import androidx.appcompat.app.AppCompatActivity

/**
 * Tests that a restarted session keeps its row's actions usable.
 *
 * The reported symptom: after restarting a session, tapping "Finish" on that row did nothing until the
 * panel was closed and reopened.
 *
 * The cause is that a restart builds a *new* `TerminalSession`, and a row is identified by its handle.
 * The panel remembered the old handle as the expanded row; on the next refresh no row matched it, so the
 * actions collapsed. Reopening the panel rebuilt that state from scratch, which is why it appeared to
 * fix itself.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SessionRowRestartExpansionTest {

    private fun row(id: String, index: Int, name: String = "s$index") = SessionRow(
        id = id,
        index = index,
        name = name,
        statusLabel = "idle",
        title = null,
        cwd = null,
        isCurrent = false,
        isRunning = false,
        isError = false,
        isAltBuffer = false,
    )

    private fun panel(): SessionListPanelView {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        return SessionListPanelView(activity, PanelSide.LEFT, TermuxUiColorScheme.DARK)
    }

    @Test
    fun `a restarted row keeps its expansion`() {
        val panel = panel()
        panel.submit(listOf(row("old", 1), row("b", 2)))
        panel.toggleExpanded("old")
        assertEquals("old", panel.expandedRowId)

        // The restart replaced the session at position 0 with one having a new handle.
        panel.submit(listOf(row("new", 1), row("b", 2)), keepExpandedFor = "old")

        assertEquals(
            "the expansion must follow the replacement, or its actions become unreachable",
            "new",
            panel.expandedRowId,
        )
    }

    @Test
    fun `the expansion does not jump to a different session`() {
        // Following by position, not by "the last row" or "the first row": only the one that was
        // restarted should stay open.
        val panel = panel()
        panel.submit(listOf(row("a", 1), row("old", 2), row("c", 3)))
        panel.toggleExpanded("old")

        panel.submit(listOf(row("a", 1), row("new", 2), row("c", 3)), keepExpandedFor = "old")

        assertEquals("new", panel.expandedRowId)
    }

    @Test
    fun `a restart while a different row is expanded leaves that other row alone`() {
        val panel = panel()
        panel.submit(listOf(row("a", 1), row("b", 2)))
        panel.toggleExpanded("b")

        // Row 0 was restarted; row 1 was not.
        panel.submit(listOf(row("newA", 1), row("b", 2)), keepExpandedFor = "a")

        assertEquals("b", panel.expandedRowId)
    }

    @Test
    fun `without a hint a vanished row still collapses`() {
        // The ordinary case: a session was finished, so its row is gone and its actions must not linger
        // attached to whatever row slides into that index.
        val panel = panel()
        panel.submit(listOf(row("a", 1), row("b", 2)))
        panel.toggleExpanded("a")

        panel.submit(listOf(row("b", 2)))

        assertNull(panel.expandedRowId)
    }

    @Test
    fun `a restart that removes the last row does not throw`() {
        // The restarted session may not be replaced — creation can fail. The index then points past the
        // end, and the expansion must simply be dropped.
        val panel = panel()
        panel.submit(listOf(row("only", 1)))
        panel.toggleExpanded("only")

        panel.submit(emptyList(), keepExpandedFor = "only")

        assertNull(panel.expandedRowId)
    }

    @Test
    fun `a repeated restart can be followed more than once`() {
        // Two restarts in a row: each refresh has to accept the handle produced by the previous one,
        // otherwise the second restart loses the expansion again.
        val panel = panel()
        panel.submit(listOf(row("v1", 1)))
        panel.toggleExpanded("v1")

        panel.submit(listOf(row("v2", 1)), keepExpandedFor = "v1")
        assertEquals("v2", panel.expandedRowId)

        panel.submit(listOf(row("v3", 1)), keepExpandedFor = "v2")
        assertEquals("v3", panel.expandedRowId)
    }

    @Test
    fun `the hint is ignored when no row was expanded`() {
        val panel = panel()
        panel.submit(listOf(row("a", 1)))
        assertNull(panel.expandedRowId)

        panel.submit(listOf(row("newA", 1)), keepExpandedFor = "a")

        assertNull("a hint alone must not expand anything", panel.expandedRowId)
    }

    @Test
    fun `a hint for a row that was never expanded is ignored`() {
        val panel = panel()
        panel.submit(listOf(row("a", 1), row("b", 2)))
        panel.toggleExpanded("b")

        panel.submit(listOf(row("newA", 1), row("b", 2)), keepExpandedFor = "a")

        assertEquals("the untouched expansion must survive", "b", panel.expandedRowId)
    }

    @Test
    fun `rows keep their identity across an unrelated refresh`() {
        // A plain state refresh must not disturb an open row.
        val panel = panel()
        panel.submit(listOf(row("a", 1), row("b", 2)))
        panel.toggleExpanded("a")

        panel.submit(listOf(row("a", 1), row("b", 2)))

        assertEquals("a", panel.expandedRowId)
    }

    @Test
    fun `the replacement row is the one that is expanded, not merely the same index`() {
        // Guards against an implementation that expands "index 0" by rebuilding the id from position.
        val panel = panel()
        panel.submit(listOf(row("a", 1), row("b", 2), row("c", 3)))
        panel.toggleExpanded("b")

        panel.submit(listOf(row("a", 1), row("B2", 2), row("c", 3)), keepExpandedFor = "b")

        assertEquals("B2", panel.expandedRowId)
    }
}
