package com.termux.app.terminal

import com.termux.shared.terminal.SessionInfo
import com.termux.shared.terminal.TerminalState

/**
 * One row of the session list.
 *
 * Everything the row needs, resolved and formatted, so rendering does no work beyond binding strings to
 * views. That keeps the formatting unit-testable: this is plain data and can be asserted without a live
 * service.
 *
 * [id] is what the expanded row is tracked by. A position would not do: the panel stays open across
 * session creation, so an insert would move the expansion onto a different session.
 */
data class SessionRow(
    /** Stable identity, used to keep the inline expansion attached to the same session across refreshes. */
    val id: String,
    /** One-based index, matching the numbers used by the keyboard shortcuts. */
    val index: Int,
    val name: String,
    val statusLabel: String,
    val title: String?,
    val cwd: String?,
    val isCurrent: Boolean,
    /**
     * True when the session is actively executing something, i.e. [statusLabel] is "running".
     *
     * Not the same as the shell process being alive: an idle prompt is a live process that is doing
     * nothing, and marking it as active made every row look busy.
     */
    val isRunning: Boolean,
    val isError: Boolean,
    /**
     * Whether a full-screen program (vim, less, top) owns the terminal.
     *
     * Worth surfacing: switching to such a session shows a screen with no shell prompt, which otherwise
     * looks like a hung terminal.
     */
    val isAltBuffer: Boolean = false,
) {

    /** True when there is a shell-reported title or directory worth a second line. */
    val hasSubtitle: Boolean
        get() = !title.isNullOrBlank() || !cwd.isNullOrBlank()

    /** The second line: title and directory, whichever are present. */
    val subtitle: String
        get() = buildList {
            title?.takeIf { it.isNotBlank() }?.let { add(it) }
            cwd?.takeIf { it.isNotBlank() }?.let { add(it) }
        }.joinToString("  ·  ")

    /** The status line, including an explicit marker for a full-screen program. */
    val statusText: String
        get() = if (isAltBuffer) "$statusLabel   fullscreen" else statusLabel

    /** A shell whose process is gone; it can be removed from the list, but there is nothing to finish. */
    val isDead: Boolean
        get() = isError
}

/**
 * Builds the rows for the session list.
 *
 * Pure, so the list's content is testable without a panel or a live service.
 */
object SessionRowBuilder {

    /**
     * @param sessions the sessions to render, in display order.
     * @param names the user-assigned name of each session, aligned with [sessions]; blank when unset.
     * @param currentIndex the position of the active session, or -1.
     * @param maxCwdChars how much of the working directory to keep.
     */
    fun build(
        sessions: List<SessionInfo>,
        names: List<String?>,
        currentIndex: Int,
        maxCwdChars: Int = 32,
    ): List<SessionRow> = sessions.mapIndexed { position, info ->
        val dead = info.state is TerminalState.Dead || !info.isRunning
        val assigned = names.getOrNull(position)?.takeIf { it.isNotBlank() }
        SessionRow(
            id = info.id,
            index = position + 1,
            name = assigned ?: "Session ${position + 1}",
            statusLabel = SessionLabelFormatter.statusLabel(info.state),
            title = info.title?.takeIf { it.isNotBlank() && it != assigned },
            cwd = info.cwd
                ?.takeIf { it.isNotBlank() }
                ?.let { SessionLabelFormatter.elideMiddle(it, maxCwdChars) },
            isCurrent = position == currentIndex,
            // "Running" here means executing a command, not merely holding a live shell. Sessions whose
            // shell is alive but sitting at a prompt are Idle, and must not be drawn as active.
            //
            // Gated on the process as well: the state comes from the sampler and liveness from the
            // process, so a shell that exited between samples can be reported as Busy. The process is
            // the fact, and a row showing a spinner for a shell that is gone is worse than one showing
            // nothing — so a dead session is never drawn as active, and never as both at once.
            isRunning = !dead && info.state is TerminalState.Busy,
            isError = dead,
            isAltBuffer = info.isAltBuffer,
        )
    }
}
