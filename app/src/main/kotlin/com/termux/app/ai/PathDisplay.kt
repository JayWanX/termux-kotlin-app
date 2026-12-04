package com.termux.app.ai

/**
 * Renders absolute paths the way a person reads them.
 *
 * The assistant's tool rows have one line, on a panel roughly 148dp wide. A home-relative path spelled
 * out is `/data/data/com.termux/files/home/scripts/ofm.sh` — 44 characters that push everything else out
 * of the row, and all of them saying "somewhere under home". Folding that prefix to `~/` keeps the part
 * that identifies the file and is how the user would type the path themselves.
 *
 * Pure and free of Android types, because the edge cases here are the whole point: a path that merely
 * *starts with* the home prefix as a string but is a different directory, a home with a trailing slash,
 * an empty home (the assistant not yet attached to a terminal), and a path outside home entirely.
 */
object PathDisplay {

    /**
     * Shortens [path] by replacing this session's home directory with `~`.
     *
     * @param path the absolute path to render.
     * @param home the home directory, e.g. `/data/data/com.termux/files/home`.
     * @return the shortened path, or [path] unchanged when it is not under [home].
     */
    fun abbreviate(path: String, home: String): String {
        if (path.isEmpty()) return path
        val root = home.trimEnd('/')
        if (root.isEmpty()) return path
        // Exact match: the home directory itself.
        if (path == root) return "~"
        // Only a path whose next character is a separator is *inside* home. Without this check
        // `/data/data/com.termux/files/homework/x` would render as `~work/x`, which is wrong and would
        // also be confusing to the model's own output.
        if (!path.startsWith("$root/")) return path
        return "~" + path.removePrefix(root)
    }
}
