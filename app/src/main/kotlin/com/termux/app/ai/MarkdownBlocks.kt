package com.termux.app.ai

/**
 * Splits a Markdown reply into prose and fenced code blocks.
 *
 * The renderer has to treat the two differently: prose goes through Markwon, while a code block gets its
 * own chrome — a header naming the language, and a copy button. Rendering the whole reply as one blob
 * made the blocks plain tinted strips with no way to lift the command out, which is the main thing anyone
 * wants to do with a `pkg install` line.
 *
 * Pure and side-effect free so the splitting rules are testable without a UI: the edge cases here are
 * real (an unterminated fence while streaming, a fence indented inside a list, a block with no language).
 */
object MarkdownBlocks {

    /** One piece of a reply. */
    sealed interface Block {
        /** Ordinary Markdown, rendered by Markwon. */
        data class Prose(val markdown: String) : Block

        /**
         * A fenced block.
         *
         * @param language the fence's info string, empty when the author gave none.
         * @param code the block's contents, without the fence lines and without a trailing newline.
         */
        data class Code(val language: String, val code: String) : Block
    }

    /**
     * Splits [markdown] into blocks.
     *
     * An unterminated fence is treated as a code block running to the end. That matters during streaming,
     * where the closing fence has not arrived yet: without it the first lines of every command flashed as
     * prose and then re-rendered as code, which is visible as the block jumping.
     */
    fun split(markdown: String): List<Block> {
        if (markdown.isEmpty()) return emptyList()
        val blocks = mutableListOf<Block>()
        val prose = StringBuilder()
        var fenceLanguage: String? = null
        val code = StringBuilder()

        fun flushProse() {
            val text = prose.toString().trim('\n')
            if (text.isNotBlank()) blocks += Block.Prose(text)
            prose.setLength(0)
        }

        fun flushCode() {
            blocks += Block.Code(
                language = fenceLanguage.orEmpty(),
                // Trimmed because the fence lines contribute their own newlines; keeping them would put a
                // blank line at the top of every block.
                code = code.toString().trimEnd('\n'),
            )
            code.setLength(0)
            fenceLanguage = null
        }

        for (line in markdown.lines()) {
            val trimmed = line.trimStart()
            if (trimmed.startsWith("```")) {
                if (fenceLanguage == null) {
                    flushProse()
                    // The info string can carry a title after the language (`bash title="x"`); only the
                    // first word is the language.
                    fenceLanguage = trimmed.removePrefix("```").trim().substringBefore(' ')
                } else {
                    flushCode()
                }
                continue
            }
            if (fenceLanguage == null) prose.appendLine(line) else code.appendLine(line)
        }

        // Unterminated fence: the stream ended mid-block.
        if (fenceLanguage != null) flushCode() else flushProse()
        return blocks
    }

    /**
     * The text a copy button should put on the clipboard for [block].
     *
     * For prose this is the Markdown as written, because that is what the user is looking at; stripping
     * it would lose emphasis the source had.
     */
    fun copyText(block: Block): String = when (block) {
        is Block.Code -> block.code
        is Block.Prose -> block.markdown
    }
}
