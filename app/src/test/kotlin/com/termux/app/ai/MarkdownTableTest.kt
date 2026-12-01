package com.termux.app.ai

import android.text.Spanned
import io.noties.markwon.Markwon
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.ext.tables.TableRowSpan
import io.noties.markwon.ext.tables.TableSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests that a Markdown table is actually rendered as a table.
 *
 * The reported symptom was "tables do not render": a pipe table came out as raw `| a | b |` lines with
 * the separator row still visible. The cause was that `markwon-ext-tables` was never on the classpath,
 * so table syntax fell through to the paragraph renderer.
 *
 * The assertions are on the spans the plugin produces, not on `toString()`. That is deliberate and was
 * established by inspecting the output: with the plugin, the text content collapses to a bare newline
 * while [TableSpan] and one [TableRowSpan] per row carry the layout, so a text-based assertion reports
 * a *correctly rendered* table as empty. Without the plugin the raw pipes survive in the text instead.
 *
 * The two states are therefore distinguishable exactly two ways, both used below:
 *   - spans present vs absent
 *   - the `|---|` separator surviving in the text vs being consumed
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MarkdownTableTest {

    private val table = """
        | 命令 | 作用 |
        |---|---|
        | start | 启动服务 |
        | stop | 停止服务 |
    """.trimIndent()

    private fun context() = Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity::class.java)
        .setup().get()

    /** The panel's renderer: core plus the table extension. */
    private fun withTables(): Markwon =
        Markwon.builder(context()).usePlugin(TablePlugin.create(context())).build()

    /** Core only, i.e. the configuration that produced the reported bug. */
    private fun withoutTables(): Markwon = Markwon.builder(context()).build()

    @Test
    fun `a pipe table produces table and row spans`() {
        val spanned = withTables().toMarkdown(table)

        val tableSpans = spanned.getSpans(0, spanned.length, TableSpan::class.java)
        val rowSpans = spanned.getSpans(0, spanned.length, TableRowSpan::class.java)

        assertEquals("A table must be marked with one TableSpan", 1, tableSpans.size)
        // Header plus two body rows.
        assertEquals("Each table row must get its own TableRowSpan", 3, rowSpans.size)
    }

    @Test
    fun `without the extension the separator row leaks into the text`() {
        val spanned = withoutTables().toMarkdown(table)

        // This is the bug, pinned: the pipes and dashes stay literal instead of becoming a table.
        assertTrue(
            "Without the table extension the separator must survive, which is the reported symptom",
            spanned.toString().contains("|---"),
        )
        assertEquals(
            "No table structure can exist without the extension",
            0,
            spanned.getSpans(0, spanned.length, TableSpan::class.java).size,
        )
    }

    @Test
    fun `with the extension the separator row is consumed`() {
        val spanned = withTables().toMarkdown(table)

        assertTrue(
            "Once tables are handled the |---| separator must not appear as literal text",
            !spanned.toString().contains("|---"),
        )
    }

    /** A table among prose still gets its spans, so a mixed reply is not a special case. */
    @Test
    fun `a table inside a mixed reply is still parsed as a table`() {
        val markdown = """
            修复说明：

            | 项目 | 状态 |
            |---|---|
            | 启动 | 完成 |
        """.trimIndent()

        val spanned = withTables().toMarkdown(markdown)

        assertEquals(1, spanned.getSpans(0, spanned.length, TableSpan::class.java).size)
        assertEquals(2, spanned.getSpans(0, spanned.length, TableRowSpan::class.java).size)
    }

    /** Two independent tables in one reply each get their own structure. */
    @Test
    fun `two tables in one reply are both parsed`() {
        val markdown = """
            | a | b |
            |---|---|
            | 1 | 2 |

            中间文字

            | c | d |
            |---|---|
            | 3 | 4 |
        """.trimIndent()

        val spanned = withTables().toMarkdown(markdown)

        assertEquals(2, spanned.getSpans(0, spanned.length, TableSpan::class.java).size)
    }

    /** Non-table content is unaffected by adding the plugin. */
    @Test
    fun `plain prose still renders`() {
        val spanned = withTables().toMarkdown("Just an ordinary sentence.")

        assertTrue(spanned.toString().contains("Just an ordinary sentence."))
        assertEquals(0, spanned.getSpans(0, spanned.length, TableSpan::class.java).size)
    }
}
