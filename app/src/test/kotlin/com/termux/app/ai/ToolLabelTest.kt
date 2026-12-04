package com.termux.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the tool row's one-line wording.
 *
 * The label is read by three places — the transcript row, the confirmation prompt, and the exported
 * transcript — and they used to be assembled separately, which is how the prompt and the row ended up
 * describing the same call two different ways. One pure function, pinned here.
 */
class ToolLabelTest {

    @Test
    fun `every known tool has a name`() {
        val tools = listOf(
            "read_file", "write_file", "edit_file", "multi_edit", "list_files",
            "move_file", "delete_file", "send_command", "send_key", "read_terminal",
        )
        tools.forEach { tool ->
            assertNotEquals(
                "`$tool` must have a translated name, not fall through to the wire name",
                tool,
                ToolLabel.name(tool),
            )
        }
    }

    @Test
    fun `an unknown tool falls back to its wire name`() {
        assertEquals("future_tool", ToolLabel.name("future_tool"))
    }

    @Test
    fun `the row reads tool then subject`() {
        assertEquals("编辑文件：~/scripts/ofm.sh", ToolLabel.of("edit_file", "~/scripts/ofm.sh"))
    }

    @Test
    fun `a purpose stands alone, without the verb prefix`() {
        // The row has ~114dp of text space on a phone. "运行命令：" spends five of about eight characters
        // restating what the icon already says, and dropping it is what lets the purpose fit untruncated.
        val step = TurnStep(
            tool = "send_command",
            subject = "nohup ./ofm.sh start >/dev/null 2>&1 &",
            purpose = "启动 ofm 服务",
        )
        assertEquals("启动 ofm 服务", step.label)
    }

    @Test
    fun `file tools keep their verb because their subject is a bare path`() {
        // `~/a.sh` alone does not say whether it was read, written or deleted.
        assertEquals("读取文件：~/a.sh", ToolLabel.of("read_file", "~/a.sh"))
        assertEquals("编辑文件：~/a.sh", ToolLabel.of("edit_file", "~/a.sh"))
    }

    @Test
    fun `without a purpose the row falls back to the command`() {
        assertEquals("运行命令：ls -la", ToolLabel.of("send_command", "ls -la"))
    }

    @Test
    fun `a blank purpose falls back to the command`() {
        assertEquals("运行命令：ls -la", ToolLabel.of("send_command", "ls -la", purpose = "   "))
    }

    @Test
    fun `a tool with no subject is just its name`() {
        assertEquals("读取终端", ToolLabel.of("read_terminal", ""))
    }

    @Test
    fun `the names are distinct per tool`() {
        // Two tools sharing a label would make the icon the only way to tell them apart, which defeats the
        // point of labelling the row at all.
        val names = listOf(
            "read_file", "write_file", "edit_file", "multi_edit", "list_files",
            "move_file", "delete_file", "send_command", "send_key", "read_terminal",
        ).map { ToolLabel.name(it) }
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun `the move arrow separates source and destination`() {
        val label = ToolLabel.of("move_file", "~/a.txt → ~/b.txt")
        assertTrue("expected the arrow to survive: $label", label.contains("→"))
    }
}
