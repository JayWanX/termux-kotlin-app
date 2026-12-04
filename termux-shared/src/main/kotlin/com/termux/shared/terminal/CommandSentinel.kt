package com.termux.shared.terminal

import java.io.File

/**
 * Detects exactly when a command finished and with what exit status.
 *
 * The command is wrapped as:
 *
 * ```
 * { <command>
 * }; printf '%s' $? > "$SENTINEL_FILE"
 * ```
 *
 * Design notes:
 *
 * - `{ ...; }` is used instead of `( ... )` on purpose: running in the current shell means `cd`,
 *   `export` and other state changes persist, exactly as if the user had typed the command.
 * - The failure of the user command must not prevent the status being written, so the group is not
 *   followed by `&&`.
 * - The exit status is captured with `$?` immediately after the group, before anything else runs.
 *
 * **Why a file rather than a printed marker.** This used to print a marker to the terminal and poll the
 * screen for it. That worked, but the marker was *visible*: it is written by the shell, so the user watched
 * `__TERMUX_CMD_DONE_t12345_6789__0__TERMUX_CMD_DONE_t12345_6789__` appear after every command the assistant
 * ran. Stripping it from the snapshot only cleaned the copy handed to the model — the screen had already
 * been painted. Writing the status to a file leaves the terminal output clean, and polling one small file is
 * cheaper than reading the whole visible screen and searching it on every tick.
 *
 * The one thing this deliberately does **not** hide is the command line itself, echoed by the shell. A user
 * should be able to see what the assistant ran; that is transparency, not noise.
 */
object CommandSentinel {

    /**
     * Prefix of the status file name.
     *
     * Kept ASCII-only and free of shell metacharacters, because it is interpolated into a shell command.
     */
    const val FILE_PREFIX: String = "termux_cmd_done_"

    /**
     * Builds the shell snippet for [command].
     *
     * @param command the user's command.
     * @param token a per-call identifier, so a status file left by an earlier command cannot be mistaken
     *   for this one's.
     * @param statusPath the absolute path the exit status is written to.
     */
    fun build(command: String, token: String, statusPath: String): String {
        // Single-quoted so the path needs no escaping. The token is sanitised, and the path is built by
        // [statusPathFor] from a fixed prefix, so neither can contain a quote.
        val quoted = "'" + statusPath.replace("'", "") + "'"
        return buildString {
            append("{ ")
            append(command)
            append("\n}; printf '%s' $? > ")
            append(quoted)
        }
    }

    /** The status file for [token], under [dir] — normally `$TMPDIR` or the app's cache directory. */
    fun statusPathFor(dir: File, token: String): String =
        File(dir, FILE_PREFIX + sanitizeToken(token)).absolutePath

    /**
     * Reads the exit status written for [token].
     *
     * Returns null when the file is absent or still empty, which is how callers distinguish "still running"
     * from "finished with status N".
     *
     * The file is deleted once read. Leaving it behind would let a stale status satisfy the next poll of a
     * retried command, and the files are one per call.
     */
    fun readExitStatus(dir: File, token: String): Int? {
        val file = File(statusPathFor(dir, token))
        if (!file.isFile) return null
        val text = runCatching { file.readText().trim() }.getOrNull().orEmpty()
        // An empty file means the shell created it but has not finished writing; treat as not ready.
        if (text.isEmpty()) return null
        val status = text.toIntOrNull() ?: return null
        runCatching { file.delete() }
        return status
    }

    /** Removes the status file for [token], if any. Called on timeout so nothing is left behind. */
    fun clear(dir: File, token: String) {
        runCatching { File(statusPathFor(dir, token)).delete() }
    }

    /** Rejects anything that would break out of the file name, keeping tokens to a safe alphabet. */
    private fun sanitizeToken(token: String): String =
        token.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.ifEmpty { "0" }
}
