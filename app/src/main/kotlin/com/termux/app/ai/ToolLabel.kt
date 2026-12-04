package com.termux.app.ai

/**
 * Names a tool call in one line: which tool, and what it was pointed at.
 *
 * The panel draws one row per call, and the row has to say the same thing to three different readers: the
 * user scanning the transcript, the confirmation prompt asking for approval, and the exported transcript.
 * Keeping the wording in one pure function is what stops those three from drifting into three different
 * phrasings of the same call — which is what happened when the label was assembled inline in the loop while
 * the dialog used a separately-written sentence.
 *
 * No Android types: the strings are Chinese literals to match the rest of the assistant's user-facing text,
 * and the tests can assert on them without a Context.
 */
object ToolLabel {

    /**
     * The tool's display name, e.g. `读取文件`.
     *
     * An unknown tool falls back to its own name rather than to a generic word: a new tool appearing in the
     * transcript under its real name is diagnosable, whereas "unknown action" tells the user nothing.
     */
    fun name(tool: String): String = when (tool) {
        "read_file" -> "读取文件"
        "write_file" -> "写入文件"
        "edit_file" -> "编辑文件"
        "multi_edit" -> "批量编辑"
        "list_files" -> "列出目录"
        "move_file" -> "移动文件"
        "delete_file" -> "删除文件"
        "send_command" -> "运行命令"
        "send_key" -> "发送按键"
        "read_terminal" -> "读取终端"
        else -> tool
    }

    /**
     * The row's full text: `读取文件：~/scripts/ofm.sh`, or just `启动 ofm 服务` for a command with a purpose.
     *
     * @param tool the tool's wire name.
     * @param subject the path, command or key the tool acted on, already abbreviated for display.
     * @param purpose for `send_command`, a few words naming the command's goal.
     */
    fun of(tool: String, subject: String, purpose: String = ""): String {
        // A purpose is a complete phrase, so it stands alone and the verb prefix is dropped.
        //
        // This looks like an inconsistency and is a deliberate one. The row has about 114dp of text space
        // on a phone — roughly 8.7 Chinese characters — and "运行命令：" spends five of them restating what
        // the icon already says. Dropping it is what lets "启动 ofm 服务" fit untruncated, which is the
        // whole reason the model was asked to supply a purpose in the first place.
        //
        // File tools keep their prefix because their subject is a bare path: `~/a.sh` without a verb does
        // not say whether it was read, written or deleted, and the icon alone is too easy to misread.
        if (purpose.isNotBlank()) return purpose
        val name = name(tool)
        return if (subject.isBlank()) name else "$name：$subject"
    }
}
