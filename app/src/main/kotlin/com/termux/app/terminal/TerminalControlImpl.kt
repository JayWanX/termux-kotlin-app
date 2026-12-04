package com.termux.app.terminal

import android.os.SystemClock
import com.termux.shared.logger.Logger
import com.termux.shared.terminal.CommandOutcome
import com.termux.shared.terminal.CommandSentinel
import com.termux.shared.terminal.ForegroundProcessProbe
import com.termux.shared.terminal.SessionInfo
import com.termux.shared.terminal.TerminalControl
import com.termux.shared.terminal.TerminalKey
import com.termux.shared.terminal.TerminalSnapshot
import com.termux.shared.terminal.TerminalState
import com.termux.shared.terminal.TerminalStateTracker
import com.termux.terminal.TerminalSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/**
 * The app-side [TerminalControl] implementation.
 *
 * It needs a way to reach the current [TerminalSession], which is supplied as a lambda so that this
 * class does not hold an Activity reference and therefore cannot leak one.
 *
 * Sampling happens on a fixed interval driven by [start] / [stop]. The interval is intentionally short
 * (120 ms) so that state transitions feel immediate; sampling only reads two cheap values.
 *
 * Text reads and writes must run on the main thread because the emulator's screen buffer is not
 * thread safe. [snapshot] therefore marshals to the main thread; the polling loop reuses the same
 * path.
 */
