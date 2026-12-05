package com.termux.app.ai

import android.widget.FrameLayout
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.termux.app.terminal.PanelAnimation
import com.termux.shared.logger.Logger
import com.termux.shared.terminal.TerminalControl
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Mounts the assistant panel into an existing container.
 *
 * This is the only app-side integration point besides [com.termux.app.TermuxActivity]'s call to
 * [AiAssistant.attach]: everything about how the panel looks and behaves lives in the `ai` package.
 */
class AiPanelController(
    private val lifecycleOwner: LifecycleOwner,
    private val container: FrameLayout,
    private val terminal: TerminalControl,
    /** True on narrow screens, where labels are abbreviated to fit the side panel. */
    private val compact: Boolean = false,
    /**
     * Resolves the palette from the colours the terminal is rendering with.
     *
     * Read inside the composition, so a theme change or an OSC 4 sequence repaints the panel instead of
     * leaving it in the colours it was first mounted with.
     */
    private val paletteProvider: () -> com.termux.shared.theme.TermuxUiColorScheme.Scheme? = { null },
) {

    companion object {
        private const val LOG_TAG = "AiPanelController"
    }

    private var session: AgentSession? = null
    private var composeView: ComposeView? = null
    private var runningJob: Job? = null

    /**
     * Writes the transcript to a file the user picks.
     *
     * Registered here rather than inside the panel: `rememberLauncherForActivityResult` needs an
     * `ActivityResultRegistryOwner` in the composition, and several tests mount the panel into a bare
     * `FrameLayout` that has none. Keeping the launcher on the activity also means exactly one
     * registration for the panel's lifetime, instead of one per recomposition.
     *
     * Null when the lifecycle owner is not a ComponentActivity, in which case the header omits the
     * action rather than offering one that cannot work.
     */
    private val exporter: ChatExporter? = (lifecycleOwner as? androidx.activity.ComponentActivity)
        ?.let { ChatExporter(it, lifecycleOwner.lifecycleScope) }

    @Volatile
    private var panelVisible = false

    /**
     * When the panel was last shown, in elapsed realtime milliseconds.
     *
     * The panel opens under a finger that is still moving, and the dismiss gesture has to stay disarmed
     * until that gesture is over. Driving it from a value the controller resets on every show is what
     * makes the pause apply to the second and later openings too: a `LaunchedEffect(Unit)` inside the
     * panel would only ever run for the first one, because hiding the panel hides the container rather
     * than disposing the Compose tree.
     */
    private val openedAtMs = mutableStateOf(0L)

    /** The assistant session backing the panel, creating it on first use. */
    fun session(): AgentSession? {
        session?.let { return it }
        val created = AiAssistant.createSession() ?: return null
        // Filesystem tools are confined to the Termux home directory. Shared storage is deliberately
        // not included: it holds the user's photos and documents, which an assistant has no reason to
        // rewrite without being asked explicitly.
        created.fileRoots = listOf(com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH)
        session = created
        return created
    }

    /** True when the panel can be shown. */
    fun isAvailable(): Boolean = AiAssistant.isAvailable()

    /** True when the panel is currently showing. */
    fun isVisible(): Boolean = panelVisible

    /** Toggles the panel's visibility, mounting the Compose view on first show. */
    fun toggle() {
        if (panelVisible) hide() else show()
    }

    /**
     * Shows the panel, sliding it in from the right edge.
     *
     * @param dragProgressPx how far the opening gesture had already pulled the sheet inwards, so the
     *   animation resumes from there instead of starting at the edge.
     */
    fun show(dragProgressPx: Float = 0f) {
        val current = session() ?: run {
            Logger.logWarn(LOG_TAG, "Assistant not configured; ignoring show request")
            return
        }
        val view = composeView ?: createComposeView(current).also {
            composeView = it
            container.addView(
                it,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }
        // The container itself starts hidden; both it and the child must be made visible, otherwise the
        // panel is present in the tree but never drawn.
        container.visibility = android.view.View.VISIBLE
        view.visibility = android.view.View.VISIBLE
        panelVisible = true
        openedAtMs.value = android.os.SystemClock.elapsedRealtime()

        // Picks up the conversation from last time. Idempotent inside the session, so re-opening the panel
        // while a turn is in flight does not reload over it.
        lifecycleOwner.lifecycleScope.launch {
            runCatching { current.restoreLatest() }
                .onFailure { Logger.logError(LOG_TAG, "could not restore the conversation: ${it.message}") }
        }

        // A side sheet that snaps into place is hard to follow: the terminal beside it changes width
        // instantly and there is no cue about where the panel came from. Sliding it in from its own edge
        // makes the movement legible and ties it to the gesture that opened it.
        //
        // Shared with the session panel to the left: same duration, same curve, same fade, so opening one
        // after the other does not read as two different UIs. Starts where the opening drag left it so the
        // animation finishes the distance the finger already covered rather than replaying the whole slide.
        val width = container.width.toFloat().takeIf { it > 0f } ?: 0f
        val startX = if (dragProgressPx > 0f) {
            PanelAnimation.revealStartOffset(width, dragProgressPx)
        } else {
            width
        }
        PanelAnimation.slide(
            view = container,
            fromX = startX,
            toX = 0f,
            fromAlpha = if (dragProgressPx > 0f) 1f else 0.85f,
            toAlpha = 1f,
            reveal = true,
        )
    }

    /** Hides the panel, sliding it back out. Cancels any in-flight turn. */
    fun hide() {
        panelVisible = false
        // History is a view of the panel, not a state that outlives it: the next opening should show the
        // conversation, not the list.
        historyOpen.value = false
        stop()

        val onHidden = {
            // Only collapse if nothing re-opened the panel while the animation was running.
            if (!panelVisible) {
                composeView?.visibility = android.view.View.GONE
                container.visibility = android.view.View.GONE
                container.alpha = 1f
                container.translationX = 0f
            }
        }

        val width = container.width
        if (width <= 0) {
            // Never laid out (or already gone): there is nothing to animate.
            onHidden()
            return
        }

        PanelAnimation.slide(
            view = container,
            fromX = container.translationX,
            toX = width.toFloat(),
            fromAlpha = container.alpha,
            toAlpha = 0.9f,
            reveal = false,
            onEnd = onHidden,
        )
    }

    /** True when the panel is showing the conversation history rather than the transcript. */
    private val historyOpen = mutableStateOf(false)

    /**
     * Handles the back key while the panel is visible.
     *
     * @return true when consumed. History is a level deeper than the transcript, so backing out of it
     *   returns to the transcript before it puts the panel away — the same order the user walked in.
     */
    fun handleBack(): Boolean {
        if (!panelVisible) return false
        if (historyOpen.value) {
            historyOpen.value = false
            return true
        }
        hide()
        return true
    }

    /** Shows the history list. */
    fun openHistory() {
        historyOpen.value = true
    }

    /** Cancels the current turn, if any. */
    fun stop() {
        runningJob?.cancel()
        runningJob = null
    }

    /** Releases resources. */
    fun dispose() {
        stop()
        composeView?.let { container.removeView(it) }
        composeView = null
        session?.close()
        session = null
        // Releases the picker's registry entry. The launcher was registered against the activity, not
        // the compose tree, so it outlives this controller unless it is told otherwise.
        exporter?.dispose()
    }

    private fun createComposeView(current: AgentSession): ComposeView {
        // Compose resolves the view tree owners by walking up from the ComposeView to its nearest
        // ancestors. Setting them on the ComposeView is not enough when it has not been attached to a
        // window yet, so they are set on the container first; Compose then finds them while detached.
        container.setViewTreeLifecycleOwner(lifecycleOwner)
        (lifecycleOwner as? androidx.savedstate.SavedStateRegistryOwner)?.let {
            container.setViewTreeSavedStateRegistryOwner(it)
        }
        (lifecycleOwner as? androidx.lifecycle.ViewModelStoreOwner)?.let {
            container.setViewTreeViewModelStoreOwner(it)
        }

        return ComposeView(container.context).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            (lifecycleOwner as? androidx.savedstate.SavedStateRegistryOwner)?.let {
                setViewTreeSavedStateRegistryOwner(it)
            }
            (lifecycleOwner as? androidx.lifecycle.ViewModelStoreOwner)?.let {
                setViewTreeViewModelStoreOwner(it)
            }
            setContent {
                // `remember`, and this was missing.
                //
                // `mutableStateOf` in the body without `remember` builds a *new* state object on every
                // recomposition, each seeded from whatever the flow held at that instant. The panel
                // recomposes once per streamed token, so this was discarding and rebuilding the
                // header's state on every token — pointless work in the hot path, and a way for the
                // header to lag or flicker between "idle" and "running" while a turn was in flight.
                var terminalState by remember { mutableStateOf(terminal.state.value) }
                LaunchedEffect(Unit) {
                    terminal.state.collect { terminalState = it }
                }
                val panelState by current.state.collectAsState()
                // Held by the controller rather than by the composition, because the back key has to be
                // able to leave history mode and the key handler has no access to the composition.
                val historyMode by historyOpen
                // The history list is only read while it is on screen. Keying the flow on the mode rebuilds
                // it when the view opens, and gives an empty flow otherwise, so a live turn's writes do not
                // re-query a list nobody is looking at.
                val conversationFlow = remember(historyMode, current) {
                    if (historyMode) {
                        historyStore(current)?.conversations()
                            ?: kotlinx.coroutines.flow.flowOf(emptyList())
                    } else {
                        kotlinx.coroutines.flow.flowOf(emptyList())
                    }
                }
                val conversations by conversationFlow.collectAsState(initial = emptyList())

                AiPanel(
                    state = panelState,
                    terminalState = terminalState,
                    onSend = { text -> send(current, text) },
                    onStop = { stop() },
                    onConfirm = { approved -> current.answerConfirmation(approved) },
                    onReset = { current.reset() },
                    onClose = { hide() },
                    onExport = { exportTranscript(panelState) },
                    compact = compact,
                    openedAtMs = openedAtMs.value,
                    palette = paletteProvider(),
                    onNewConversation = {
                        stop()
                        current.reset()
                        historyOpen.value = false
                    },
                    onOpenHistory = { historyOpen.value = true },
                    historyMode = historyMode,
                    conversations = conversations,
                    currentConversationId = current.conversationId(),
                    onOpenConversation = { id ->
                        stop()
                        historyOpen.value = false
                        lifecycleOwner.lifecycleScope.launch {
                            runCatching { current.open(id) }
                                .onFailure {
                                    Logger.logError(LOG_TAG, "could not open $id: ${it.message}")
                                }
                        }
                    },
                    onDeleteConversation = { id ->
                        lifecycleOwner.lifecycleScope.launch {
                            runCatching {
                                historyStore(current)?.delete(id)
                                // Deleting the open conversation leaves the panel showing a transcript
                                // that no longer exists, so it starts fresh rather than pretending.
                                if (id == current.conversationId()) current.reset()
                            }.onFailure {
                                Logger.logError(LOG_TAG, "could not delete $id: ${it.message}")
                            }
                        }
                    },
                    onExportConversation = { id ->
                        lifecycleOwner.lifecycleScope.launch {
                            runCatching { exportStored(current, id) }
                                .onFailure {
                                    Logger.logError(LOG_TAG, "could not export $id: ${it.message}")
                                }
                        }
                    },
                    onTogglePinConversation = { id, pinned ->
                        lifecycleOwner.lifecycleScope.launch {
                            runCatching { historyStore(current)?.setPinned(id, pinned) }
                                .onFailure {
                                    Logger.logError(LOG_TAG, "could not pin $id: ${it.message}")
                                }
                        }
                    },
                    onCloseHistory = { historyOpen.value = false },
                )
            }
        }
    }

    /**
     * The store this session writes to.
     *
     * Read from the session rather than opened here: the session owns the database handle for its own
     * lifetime, and a second store instance in the controller would be a second connection to the same file
     * for no reason.
     */
    private fun historyStore(current: AgentSession): AssistantStore? =
        runCatching { AssistantDatabaseFactory.store(container.context) }
            .onFailure { Logger.logError(LOG_TAG, "database unavailable: ${it.message}") }
            .getOrNull()

    /**
     * Writes one stored conversation to a file the user picks.
     *
     * Reuses [ChatExporter] and [ChatTranscript]; only the source of the messages changes, so the file is
     * the same format whether it came from the screen or from the history list.
     */
    private suspend fun exportStored(current: AgentSession, conversationId: String) {
        val exporter = exporter ?: run {
            Logger.logWarn(LOG_TAG, "export requested but no document picker is available")
            return
        }
        val store = historyStore(current) ?: return
        val messages = store.load(conversationId)
        if (messages.isEmpty()) {
            Logger.logWarn(LOG_TAG, "export of $conversationId skipped: it has no messages")
            return
        }
        val config = AiConfig.get(container.context)
        exporter.launch(exporter.suggestedName()) {
            ChatTranscript.toJson(
                messages = messages,
                meta = ChatTranscript.Meta(
                    exportedAtMs = System.currentTimeMillis(),
                    model = config.model,
                    endpoint = config.apiUrl,
                ),
            )
        }
    }

    private fun send(current: AgentSession, text: String) {
        runningJob?.cancel()
        runningJob = lifecycleOwner.lifecycleScope.launch {
            try {
                current.send(text)
            } catch (e: Exception) {
                Logger.logError(LOG_TAG, "assistant turn failed: ${e.message}")
            }
        }
    }

    /**
     * Opens the save dialog for the transcript currently on screen, then writes it wherever the user
     * chose.
     *
     * The document is produced inside the callback rather than captured now, so the file reflects what
     * the user was looking at when they confirmed a destination — a turn can finish while the picker is
     * open.
     */
    private fun exportTranscript(state: SessionState) {
        val exporter = exporter ?: run {
            Logger.logWarn(LOG_TAG, "export requested but no document picker is available")
            return
        }
        val config = AiConfig.get(container.context)
        exporter.launch(exporter.suggestedName()) {
            ChatTranscript.toJson(
                messages = state.messages,
                meta = ChatTranscript.Meta(
                    exportedAtMs = System.currentTimeMillis(),
                    model = config.model,
                    endpoint = config.apiUrl,
                ),
            )
        }
    }
}
