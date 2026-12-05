package com.termux.app.terminal

import android.annotation.SuppressLint
import android.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.SoundPool
import android.text.TextUtils
import com.termux.R
import com.termux.app.TermuxActivity
import com.termux.app.TermuxService
import com.termux.shared.interact.ShareUtils
import com.termux.shared.logger.Logger
import com.termux.shared.termux.TermuxConstants
import com.termux.shared.termux.interact.TextInputDialogUtils
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession
import com.termux.shared.termux.terminal.TermuxTerminalSessionClientBase
import com.termux.shared.termux.terminal.io.BellHandler
import com.termux.shared.terminal.SessionInfo
import com.termux.shared.terminal.TerminalState
import com.termux.terminal.TerminalColors
import com.termux.terminal.TerminalSession
import com.termux.terminal.TextStyle
import java.io.File
import java.io.FileInputStream
import java.util.Properties

/** The [TerminalSessionClient] implementation that may require an [Activity] for its interface methods. */
class TermuxTerminalSessionActivityClient(private val mActivity: TermuxActivity) :
    TermuxTerminalSessionClientBase(),
    SessionListPanelController.Listener {

    private var mBellSoundPool: SoundPool? = null
    private var mBellSoundId: Int = 0

    /**
     * The session list panel, or null while it has never been opened.
     *
     * The activity owns the container so the panel can be mounted in the terminal's layout; this client
     * only holds the handle it needs to refresh the rows as sessions come and go.
     */
    private var mSessionListPanel: SessionListPanelController? = null

    /**
     * Held while a restart is in flight.
     *
     * A restart is asynchronous: it signals a process, drops a list entry and starts a new shell. A
     * second tap arriving mid-flight would act on the replacement, whose process may not exist yet —
     * which is how a double tap used to reach a session with pid 0.
     */
    private val restartGuard = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Called by the activity when it creates the panel. */
    fun attachSessionListPanel(panel: SessionListPanelController) {
        mSessionListPanel = panel
        panel.listener = this
    }

    /**
     * Should be called when mActivity.onCreate() is called
     */
    fun onCreate() {
        // Set terminal fonts and colors
        checkForFontAndColors()
    }

    /**
     * Should be called when mActivity.onStart() is called
     */
    fun onStart() {
        // The service has connected, but data may have changed since we were last in the foreground.
        if (mActivity.termuxService != null) {
            setCurrentSession(currentStoredSessionOrLast)
            termuxSessionListNotifyUpdated()
        }

        // The current terminal session may have changed while being away
        mActivity.terminalView.onScreenUpdated()
    }

    /**
     * Should be called when mActivity.onResume() is called
     */
    fun onResume() {
        loadBellSoundPool()
    }

    /**
     * Should be called when mActivity.onStop() is called
     */
    fun onStop() {
        setCurrentStoredSession()
        releaseBellSoundPool()
    }

    /**
     * Should be called when mActivity.reloadActivityStyling() is called
     */
    fun onReloadActivityStyling() {
        checkForFontAndColors()
    }

    override fun onTextChanged(changedSession: TerminalSession) {
        if (!mActivity.isVisible) return

        if (mActivity.currentSession === changedSession) mActivity.terminalView.onScreenUpdated()
    }

    override fun onTitleChanged(updatedSession: TerminalSession) {
        if (!mActivity.isVisible) return

        if (updatedSession !== mActivity.currentSession) {
            mActivity.showToast(toToastTitle(updatedSession), true)
        }

        termuxSessionListNotifyUpdated()
    }

    override fun onSessionFinished(finishedSession: TerminalSession) {
        val service = mActivity.termuxService

        if (service == null || service.wantsToStop()) {
            mActivity.finishActivityIfNotFinishing()
            return
        }

        val index = service.getIndexOfSession(finishedSession)

        var isPluginExecutionCommandWithPendingResult = false
        val termuxSession = service.getTermuxSession(index)
        if (termuxSession != null) {
            isPluginExecutionCommandWithPendingResult = termuxSession.executionCommand.isPluginExecutionCommandWithPendingResult()
            if (isPluginExecutionCommandWithPendingResult)
                Logger.logVerbose(LOG_TAG, "The \"${finishedSession.mSessionName}\" session will be force finished automatically since result in pending.")
        }

        if (mActivity.isVisible && finishedSession !== mActivity.currentSession) {
            if (index >= 0)
                mActivity.showToast(toToastTitle(finishedSession) + " - exited", true)
        }

        if (mActivity.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)) {
            if (service.termuxSessionsSize > 1 || isPluginExecutionCommandWithPendingResult) {
                removeFinishedSession(finishedSession)
            }
        } else {
            // Remove the finished session right away unless it is the only
            // session left, which is the current one. In that case keep it so
            // the user can still read the final output before pressing Enter.
            val isOnlySession = service.termuxSessionsSize <= 1
            val isCurrentSession = finishedSession === mActivity.currentSession
            if (!(isOnlySession && isCurrentSession) || isPluginExecutionCommandWithPendingResult) {
                removeFinishedSession(finishedSession)
            }
        }
    }

    override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {
        if (!mActivity.isVisible) return

        ShareUtils.copyTextToClipboard(mActivity, text)
    }

    override fun onPasteTextFromClipboard(session: TerminalSession?) {
        if (!mActivity.isVisible) return

        val text = ShareUtils.getTextStringFromClipboardIfSet(mActivity, true)
        if (text != null)
            mActivity.terminalView.mEmulator?.paste(text)
    }

    override fun onBell(session: TerminalSession) {
        if (!mActivity.isVisible) return

        when (mActivity.properties?.getBellBehaviour()) {
            TermuxPropertyConstants.IVALUE_BELL_BEHAVIOUR_VIBRATE ->
                BellHandler.getInstance(mActivity).doBell()
            TermuxPropertyConstants.IVALUE_BELL_BEHAVIOUR_BEEP -> {
                loadBellSoundPool()
                mBellSoundPool?.play(mBellSoundId, 1f, 1f, 1, 0, 1f)
            }
            TermuxPropertyConstants.IVALUE_BELL_BEHAVIOUR_IGNORE -> {
                // Ignore the bell character.
            }
        }
    }

    override fun onColorsChanged(changedSession: TerminalSession) {
        if (mActivity.currentSession === changedSession)
            updateBackgroundColor()
    }

    override fun onTerminalCursorStateChange(enabled: Boolean) {
        if (enabled && !mActivity.isVisible) {
            Logger.logVerbose(LOG_TAG, "Ignoring call to start cursor blinking since activity is not visible")
            return
        }

        mActivity.terminalView.setTerminalCursorBlinkerState(enabled, false)
    }

    override fun setTerminalShellPid(terminalSession: TerminalSession, pid: Int) {
        val service = mActivity.termuxService ?: return

        val termuxSession = service.getTermuxSessionForTerminalSession(terminalSession)
        if (termuxSession != null)
            termuxSession.executionCommand.mPid = pid
    }

    /**
     * Should be called when mActivity.onResetTerminalSession() is called
     */
    fun onResetTerminalSession() {
        mActivity.terminalView.setTerminalCursorBlinkerState(true, true)
    }

    override fun getTerminalCursorStyle(): Int? {
        return mActivity.properties?.getTerminalCursorStyle()
    }

    /** Load mBellSoundPool */
    @Synchronized
    private fun loadBellSoundPool() {
        if (mBellSoundPool == null) {
            mBellSoundPool = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(
                AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build()
            ).build()

            try {
                mBellSoundId = mBellSoundPool!!.load(mActivity, com.termux.shared.R.raw.bell, 1)
            } catch (e: Exception) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Failed to load bell sound pool", e)
            }
        }
    }

    /** Release mBellSoundPool resources */
    @Synchronized
    private fun releaseBellSoundPool() {
        mBellSoundPool?.release()
        mBellSoundPool = null
    }

    /** Try switching to session. */
    fun setCurrentSession(session: TerminalSession?) {
        if (session == null) return

        if (mActivity.terminalView.attachSession(session)) {
            notifyOfSessionChange()
        }

        // Keep the session list panel's checked row in sync with the
        // session that is actually attached to the terminal view.
        refreshSessionListPanelIfShowing()
        updateBackgroundColor()
    }

    fun notifyOfSessionChange() {
        if (!mActivity.isVisible) return

        if (mActivity.properties?.areTerminalSessionChangeToastsDisabled() != true) {
            val session = mActivity.currentSession
            mActivity.showToast(toToastTitle(session), false)
        }
    }

    fun switchToSession(forward: Boolean) {
        val service = mActivity.termuxService ?: return

        val currentTerminalSession = mActivity.currentSession
        var index = service.getIndexOfSession(currentTerminalSession)
        val size = service.termuxSessionsSize
        if (forward) {
            if (++index >= size) index = 0
        } else {
            if (--index < 0) index = size - 1
        }

        val termuxSession = service.getTermuxSession(index)
        if (termuxSession != null)
            setCurrentSession(termuxSession.terminalSession)
    }

    fun switchToSession(index: Int) {
        val service = mActivity.termuxService ?: return

        val termuxSession = service.getTermuxSession(index)
        if (termuxSession != null)
            setCurrentSession(termuxSession.terminalSession)
    }

    @SuppressLint("InflateParams")
    fun renameSession(sessionToRename: TerminalSession?) {
        if (sessionToRename == null) return

        TextInputDialogUtils.textInput(mActivity, R.string.title_rename_session, sessionToRename.mSessionName,
            R.string.action_rename_session_confirm, { text ->
                renameSession(sessionToRename, text)
                termuxSessionListNotifyUpdated()
            }, -1, null, -1, null, null)
    }

    private fun renameSession(sessionToRename: TerminalSession?, text: String?) {
        if (sessionToRename == null) return
        sessionToRename.mSessionName = text
        val service = mActivity.termuxService
        if (service != null) {
            val termuxSession = service.getTermuxSessionForTerminalSession(sessionToRename)
            if (termuxSession != null)
                termuxSession.executionCommand.shellName = text
        }
    }

    /**
     * Creates a session.
     *
     * @param switchTo whether to make it the current session. False for a restart of a session the
     *   user was not looking at: the terminal must stay where it is.
     */
    fun addNewSession(isFailSafe: Boolean, sessionName: String?, switchTo: Boolean = true) {
        val service = mActivity.termuxService ?: return

        val limit = maxSessions()
        if (service.termuxSessionsSize >= limit) {
            AlertDialog.Builder(mActivity).setTitle(R.string.title_max_terminals_reached)
                .setMessage(mActivity.getString(R.string.msg_max_terminals_reached, limit))
                .setPositiveButton(android.R.string.ok, null).show()
        } else {
            val currentSession = mActivity.currentSession

            val workingDirectory = if (currentSession == null) {
                mActivity.properties?.getDefaultWorkingDirectory()
            } else {
                currentSession.getCwd()
            }

            val newTermuxSession = service.createTermuxSession(null, null, null, workingDirectory, isFailSafe, sessionName)
                ?: return

            val newTerminalSession = newTermuxSession.terminalSession
            // The shell has to be told its name, not only the execution command: the command's name
            // is read when the session is created, and a rename written to it later does not stick.
            if (!sessionName.isNullOrBlank()) newTerminalSession.mSessionName = sessionName
            if (switchTo) setCurrentSession(newTerminalSession)
        }
    }

    fun setCurrentStoredSession() {
        val currentSession = mActivity.currentSession
        if (currentSession != null)
            mActivity.preferences?.setCurrentSession(currentSession.mHandle)
        else
            mActivity.preferences?.setCurrentSession(null)
    }

    /** The current session as stored or the last one if that does not exist. */
    val currentStoredSessionOrLast: TerminalSession?
        get() {
            val stored = currentStoredSession

            return if (stored != null) {
                stored
            } else {
                val service = mActivity.termuxService ?: return null
                val termuxSession = service.lastTermuxSession
                termuxSession?.terminalSession
            }
        }

    private val currentStoredSession: TerminalSession?
        get() {
            val sessionHandle = mActivity.preferences?.getCurrentSession() ?: return null

            val service = mActivity.termuxService ?: return null
            return service.getTerminalSessionForHandle(sessionHandle)
        }

    /**
     * Drops a finished session from the list.
     *
     * @param switchAway whether to move the terminal to a surviving session. False for a restart: the
     *   new shell is about to take this row's place, and switching to a neighbour in between made the
     *   terminal flash through an unrelated session before settling on the new one.
     */
    fun removeFinishedSession(finishedSession: TerminalSession, switchAway: Boolean = true) {
        val service = mActivity.termuxService ?: return

        val index = service.removeTermuxSession(finishedSession)

        if (!switchAway) {
            // The row is being replaced rather than removed, so nothing else needs to change; the
            // caller creates the replacement immediately after this returns.
            mSessionListPanel?.refresh()
            return
        }

        val size = service.termuxSessionsSize
        if (size == 0) {
            mActivity.finishActivityIfNotFinishing()
        } else {
            // Only follow the shift if the session being removed is the one on screen. Removing a
            // different session used to move the terminal anyway, which switched the user away from
            // whatever they were looking at.
            if (finishedSession !== mActivity.currentSession) {
                mSessionListPanel?.refresh()
                return
            }
            val newIndex = if (index >= size) size - 1 else index
            val termuxSession = service.getTermuxSession(newIndex)
            if (termuxSession != null)
                setCurrentSession(termuxSession.terminalSession)
        }
    }

    fun termuxSessionListNotifyUpdated() {
        mActivity.termuxSessionListNotifyUpdated()

        // Keep the session list panel in sync while it is open. Unlike the dialog, the panel stays up
        // across a session switch, so this is the path that keeps it honest rather than a nicety.
        refreshSessionListPanelIfShowing()
    }

    /**
     * Rebuild the session list panel contents if it is currently shown.
     */
    private fun refreshSessionListPanelIfShowing() {
        val panel = mSessionListPanel ?: return
        if (panel.isVisible() && mActivity.termuxService != null) panel.refresh()
    }

    /**
     * A session that is not the current one changed what it is doing.
     *
     * Cheap to call repeatedly: the panel is only rebuilt while it is actually on screen, and the
     * caller has already suppressed changes that do not alter what a row draws.
     */
    fun onSessionStatesChanged() {
        refreshSessionListPanelIfShowing()
    }

    fun toToastTitle(session: TerminalSession?): String? {
        val service = mActivity.termuxService ?: return null

        val indexOfSession = service.getIndexOfSession(session)
        if (indexOfSession < 0) return null
        val toastTitle = StringBuilder("[${indexOfSession + 1}]")
        if (!TextUtils.isEmpty(session?.mSessionName)) {
            toastTitle.append(" ").append(session?.mSessionName)
        }
        val title = session?.title
        if (!TextUtils.isEmpty(title)) {
            toastTitle.append(if (session?.mSessionName == null) " " else "\n")
            toastTitle.append(title)
        }
        return toastTitle.toString()
    }

    fun checkForFontAndColors() {
        val colorsFile: File = TermuxConstants.TERMUX_COLOR_PROPERTIES_FILE

        // A palette file that cannot be read is not fatal: the terminal keeps the colours it already has,
        // and saying so once is enough. The font is handled the same way, one step below.
        val props = Properties()
        try {
            if (colorsFile.isFile) {
                FileInputStream(colorsFile).use { input -> props.load(input) }
            }
        } catch (e: Exception) {
            Logger.logStackTraceWithMessage(LOG_TAG, "could not read colors.properties", e)
        }

        TerminalColors.COLOR_SCHEME.updateWith(props)
        val session = mActivity.currentSession
        session?.emulator?.mColors?.reset()
        updateBackgroundColor()

        // The font is the file `~/.termux/font.ttf`, read through the one catalogue that knows where it
        // lives and what to fall back to. This used to construct a `FontManager` inline and ask it for a
        // font by *name*, which resolved the wrong way round: the eleven names that shipped no asset
        // returned platform monospace, and the installed file was only read when the name happened to be
        // the bundled one.
        //
        // Deliberately *not* wrapped in a try/catch. It was, and that is what hid the fact that this line
        // threw every time: the catalogue was an un-injected `lateinit` that stayed null, the NPE was
        // swallowed here, and the result looked like a font that simply never updated. `installedTypeface`
        // already falls back to the bundled face when the file is unreadable, so anything that escapes this
        // call is a real defect and should be visible rather than absorbed.
        mActivity.terminalView.setTypeface(mActivity.terminalFonts.installedTypeface())
    }

    fun updateBackgroundColor() {
        if (!mActivity.isVisible) return
        val session = mActivity.currentSession
        if (session != null && session.emulator != null) {
            mActivity.window.decorView.setBackgroundColor(
                session.emulator!!.mColors.mCurrentColors[TextStyle.COLOR_INDEX_BACKGROUND]
            )
        }
    }

    /**
     * Builds the rows shown in the session list.
     *
     * Each row carries the session's live state and working directory, so the list doubles as a health
     * view: a dead session, or one stuck in an unexpected directory, is visible without switching to it.
     */
    private fun buildSessionRows(service: TermuxService): List<SessionRow> {
        val count = service.termuxSessionsSize
        val infos = ArrayList<SessionInfo>(count)
        val names = ArrayList<String?>(count)

        // terminalControl is created during onResume; the session dialog can be opened before that on a
        // cold start, so the lookup degrades rather than throwing.
        val live = if (mActivity.hasTerminalControl) {
            runCatching { mActivity.terminalControl.sessions().associateBy { it.id } }
                .getOrDefault(emptyMap())
        } else {
            emptyMap()
        }

        for (i in 0 until count) {
            val termuxSession = service.getTermuxSession(i) ?: continue
            val terminalSession = termuxSession.terminalSession
            names.add(terminalSession.mSessionName)

            // Same id the live snapshot uses, so a row keeps its identity across a rename and across
            // the session dying. The fallback stays only for a session object the sampler has not
            // reached yet.
            val id = terminalSession.mHandle
            infos.add(
                live[id] ?: SessionInfo(
                    id = id,
                    title = terminalSession.title.orEmpty(),
                    pid = terminalSession.getPid(),
                    isRunning = terminalSession.isRunning,
                    exitStatus = null,
                    cwd = null,
                    isAltBuffer = false,
                    // Without a live snapshot the best available answer is liveness alone.
                    state = if (terminalSession.isRunning) {
                        TerminalState.Idle(0L)
                    } else {
                        TerminalState.Dead(null)
                    },
                ),
            )
        }

        return SessionRowBuilder.build(
            sessions = infos,
            names = names,
            currentIndex = service.getIndexOfSession(mActivity.currentSession),
        )
    }

    /**
     * Show or hide the session list panel.
     *
     * Named after what it replaced so the two extra-keys bindings stay untouched. This used to open an
     * AlertDialog: a dialog covers the terminal, and the terminal is the one thing the list needs beside
     * it, since the list is opened to compare sessions or to see where a switch lands. The dialog also
     * closed on the switch, so checking two sessions meant opening the list twice.
     */
    fun showSessionListDialog() {
        if (mActivity.termuxService == null) return
        mActivity.toggleSessionListPanel()
    }

    /** The rows the panel shows, rebuilt from the live service. */
    override fun rows(): List<SessionRow> {
        val service = mActivity.termuxService ?: return emptyList()
        return buildSessionRows(service)
    }

    /**
     * The panel header.
     *
     * Carries the count because the panel stays open while sessions come and go, and the row that just
     * appeared is the thing the user is looking for.
     */
    override fun title(): String {
        val count = mActivity.termuxService?.termuxSessionsSize ?: 0
        return mActivity.getString(R.string.title_session_list) + "  ·  $count"
    }

    /**
     * Switch to the tapped session, leaving the panel open.
     *
     * The dialog dismissed itself here, which was the whole reason it was annoying: switching to check on
     * a build meant reopening the list to switch back. No explicit refresh is needed — the switch goes
     * through [setCurrentSession], which refreshes the panel.
     */
    override fun onSessionClicked(index: Int) {
        switchToSession(index)
    }

    /**
     * The zero-based position of a session, looked up by the id the row was built with.
     *
     * The panel reports ids rather than positions because it keeps an expansion open across refreshes, and
     * a position captured at build time is wrong by the time the button is pressed if a session was created
     * or finished in between.
     *
     * Matched on [TerminalSession.mHandle]: the id used to be derived from the session name, which a
     * rename rewrites, and from the pid, which is -1 for a session that has already exited — so both
     * a rename and an exit used to make the row stop resolving to its own session.
     */
    private fun indexOfSessionId(id: String): Int {
        val service = mActivity.termuxService ?: return -1
        for (i in 0 until service.termuxSessionsSize) {
            val terminal = service.getTermuxSession(i)?.terminalSession ?: continue
            if (terminal.mHandle == id) return i
        }
        return -1
    }

    /** The [TerminalSession] a row id refers to, or null when the session is gone. */
    private fun sessionForId(id: String): TerminalSession? {
        val index = indexOfSessionId(id)
        return if (index < 0) null else mActivity.termuxService?.getTermuxSession(index)?.terminalSession
    }

    /** The row's actions, dispatched by id so a session created or finished since the row was built
     * cannot be acted on by mistake. */
    override fun onRowAction(sessionId: String, action: SessionRowAction) {
        val session = sessionForId(sessionId) ?: return
        when (action) {
            // Restart the shell in place rather than appending a new session: the row that was tapped
            // stays where it is in the list, and a refresh that appended a session would slowly fill
            // the panel with duplicates.
            SessionRowAction.REFRESH -> restartSession(session)
            SessionRowAction.RENAME -> renameSession(session)
            // Ends the process; the row disappears when the service reports the exit.
            SessionRowAction.FINISH -> finishSession(session)
            // A dead session has no process left, so it only has to be dropped from the list.
            SessionRowAction.CLOSE -> removeFinishedSession(session)
        }
        mSessionListPanel?.refresh()
    }

    /**
     * Ends a session, whether or not it has a process.
     *
     * A session's shell is started by `TerminalSession.updateSize()`, which only runs when the session is
     * attached to the terminal view. A session that was created and never switched to — including one
     * produced by restarting a session that was not the current one — therefore has `mShellPid == 0` and
     * no process at all.
     *
     * Signalling that is not merely useless, it is destructive: `kill(0, SIGKILL)` targets the caller's
     * own process group. `TerminalSession.finishIfRunning()` refuses it, so before this the action did
     * nothing at all for those rows — and no amount of closing and reopening the panel could help,
     * because there was never a process to end.
     *
     * Such a session is simply removed from the list. Nothing is left running, so nothing needs killing.
     */
    private fun finishSession(session: TerminalSession) {
        if (session.getPid() > 0) {
            session.finishIfRunning()
            // The exit arrives asynchronously through onSessionFinished, which removes the row.
            return
        }
        Logger.logDebug(LOG_TAG, "Removing \"${session.mSessionName}\" which has no process to end")
        removeFinishedSession(session)
    }

    /**
     * Replaces a session's shell with a fresh one, in the same list position.
     *
     * The old session is dropped from the service's list **by position, not by asking it to finish**.
     * That distinction is the bug this action had: `finishIfRunning()` only sends SIGKILL, and
     * `TermuxSession.finish()` refuses to do anything while the process still reports itself alive —
     * which it does until the signal is delivered. So the removal was silently a no-op, the new shell
     * was appended *beside* the old one, and every tap of "restart" both grew the list and shifted every
     * row below it. Tapping it repeatedly hit the eight-session cap and crashed.
     *
     * Removing the entry first makes the replacement atomic: the list never contains both shells, so
     * positions never shift and the count never grows.
     *
     * The name is carried over, and the terminal only follows if this session was already the current
     * one — "restart this session" must not also be a jump.
     */
    private fun restartSession(session: TerminalSession) {
        val service = mActivity.termuxService ?: return
        val index = service.getIndexOfSession(session)
        if (index < 0) return

        // A second tap while the first restart is still settling acts on the replacement, whose process
        // may not have started yet. Guarding here keeps that tap from being a no-op that looks like a
        // missed press, and keeps the intermediate state from being torn down and rebuilt again.
        if (!restartGuard.compareAndSet(false, true)) return
        try {
            val name = session.mSessionName
            val workingDirectory = session.getCwd()
            val wasCurrent = session === mActivity.currentSession

            session.finishIfRunning()

            // By position, and before creating the replacement. The service's own remove path would call
            // `finish()`, which declines while the killed process is still winding down — see above.
            val removed = service.removeTermuxSessionAt(index)

            val newTermuxSession = service.createTermuxSession(
                executablePath = null,
                arguments = null,
                stdin = null,
                workingDirectory = workingDirectory,
                isFailSafe = false,
                sessionName = name,
            )
            val newTerminalSession = newTermuxSession?.terminalSession
            if (newTermuxSession == null || newTerminalSession == null) {
                // The shell could not be started. The old one was already dropped from the list, so
                // putting it back keeps the row count honest rather than losing an entry on a failure.
                removed?.let { service.insertTermuxSession(it, index) }
                mActivity.showToast(mActivity.getString(R.string.msg_restart_failed), true)
                mSessionListPanel?.refresh()
                return
            }
            if (!name.isNullOrBlank()) newTerminalSession.mSessionName = name

            // A session's process is started by `updateSize()`, which runs only when the session is
            // attached to the terminal view. Restarting a session that was *not* the current one
            // therefore produced a session with no shell at all: it looked alive (`isRunning` is
            // `pid != -1`) but had no process, so "Finish" could never end it and reopening the panel
            // could not help either — there was nothing running to stop.
            //
            // Attaching is what starts it, and `attachSession` calls `updateSize` synchronously, so the
            // process exists by the time it returns. The previous session is re-attached immediately
            // afterwards, which is what keeps a background restart from moving the user.
            if (!wasCurrent) {
                val previous = mActivity.currentSession
                setCurrentSession(newTerminalSession)
                if (previous != null) setCurrentSession(previous)
            } else {
                setCurrentSession(newTerminalSession)
            }

            // Put it back where the old one was, so a restart cannot reorder the list.
            service.moveTermuxSessionTo(newTermuxSession, index)

            // Tells the panel that the row which was expanded is now this session. The replacement has
            // a new handle, so without this the expansion was dropped and the row's actions became
            // unreachable.
            mSessionListPanel?.refresh(keepExpandedFor = session.mHandle)
        } finally {
            restartGuard.set(false)
        }
    }

    override fun onNewSessionRequested() {
        // Stays open: creating a session is usually the first of several things to do. The service reports
        // the new session through termuxSessionListNotifyUpdated().
        addNewSession(false, null)
    }

    /**
     * Opens the one settings screen from the session panel's header.
     *
     * The panel is the entry point that survives the toolbar being switched off, so it has to be able to
     * reach the screen that switches it back on.
     */
    override fun onOpenSettingsRequested() {
        com.termux.shared.activity.ActivityUtils.startActivity(
            mActivity,
            android.content.Intent(
                mActivity,
                com.termux.app.ui.settings.ComposeSettingsActivity::class.java,
            ),
        )
    }

    /**
     * Whether another session may be created.
     *
     * The panel disables its footer button from this rather than from a fixed number, so raising
     * `max-terminal-sessions` also raises what the button allows, and closing a row re-enables it.
     */
    override fun canCreateSession(): Boolean {
        val service = mActivity.termuxService ?: return false
        return service.termuxSessionsSize < maxSessions()
    }

    /**
     * Asks before killing shells the user is not looking at.
     *
     * Both bulk actions are unrecoverable in the sense that matters here: a running build or an ssh session
     * with unsent input is gone, and the panel makes it one tap from a thumb. The row-level "finish" skips
     * this because its target is named on the row.
     */
    private fun confirmFinishSessions(all: Boolean) {
        val service = mActivity.termuxService ?: return
        if (service.termuxSessionsSize < 2) return

        AlertDialog.Builder(mActivity)
            .setTitle(R.string.title_finish_sessions)
            .setMessage(if (all) R.string.msg_finish_all_sessions else R.string.msg_finish_other_sessions)
            .setPositiveButton(android.R.string.ok) { _, _ -> finishSessions(service, all) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun finishSessions(service: TermuxService, all: Boolean) {
        val current = mActivity.currentSession
        service.termuxSessions
            .filter { all || it.terminalSession !== current }
            .forEach { it.terminalSession.finishIfRunning() }
        mSessionListPanel?.refresh()
    }

    /** The row actions are dispatched above; the hint it used to retire is gone with the status line. */

    /**
     * Opens the session template picker.
     *
     * Selecting a template creates a session in the template's directory and, if it defines one, types
     * its first command. Long-pressing a user template offers deletion.
     */
    private fun showSessionTemplateDialog() {
        val service = mActivity.termuxService ?: return
        val store = SessionTemplateStore(mActivityTemplateFile())
        val templates = store.load()
        if (templates.isEmpty()) {
            mActivity.showToast(mActivity.getString(R.string.template_none), true)
            return
        }

        val labels = templates.map { template ->
            buildString {
                // Built-in presets show their translated name; user templates keep whatever they were
                // saved with — those are the user's own words.
                append(
                    SessionTemplates.builtinNameRes(template)
                        ?.let { mActivity.getString(it) } ?: template.name
                )
                template.workingDirectory?.let { append("  ·  ").append(it) }
                template.initialCommand?.let { append("  ›  ").append(it.take(40)) }
            }
        }.toTypedArray()

        AlertDialog.Builder(mActivity)
            .setTitle(R.string.action_new_from_template)
            .setItems(labels) { _, which ->
                launchFromTemplate(service, templates[which])
            }
            .setNeutralButton(R.string.action_manage_templates, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
            .apply {
                setOnShowListener {
                    getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                        dismiss()
                        showManageTemplatesDialog(store)
                    }
                }
            }
            .show()
    }

    /** Creates a session from [template] and runs its initial command once the shell is ready. */
    private fun launchFromTemplate(service: TermuxService, template: SessionTemplates.Template) {
        val limit = maxSessions()
        if (service.termuxSessionsSize >= limit) {
            mActivity.showToast(mActivity.getString(R.string.msg_max_terminals_reached, limit), true)
            return
        }

        val workingDirectory = template.workingDirectory?.let {
            if (it.startsWith("~")) mActivity.properties?.getDefaultWorkingDirectory() ?: it else it
        } ?: mActivity.currentSession?.getCwd()

        val newTermuxSession = service.createTermuxSession(
            null,
            null,
            null,
            workingDirectory,
            false,
            template.name,
        ) ?: return
        val terminalSession = newTermuxSession.terminalSession
        setCurrentSession(terminalSession)

        val command = SessionTemplates.launchCommand(template) ?: return
        // The shell needs a moment to start before input is accepted.
        mActivity.lifecycleScope.launch {
            kotlinx.coroutines.delay(TEMPLATE_START_DELAY_MS)
            terminalSession.write(command + "\r")
        }
    }

    /** Lists templates with the ability to delete user-defined ones. */
    private fun showManageTemplatesDialog(store: SessionTemplateStore) {
        val templates = store.load()
        val labels = templates.map { template ->
            val displayName = SessionTemplates.builtinNameRes(template)
                ?.let { mActivity.getString(it) } ?: template.name
            if (template.isBuiltin) {
                mActivity.getString(R.string.template_builtin_label, displayName)
            } else {
                displayName
            }
        }.toTypedArray()

        AlertDialog.Builder(mActivity)
            .setTitle(R.string.action_manage_templates)
            .setItems(labels) { _, which ->
                val template = templates[which]
                if (template.isBuiltin) {
                    mActivity.showToast(mActivity.getString(R.string.template_builtin_undeletable), false)
                } else {
                    confirmDeleteTemplate(store, template)
                }
            }
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun confirmDeleteTemplate(store: SessionTemplateStore, template: SessionTemplates.Template) {
        AlertDialog.Builder(mActivity)
            .setTitle(R.string.template_delete_title)
            .setMessage(template.name)
            .setPositiveButton(R.string.template_delete_confirm) { _, _ ->
                store.delete(template.id)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Template storage lives in app-private files, not in the user's home directory. */
    private fun mActivityTemplateFile(): java.io.File =
        java.io.File(mActivity.filesDir, "session-templates.json")

    /**
     * How many sessions may be open at once.
     *
     * Was a hardcoded 8 inherited from upstream, with no explanation and no way to change it. It is a
     * resource bound, not a protocol limit — each session is a shell process plus its scrollback — so it
     * is now `max-terminal-sessions` in `termux.properties`, defaulting to 32.
     *
     * Falls back to the default when properties are unavailable, so a session can always be created.
     */
    private fun maxSessions(): Int =
        runCatching {
            mActivity.properties?.getMaxTerminalSessions()
                ?: TermuxPropertyConstants.DEFAULT_IVALUE_MAX_TERMINAL_SESSIONS
        }.getOrDefault(TermuxPropertyConstants.DEFAULT_IVALUE_MAX_TERMINAL_SESSIONS)

    companion object {
        private const val LOG_TAG = "TermuxTerminalSessionActivityClient"

        /**
         * Whether the UI palette should be the dark one, decided before any session exists.
         *
         * [setActivityTheme][com.termux.app.TermuxActivity] runs before the service is bound, so this
         * cannot ask the emulator. It reads the same `colors.properties` that
         * [checkForFontAndColors] later applies, and falls back to the built-in scheme's background
         * when the file is absent. A failure here must never prevent the activity from starting, so
         * every problem resolves to "dark", which is the default terminal.
         */
        @JvmStatic
        fun preferredPaletteIsDark(context: android.content.Context): Boolean = try {
            val props = java.util.Properties()
            val file = TermuxConstants.TERMUX_COLOR_PROPERTIES_FILE
            if (file.isFile) {
                java.io.FileInputStream(file).use { props.load(it) }
            }
            val background = if (file.isFile && props.getProperty("background") != null) {
                TerminalColors.parse(props.getProperty("background")).takeIf { it != 0 }
            } else {
                null
            } ?: com.termux.terminal.TerminalColors.COLOR_SCHEME.mDefaultColors[
                com.termux.terminal.TextStyle.COLOR_INDEX_BACKGROUND
            ]
            com.termux.shared.theme.TermuxUiColorScheme.isDarkBackground(background)
        } catch (e: Exception) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to resolve the preferred palette", e)
            true
        }

        /**
         * The colour the terminal will paint behind its text, resolved before any session exists.
         *
         * Same source and same fallback as [preferredPaletteIsDark], which only needs the light/dark
         * answer. The window background behind the translucent status bar needs the actual colour, or a
         * light terminal keeps a black strip above it.
         */
        @JvmStatic
        fun preferredTerminalBackgroundColor(context: android.content.Context): Int = try {
            val props = java.util.Properties()
            val file = TermuxConstants.TERMUX_COLOR_PROPERTIES_FILE
            if (file.isFile) {
                java.io.FileInputStream(file).use { props.load(it) }
            }
            if (file.isFile && props.getProperty("background") != null) {
                TerminalColors.parse(props.getProperty("background")).takeIf { it != 0 }
            } else {
                null
            } ?: com.termux.terminal.TerminalColors.COLOR_SCHEME.mDefaultColors[
                com.termux.terminal.TextStyle.COLOR_INDEX_BACKGROUND
            ]
        } catch (e: Exception) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to resolve the terminal background", e)
            com.termux.terminal.TerminalColors.COLOR_SCHEME.mDefaultColors[
                com.termux.terminal.TextStyle.COLOR_INDEX_BACKGROUND
            ]
        }

        /** How long to wait for a new shell before typing a template's initial command. */
        private const val TEMPLATE_START_DELAY_MS: Long = 350L

        /** Maximum entries shown in the history dialog. */
        private const val HISTORY_DIALOG_LIMIT: Int = 100
    }
}
