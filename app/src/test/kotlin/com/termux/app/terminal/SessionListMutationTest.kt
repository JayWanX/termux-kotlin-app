package com.termux.app.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the list arithmetic behind a session restart.
 *
 * Written against the extracted [SessionListOps] rather than the service, because `TermuxSession` can
 * only be constructed by executing a real shell — and the part that was wrong is the index handling, not
 * the process management.
 *
 * The bug these pin: "restart" grew the list and shuffled it, and repeated taps crashed the app at the
 * eight-session cap. Removing a session went through `TermuxSession.finish()`, which declines while the
 * just-killed process is still alive, so the removal was a no-op and the replacement was appended beside
 * the original.
 */
class SessionListMutationTest {

    private fun list(vararg names: String): MutableList<String> = names.toMutableList()

    @Test
    fun `removing by index takes exactly that entry out`() {
        val items = list("first", "second", "third")
        assertEquals("second", SessionListOps.removeAt(items, 1))
        assertEquals(listOf("first", "third"), items)
    }

    @Test
    fun `removing never grows the list`() {
        val items = list("a", "b", "c")
        val before = items.size
        SessionListOps.removeAt(items, 0)
        assertEquals(before - 1, items.size)
    }

    @Test
    fun `removing an out-of-range index is a no-op`() {
        // The row a tap reports may be stale, so an impossible index must not throw.
        val items = list("only")
        assertNull(SessionListOps.removeAt(items, 5))
        assertNull(SessionListOps.removeAt(items, -1))
        assertEquals(listOf("only"), items)
    }

    @Test
    fun `a replacement can be moved back to the position it was removed from`() {
        // This is what keeps a restart from reordering the panel.
        val items = list("first", "second", "third")
        SessionListOps.removeAt(items, 1)
        items.add("second")
        SessionListOps.moveTo(items, "second", 1)
        assertEquals(listOf("first", "second", "third"), items)
    }

    @Test
    fun `moving does not duplicate or drop an entry`() {
        val items = list("a", "b")
        SessionListOps.moveTo(items, "a", 1)
        assertEquals(listOf("b", "a"), items)
        assertEquals("a move must not change the length", 2, items.size)
    }

    @Test
    fun `moving to the position it already occupies changes nothing`() {
        val items = list("a", "b")
        SessionListOps.moveTo(items, "b", 1)
        assertEquals(listOf("a", "b"), items)
    }

    @Test
    fun `moving an item that is not in the list is a no-op`() {
        val items = list("a", "b")
        SessionListOps.moveTo(items, "ghost", 0)
        assertEquals(listOf("a", "b"), items)
    }

    @Test
    fun `a move target past the end is clamped rather than throwing`() {
        val items = list("a", "b", "c")
        SessionListOps.moveTo(items, "a", 99)
        assertEquals(listOf("b", "c", "a"), items)
    }

    @Test
    fun `repeated restarts keep the list the same length`() {
        // The reported crash: enough taps to hit MAX_SESSIONS, after which creating another session
        // throws up a dialog the restart path never expected.
        val items = list("s0", "s1", "s2")
        repeat(20) { round ->
            val index = round % 3
            val name = SessionListOps.removeAt(items, index)
            items.add(name!!)
            SessionListOps.moveTo(items, name, index)
        }
        assertEquals("restarting must not accumulate sessions", 3, items.size)
    }

    @Test
    fun `restarting preserves the order of every other row`() {
        val items = list("s0", "s1", "s2", "s3")
        val index = 1
        val name = SessionListOps.removeAt(items, index)
        items.add(name!!)
        SessionListOps.moveTo(items, name, index)

        assertEquals(listOf("s0", "s1", "s2", "s3"), items)
    }

    @Test
    fun `restarting the last row does not append beyond the end`() {
        val items = list("a", "b", "c")
        val index = items.lastIndex
        val name = SessionListOps.removeAt(items, index)
        items.add(name!!)
        SessionListOps.moveTo(items, name, index)
        assertEquals(listOf("a", "b", "c"), items)
    }

    @Test
    fun `restarting the first row does not push the others down`() {
        val items = list("a", "b", "c")
        val name = SessionListOps.removeAt(items, 0)
        items.add(name!!)
        SessionListOps.moveTo(items, name, 0)
        assertEquals("b", items[1])
        assertEquals(listOf("a", "b", "c"), items)
        assertTrue("the replacement must be first", items[0] == name)
    }

    @Test
    fun `a session removed for a restart can be put back at its old position`() {
        // A failed restart drops the old session before trying to create the replacement. If creating it
        // then fails, the list must not silently lose a row.
        val items = list("a", "b", "c")
        val removed = SessionListOps.removeAt(items, 1)
        assertNotNull(removed)

        items.add(1, removed!!)

        assertEquals(listOf("a", "b", "c"), items)
    }

    @Test
    fun `re-inserting is clamped rather than throwing`() {
        val items = list("a")
        items.add(99.coerceIn(0, 1), "b")
        assertEquals(listOf("a", "b"), items)
    }
}
