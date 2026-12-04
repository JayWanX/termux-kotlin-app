package com.termux.app.ai

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Tests for the `~` abbreviation used in tool rows.
 *
 * This exists because the row is one line on a ~148dp panel: the spelled-out home prefix is 28 characters
 * of "somewhere under home" that push the identifying part of the path out of view. The edge cases matter
 * more than the happy path — a wrong abbreviation is worse than none, because `~work/x` would name a
 * directory that does not exist.
 */
class PathDisplayTest {

    private val home = "/data/data/com.termux/files/home"

    @Test
    fun `a path under home is folded`() {
        assertEquals("~/scripts/ofm.sh", PathDisplay.abbreviate("$home/scripts/ofm.sh", home))
    }

    @Test
    fun `home itself is a tilde`() {
        assertEquals("~", PathDisplay.abbreviate(home, home))
    }

    @Test
    fun `a sibling directory that merely shares the prefix is left alone`() {
        // The bug this prevents: `/…/homework/x` rendering as `~work/x`, naming a path that never existed.
        assertEquals(
            "/data/data/com.termux/files/homework/x",
            PathDisplay.abbreviate("/data/data/com.termux/files/homework/x", home),
        )
    }

    @Test
    fun `a path outside home is unchanged`() {
        assertEquals("/tmp/scratch", PathDisplay.abbreviate("/tmp/scratch", home))
        assertEquals("/sdcard/Download", PathDisplay.abbreviate("/sdcard/Download", home))
    }

    @Test
    fun `a trailing slash on home does not double the separator`() {
        assertEquals("~/a", PathDisplay.abbreviate("$home/a", "$home/"))
    }

    @Test
    fun `an empty home leaves the path alone`() {
        // The assistant is not attached to a terminal yet during some tests and early startup.
        assertEquals("/tmp/x", PathDisplay.abbreviate("/tmp/x", ""))
    }

    @Test
    fun `an empty path stays empty`() {
        assertEquals("", PathDisplay.abbreviate("", home))
    }

    @Test
    fun `a deeper nesting keeps the whole tail`() {
        assertEquals(
            "~/a/b/c/d.txt",
            PathDisplay.abbreviate("$home/a/b/c/d.txt", home),
        )
    }
}
