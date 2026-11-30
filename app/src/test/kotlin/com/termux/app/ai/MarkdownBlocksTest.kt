package com.termux.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for splitting a reply into prose and code.
 *
 * The reason this needs tests rather than eyeballing: while a reply streams, the text arrives a few
 * characters at a time and the fence markers arrive last. A splitter that only recognises a *closed*
 * fence shows the first lines of every command as prose and then re-renders them as code a moment later,
 * which is visible as the block jumping.
 */
class MarkdownBlocksTest {

    private fun codeBlocks(markdown: String): List<MarkdownBlocks.Block.Code> =
        MarkdownBlocks.split(markdown).filterIsInstance<MarkdownBlocks.Block.Code>()

    private fun prose(markdown: String): String =
        MarkdownBlocks.split(markdown).filterIsInstance<MarkdownBlocks.Block.Prose>()
            .joinToString("\n") { it.markdown }

    @Test
    fun `a plain reply is one prose block`() {
        val blocks = MarkdownBlocks.split("Just an answer.")
        assertEquals(1, blocks.size)
        assertEquals("Just an answer.", prose("Just an answer."))
    }

    @Test
    fun `a fenced block is separated from its prose`() {
        val markdown = "Run this:\n\n```bash\npkg install python\n```\n\nThen verify."
        val code = codeBlocks(markdown).single()
        assertEquals("bash", code.language)
        assertEquals("pkg install python", code.code)
        assertTrue("the lead-in must survive", prose(markdown).contains("Run this"))
        assertTrue("the tail must survive", prose(markdown).contains("Then verify"))
    }

    @Test
    fun `the fence lines are not part of the code`() {
        val code = codeBlocks("```sh\nls -la\n```").single()
        assertFalse("fence markers must be stripped: $code", code.code.contains("```"))
        assertEquals("ls -la", code.code)
    }

    @Test
    fun `a block with no language is still a code block`() {
        val code = codeBlocks("```\nplain\n```").single()
        assertEquals("", code.language)
        assertEquals("plain", code.code)
    }

    @Test
    fun `an info string keeps only the language`() {
        // Some authors write ```bash title="setup"; the language is the first word.
        val code = codeBlocks("```bash title=\"setup\"\necho hi\n```").single()
        assertEquals("bash", code.language)
    }

    @Test
    fun `an unterminated fence is treated as code to the end`() {
        // The streaming case: the closing fence has not arrived.
        val code = codeBlocks("Here:\n```bash\npkg update").single()
        assertEquals("bash", code.language)
        assertEquals("pkg update", code.code)
    }

    @Test
    fun `several blocks keep their order`() {
        val markdown = "a\n```sh\none\n```\nb\n```sh\ntwo\n```"
        val codes = codeBlocks(markdown)
        assertEquals(2, codes.size)
        assertEquals("one", codes[0].code)
        assertEquals("two", codes[1].code)
    }

    @Test
    fun `multi-line code is preserved exactly`() {
        val code = codeBlocks("```sh\nline one\n  indented\nline three\n```").single()
        assertEquals("line one\n  indented\nline three", code.code)
    }

    @Test
    fun `an indented fence inside a list is still recognised`() {
        // A fenced block nested under a bullet arrives indented; missing it renders the block as prose.
        val markdown = "- step one\n  ```sh\n  ls\n  ```"
        val code = codeBlocks(markdown).single()
        assertEquals("  ls", code.code)
    }

    @Test
    fun `an empty input produces no blocks`() {
        assertTrue(MarkdownBlocks.split("").isEmpty())
    }

    @Test
    fun `a reply of only a fence has no prose block`() {
        val blocks = MarkdownBlocks.split("```sh\nls\n```")
        assertEquals(1, blocks.size)
        assertTrue(blocks.single() is MarkdownBlocks.Block.Code)
    }

    @Test
    fun `copying a code block yields just the command`() {
        // This is what the button puts on the clipboard. Including the fence would paste a markdown
        // artefact into a shell, which then fails with "command not found: ```".
        val code = codeBlocks("```sh\npkg install python\n```").single()
        assertEquals("pkg install python", MarkdownBlocks.copyText(code))
    }

    @Test
    fun `copying prose yields the markdown as written`() {
        val blocks = MarkdownBlocks.split("Use **this** one.")
        assertEquals("Use **this** one.", MarkdownBlocks.copyText(blocks.single()))
    }

    @Test
    fun `trailing blank lines inside a fence are dropped`() {
        // Otherwise every copied command carries stray newlines.
        val code = codeBlocks("```sh\nls\n\n```").single()
        assertEquals("ls", code.code)
    }

    @Test
    fun `blank prose between two blocks is not emitted`() {
        // An empty prose block would render as an empty composable and add a visible gap.
        val blocks = MarkdownBlocks.split("```sh\na\n```\n```sh\nb\n```")
        assertEquals(2, blocks.size)
        assertTrue(blocks.all { it is MarkdownBlocks.Block.Code })
    }
}