class TerminalControlImpl(
    private val scope: CoroutineScope,
    private val sessionProvider: () -> TerminalSession?,
    private val sessionsProvider: () -> List<TerminalSession> = { emptyList() },
    private val selectSessionAction: (TerminalSession) -> Unit = {},
    private val mainThread: suspend (() -> Unit) -> Unit = { block ->
        withContext(Dispatchers.Main.immediate) { block() }
    },
    /**
     * Where command status files are written.
     *
     * Injected rather than read from a Context so this class stays free of one: every collaborator here is
     * a lambda, which is what lets the whole thing be driven in tests without an Activity. Defaults to the
     * app's cache directory, which needs no storage permission and is always writable by the shell.
     */
    private val sentinelDirProvider: () -> java.io.File = {
        java.io.File("/data/data/com.termux/cache")
    },
) : TerminalControl {

    companion object {
        private const val LOG_TAG = "TerminalControlImpl"

        /** How often the session is sampled. */
        const val POLL_INTERVAL_MS: Long = 120L

        /** Upper bound on the scrollback tail included in a snapshot. */
        private const val SCROLLBACK_TAIL_CHARS: Int = 1800

        /** Lower bound accepted by [snapshot]. */
        private const val MIN_MAX_CHARS: Int = 500

        /** Upper bound accepted by [snapshot]. */
        private const val MAX_MAX_CHARS: Int = 20000

        /** How often the sentinel is looked for while waiting for a command. */
        private const val SENTINEL_POLL_INTERVAL_MS: Long = 150L
    }

    private val tracker = TerminalStateTracker()
    private val _state = MutableStateFlow<TerminalState>(TerminalState.NoSession)
    override val state: StateFlow<TerminalState> = _state.asStateFlow()

    /**
     * Optional listener informed on every state transition, with a snapshot for context.
     *
     * The app uses this to raise completion notifications; keeping it a callback (rather than having
     * this class know about notifications) keeps the core free of UI concerns.
     */
    var stateListener: ((String, TerminalState, TerminalSnapshot?) -> Unit)? = null

    private var pollJob: Job? = null
    private val started = AtomicBoolean(false)

    /** Last session observed, used to detect a switch and reset the tracker. */
    private var lastSession: TerminalSession? = null

    /** Cached scroll counter, read on the main thread and consumed by the polling loop. */
    @Volatile
    private var cachedScrollCounter: Int = 0

    /** Cached foreground-group answer; refreshed lazily by [refreshForegroundInfo]. */
    @Volatile
    private var shellInForeground: Boolean? = null

    private var scrollCounterReadJob: Job? = null

    /**
     * Per-session output tracking, so a session the user is *not* looking at still reports its real
     * state.
     *
     * Without this, [sessions] could only report the current session's state honestly and had to guess
     * "idle" for every other one, which is what made the session list disagree with reality: a build
     * started in another session never turned that row green, and a row that went busy stayed looking
     * idle until the user switched to it.
     *
     * Keyed by session handle, which is stable for the lifetime of the shell and unlike [TerminalSession.mSessionName]
     * is never reassigned by a rename.
     */
    private val sessionTrackers = HashMap<String, TerminalStateTracker>()

    /** Last observed scroll counter per session handle. */
    private val sessionScrollCounters = HashMap<String, Int>()

    /** Last published state per session handle, used to detect changes worth notifying about. */
    private val sessionStates = HashMap<String, TerminalState>()

    /**
     * Called when a session other than the current one changed state.
     *
     * The activity uses this to refresh the session list panel, which otherwise only heard about the
     * session it was already showing.
     */
    var sessionsChangedListener: (() -> Unit)? = null

    override fun isAttached(): Boolean = sessionProvider()?.isRunning == true

    /** Starts periodic sampling. Safe to call repeatedly. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        pollJob = scope.launch {
            while (started.get()) {
                sampleOnce()
                delay(POLL_INTERVAL_MS)
            }
        }
        scrollCounterReadJob = scope.launch {
            while (started.get()) {
                refreshScrollCounter()
                refreshForegroundInfo()
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    /** Stops periodic sampling and releases the session reference. */
    fun stop() {
        started.set(false)
        pollJob?.cancel()
        pollJob = null
        scrollCounterReadJob?.cancel()
        scrollCounterReadJob = null
        lastSession = null
        tracker.reset()
        _state.value = TerminalState.NoSession
    }

    // ---------------------------------------------------------------- sampling

    private suspend fun sampleOnce() {
        val sessions = runCatching { sessionsProvider() }.getOrDefault(emptyList())
        val current = sessionProvider()
        if (current !== lastSession) {
            // The observed session changed, so both trackers are now measuring the wrong thing.
            //
            // Resetting only the outgoing session's tracker (which is what this did) left the *incoming*
            // session's own tracker holding the previous session's scroll-counter baseline. Its very next
            // sample therefore saw a counter that did not match, concluded "output arrived", and reported
            // Busy — so switching sessions lit the newly current row up as active for half a second, and
            // the session switched away from briefly kept a stale baseline too. Both are discarded here.
            lastSession?.let {
                sessionTrackers.remove(it.mHandle)
                sessionStates.remove(it.mHandle)
            }
            current?.let {
                sessionTrackers.remove(it.mHandle)
                sessionStates.remove(it.mHandle)
            }
            lastSession = current
            tracker.reset()
            // The cached counter belongs to the session we just left, and it is read by its own coroutine
            // on its own schedule. Without re-reading it here, the reset tracker would establish its
            // baseline from the *old* session's counter and then see the new session's real counter
            // differ on the following tick — which reads as output and is the other half of the flash.
            refreshScrollCounter()
            // Same problem, one flag over: `shellInForeground` describes the session we just left. The
            // check below turns an Idle into Busy when a child process is in the foreground, so a stale
            // `false` from a session that was running a command made the *newly current* session report
            // Busy for one tick — that is the highlight that appears on the session being switched to.
            // Clearing it means the flag reads "unknown" until it is re-measured, which suppresses the
            // override for that tick instead of inventing activity.
            shellInForeground = null
        }

        val now = SystemClock.elapsedRealtime()

        var state = tracker.sample(
            isRunning = current?.isRunning == true,
            scrollCounter = cachedScrollCounter,
            nowMs = now,
            exitStatus = current?.takeIf { !it.isRunning }?.exitStatus,
        )

        // When the output says "idle" but a child process is still in the foreground, the command is
        // merely silent (for example `sleep 30`). Report Busy so callers do not act prematurely.
        if (state is TerminalState.Idle && shellInForeground == false) {
            state = TerminalState.Busy(now, now)
        }

        val previous = _state.value
        _state.value = state

        if (previous != state) {
            notifyStateListener(current, state)
        }

        sampleOtherSessions(sessions, current, now)
    }

    /**
     * Tracks every session that is not the current one.
     *
     * The current session is excluded only because `tracker` above already has it; the state it is
     * given here would otherwise be computed twice from two trackers that could disagree. Everything
     * else is sampled so that a row reports what its shell is really doing — a build that is printing
     * in a session the user is not looking at is the whole reason the list exists.
     */
    private suspend fun sampleOtherSessions(
        sessions: List<TerminalSession>,
        current: TerminalSession?,
        now: Long,
    ) {
        if (sessions.isEmpty()) {
            if (sessionStates.isNotEmpty()) {
                sessionStates.clear()
                sessionTrackers.clear()
                sessionScrollCounters.clear()
            }
            return
        }

        // Scroll counters must be read on the main thread, so they are gathered in one hop instead of
        // one per session. Reading the field is what makes this cheap enough to run every tick.
        val counters = HashMap<String, Int>(sessions.size)
        mainThread {
            for (session in sessions) {
                counters[session.mHandle] = session.emulator?.getScrollCounter() ?: 0
            }
        }

        var visualsChanged = false
        val live = HashSet<String>(sessions.size)
        for (session in sessions) {
            val handle = session.mHandle
            live += handle
            if (session === current) continue

            val counter = counters[handle] ?: 0
            val previousCounter = sessionScrollCounters.put(handle, counter)
            val running = session.isRunning
            val state = trackerFor(handle).sample(
                isRunning = running,
                scrollCounter = counter,
                nowMs = now,
                exitStatus = if (running) null else session.exitStatus,
            )
            val signature = visualSignature(state)
            val previousState = sessionStates.put(handle, state)
            if (previousState == null || visualSignature(previousState) != signature) {
                visualsChanged = true
            }
            if (previousCounter == null) visualsChanged = true
        }

        // Forget sessions that no longer exist: without this the maps grow for as long as the process
        // lives, and a long-running instance that creates and closes sessions would keep dead handles.
        val stale = sessionStates.keys.filterNot { it in live }
        if (stale.isNotEmpty()) {
            stale.forEach {
                sessionStates.remove(it)
                sessionTrackers.remove(it)
                sessionScrollCounters.remove(it)
            }
            visualsChanged = true
        }

        if (visualsChanged) {
            runCatching { sessionsChangedListener?.invoke() }
                .onFailure { Logger.logVerbose(LOG_TAG, "sessionsChangedListener failed: ${it.message}") }
        }
    }

    private fun trackerFor(handle: String): TerminalStateTracker =
        sessionTrackers.getOrPut(handle) { TerminalStateTracker() }

    /**
     * What the session list actually draws for a state.
     *
     * Compared instead of the [TerminalState] itself because those carry timestamps that change on
     * every sample: `Idle(silenceMs)` reports a new silence on each tick, so comparing the states
     * directly would report a change eight times a second and rebuild the whole panel that often —
     * which resets its scroll position and would make the list flicker while any command runs.
     */
    private fun visualSignature(state: TerminalState): String = when (state) {
        TerminalState.NoSession -> "none"
        is TerminalState.Dead -> "dead:${state.exitStatus}"
        is TerminalState.Busy -> "busy"
        is TerminalState.Idle -> "idle"
    }

    /**
     * Notifies the optional listener of a transition, capturing a snapshot lazily.
     *
     * A snapshot is only taken for terminal outcomes, where it is useful for the notification body;
     * sampling it on every Busy transition would be wasteful.
     */
    private suspend fun notifyStateListener(session: TerminalSession?, state: TerminalState) {
        val listener = stateListener ?: return
        val id = session?.mSessionName ?: session?.getPid()?.toString() ?: return
        val snapshot = if (state is TerminalState.Idle || state is TerminalState.Dead) {
            runCatching { snapshot() }.getOrNull()
        } else {
            null
        }
        runCatching { listener(id, state, snapshot) }
            .onFailure { Logger.logVerbose(LOG_TAG, "stateListener failed: ${it.message}") }
    }

    /** Reads the scroll counter on the main thread, where touching the emulator is safe. */
    private suspend fun refreshScrollCounter() {
        val session = sessionProvider() ?: return
        try {
            mainThread {
                cachedScrollCounter = session.emulator?.getScrollCounter() ?: 0
            }
        } catch (e: Exception) {
            Logger.logVerbose(LOG_TAG, "refreshScrollCounter failed: ${e.message}")
        }
    }

    /**
     * Asks the OS which process group owns the terminal.
     *
     * This spawns a process, so it runs off the main thread and only every poll interval; on a modern
     * device `ps -o tpgid= -p <pid>` costs a few milliseconds.
     */
    private suspend fun refreshForegroundInfo() {
        val session = sessionProvider() ?: run {
            shellInForeground = null
            return
        }
        val pid = session.getPid()
        if (pid <= 0) {
            shellInForeground = null
            return
        }
        shellInForeground = withContext(Dispatchers.IO) {
            readForegroundState(pid)
        }
    }

    private fun readForegroundState(shellPid: Int): Boolean? {
        return try {
            val process = ProcessBuilder("ps", "-o", "tpgid=", "-p", shellPid.toString())
                .redirectErrorStream(true)
                .start()
            val output = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            process.waitFor()
            ForegroundProcessProbe.isShellInForeground(
                shellPid = shellPid,
                tpgid = ForegroundProcessProbe.parseTpgid(output),
            )
        } catch (e: Exception) {
            Logger.logVerbose(LOG_TAG, "readForegroundState failed: ${e.message}")
            null
        }
    }

    // --------------------------------------------------------------- snapshots

    override suspend fun snapshot(maxChars: Int): TerminalSnapshot {
        val limit = maxChars.coerceIn(MIN_MAX_CHARS, MAX_MAX_CHARS)
        val session = sessionProvider()
            ?: return emptySnapshot(TerminalState.NoSession)

        if (!session.isRunning) {
            return emptySnapshot(TerminalState.Dead(session.exitStatus), session, limit)
        }

        var visible = ""
        var full = ""
        var rows = 0
        var cols = 0
        var cursorRow = 0
        var cursorCol = 0
        var isAlt = false

        mainThread {
            val emulator = session.emulator
            if (emulator != null) {
                rows = emulator.mRows
                cols = emulator.mColumns
                cursorRow = emulator.getCursorRow()
                cursorCol = emulator.getCursorCol()
                isAlt = emulator.isAlternateBufferActive()
                val screen = emulator.getScreen()
                visible = screen.getSelectedText(0, 0, cols, rows)
                full = screen.getTranscriptText()
            }
        }

        val visibleBlock = trimToTail(visible, limit / 2)
        val scrollTail = trimToTail(full, minOf(SCROLLBACK_TAIL_CHARS, limit / 2))
        val truncated = visibleBlock.length < visible.trim().length ||
            scrollTail.length < full.trim().length

        return TerminalSnapshot(
            state = _state.value,
            visibleText = visibleBlock,
            scrollbackTail = scrollTail,
            cursorRow = cursorRow,
            cursorCol = cursorCol,
            rows = rows,
            cols = cols,
            title = session.title?.takeIf { it.isNotBlank() },
            cwd = readCwd(session),
            isAltBuffer = isAlt,
            isTruncated = truncated,
        )
    }

    private fun emptySnapshot(
        state: TerminalState,
        session: TerminalSession? = null,
        limit: Int = TerminalControl.DEFAULT_MAX_CHARS,
    ): TerminalSnapshot = TerminalSnapshot(
        state = state,
        visibleText = "",
        scrollbackTail = "",
        cursorRow = 0,
        cursorCol = 0,
        rows = 0,
        cols = 0,
        title = session?.title?.takeIf { it.isNotBlank() },
        cwd = session?.let { readCwd(it) },
        isAltBuffer = false,
        isTruncated = false,
    )

    private fun readCwd(session: TerminalSession): String? =
        try {
            session.getCwd()
        } catch (e: Exception) {
            null
        }

    private fun trimToTail(text: String, maxChars: Int): String {
        val trimmed = text.trim()
        if (trimmed.length <= maxChars) return trimmed
        return trimmed.substring(trimmed.length - maxChars)
    }

    // ----------------------------------------------------------------- writing

    override suspend fun send(text: String, enter: Boolean) {
        val session = sessionProvider() ?: return
        if (!session.isRunning) return
        mainThread {
            val emulator = session.emulator
            if (emulator != null) {
                // paste() converts \n to \r and honours bracketed paste mode, which is exactly the
                // semantics a terminal expects from typed text.
                if (enter) {
                    emulator.paste(text)
                    session.write("\r")
                } else {
                    // Without enter, deliver the payload but do not submit the line.
                    emulator.paste(text)
                }
            } else {
                session.write(if (enter) "$text\r" else text)
            }
        }
    }

    override suspend fun sendKey(key: TerminalKey) {
        val session = sessionProvider() ?: return
        if (!session.isRunning) return
        mainThread {
            val emulator = session.emulator
            val control = key.controlChar
            if (control != null) {
                // Writing the control byte to the pty is exactly what pressing the key does; it lets
                // the terminal driver deliver SIGINT to the foreground group without us having to
                // signal processes directly.
                session.write(control.toString())
                return@mainThread
            }
            val code = when (key) {
                TerminalKey.ENTER -> "\r"
                TerminalKey.TAB -> "\t"
                TerminalKey.ESC -> "\u001B"
                TerminalKey.BACKSPACE -> "\u007F"
                TerminalKey.UP -> cursorKey('A', emulator?.isCursorKeysApplicationMode() == true)
                TerminalKey.DOWN -> cursorKey('B', emulator?.isCursorKeysApplicationMode() == true)
                TerminalKey.RIGHT -> cursorKey('C', emulator?.isCursorKeysApplicationMode() == true)
                TerminalKey.LEFT -> cursorKey('D', emulator?.isCursorKeysApplicationMode() == true)
                else -> return@mainThread
            }
            session.write(code)
        }
    }

    /**
     * Builds a cursor-key escape sequence.
     *
     * In normal mode arrows are `CSI A..D`; applications that enable cursor-key application mode
     * (vim, less) expect `SS3 A..D` instead. Sending the wrong one leaves the key apparently dead.
     */
    private fun cursorKey(letter: Char, applicationMode: Boolean): String =
        if (applicationMode) "\u001B O$letter" else "\u001B[$letter"

    // ------------------------------------------------------------------ waiting

    override suspend fun awaitIdle(timeoutMs: Long): TerminalState {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val current = _state.value
            if (current is TerminalState.Idle || current is TerminalState.Dead) return current
            delay(POLL_INTERVAL_MS)
        }
        return _state.value
    }

    override suspend fun sendCommandWithSentinel(command: String, timeoutMs: Long): CommandOutcome {
        val token = "t" + SystemClock.elapsedRealtime() + "_" + Random.nextInt(1000, 9999)
        // The status is written to a file rather than printed, so the terminal output stays free of a
        // marker the user would have to read past.
        val dir = sentinelDir()
        val script = CommandSentinel.build(command, token, CommandSentinel.statusPathFor(dir, token))

        send(script, enter = true)

        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        var lastSnapshot = snapshot()
        while (SystemClock.elapsedRealtime() < deadline) {
            if (_state.value is TerminalState.Dead) break
            delay(SENTINEL_POLL_INTERVAL_MS)
            // Reading a small file is cheaper than snapshotting the screen and searching it, and it is
            // what makes the marker invisible.
            val status = CommandSentinel.readExitStatus(dir, token)
            if (status != null) {
                lastSnapshot = snapshot()
                return CommandOutcome(exitStatus = status, state = _state.value, snapshot = lastSnapshot)
            }
            lastSnapshot = snapshot()
        }

        // Timed out or the shell died before reporting: return what we know, and drop any stray status
        // file so a later command with a recycled token cannot read it.
        CommandSentinel.clear(dir, token)
        val exitStatus = (lastSnapshot.state as? TerminalState.Dead)?.exitStatus
            ?: (if (_state.value is TerminalState.Dead) sessionProvider()?.exitStatus else null)
        return CommandOutcome(exitStatus = exitStatus, state = _state.value, snapshot = lastSnapshot)
    }

    /**
     * Where command status files are written.
     *
     * The default is the app's own cache directory, so no storage permission is involved: a path under
     * shared storage would fail on a device that has not granted it, and the command would then never be
     * reported as finished.
     */
    private fun sentinelDir(): java.io.File = sentinelDirProvider().apply { mkdirs() }

    // ---------------------------------------------------------------- sessions

    override fun sessions(): List<SessionInfo> = sessionsProvider().map { session ->
        SessionInfo(
            // The handle, not the name: `mSessionName` is what a rename rewrites, so an id derived
            // from it changed identity the moment the user renamed a session — the panel's expansion
            // collapsed, and any action in flight lost its target. The pid does not work either: it is
            // assigned when the shell starts and is -1 for one that has already exited.
            id = session.mHandle,
            title = session.title.orEmpty(),
            pid = session.getPid(),
            isRunning = session.isRunning,
            exitStatus = if (session.isRunning) null else session.exitStatus,
            cwd = readCwd(session),
            isAltBuffer = session.emulator?.isAlternateBufferActive() == true,
            // The tracked state for this session, whatever it is. The previous version reported the
            // live state for the current session and a hardcoded "idle" for everything else, so every
            // row but the current one claimed to be quiet no matter what its shell was doing.
            state = stateFor(session),
        )
    }

    /**
     * The most recent state observed for [session].
     *
     * Falls back to one computed on the spot for a session the sampler has not seen yet — a session
     * created since the last tick. Computing it instead of guessing matters: guessing is what made the
     * rows lie.
     */
    private fun stateFor(session: TerminalSession): TerminalState {
        if (session === sessionProvider()) return _state.value
        sessionStates[session.mHandle]?.let { return it }
        if (!session.isRunning) return TerminalState.Dead(session.exitStatus)
        val counter = runCatching { session.emulator?.getScrollCounter() ?: 0 }.getOrDefault(0)
        return trackerFor(session.mHandle).sample(
            isRunning = true,
            scrollCounter = counter,
            nowMs = SystemClock.elapsedRealtime(),
        )
    }

    override suspend fun transcript(): String {
        val session = sessionProvider() ?: return ""
        return try {
            com.termux.shared.shell.ShellUtils.getTerminalSessionTranscriptText(
                session,
                linesJoined = false,
                trim = true,
            ).orEmpty()
        } catch (e: Exception) {
            Logger.logVerbose(LOG_TAG, "transcript failed: ${e.message}")
            ""
        }
    }


    override fun selectSession(sessionId: String): Boolean {
        // Matched on the same id `sessions()` reports: the handle. Matching on the name would fail
        // for an unnamed session and break after a rename.
        val target = sessionsProvider().firstOrNull { it.mHandle == sessionId } ?: return false
        selectSessionAction(target)
        return true
    }
}

