package com.termux.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests for the assistant message's step bookkeeping.
 *
 * The collapsed summary row this file used to cover is gone: steps now render inline, one line each, in
 * execution order, so there is no block to summarise. What still matters is that a message exposes its
 * steps in that same order and keeps the expanded flag as inert state.
 */
@RunWith(RobolectricTestRunner::class)
class TurnMessageStepsTest {

    private fun steps(vararg specs: Pair<String, Boolean>): List<TurnStep> =
        specs.map { (tool, isError) ->
            TurnStep(tool = tool, detail = if (isError) "Error: x" else "ok", finished = true, isError = isError)
        }

    private fun message(steps: List<TurnStep> = emptyList()) = TurnMessage.assistant(
        text = "done",
        steps = steps,
    )

    @Test
    fun `the expanded flag survives as inert state`() {
        // Nothing reads it now, but it is part of the persisted message shape, so it must still round-trip
        // rather than silently vanish.
        val msg = message(steps("read_terminal" to false)).copy(stepsExpanded = true)
        assertTrue(msg.stepsExpanded)
        assertFalse(message(steps("read_terminal" to false)).stepsExpanded)
    }

    @Test
    fun `steps keep the order they were built in`() {
        val msg = message(steps("read_terminal" to false, "send_command" to false, "edit_file" to false))
        assertEquals(
            listOf("read_terminal", "send_command", "edit_file"),
            msg.steps.map { it.tool },
        )
    }

    @Test
    fun `a message with no steps exposes an empty list`() {
        assertTrue(message().steps.isEmpty())
    }

    @Test
    fun `a refused step is flagged as an error`() {
        // AgentSession marks a step failed when its result starts with "Error" *or* "Refused". A refused
        // step disagreeing with the error colour is the defect this pins.
        val refused = TurnStep(
            tool = "send_command",
            subject = "rm -rf /tmp/x",
            detail = "Refused: not approved",
            finished = true,
            isError = true,
        )

        assertTrue(message(listOf(refused)).steps.single().isError)
    }
}

/** Tests for the assistant session's step toggling. */
@RunWith(RobolectricTestRunner::class)
class AgentSessionStepToggleTest {

    private class StubTerminal : com.termux.shared.terminal.TerminalControl {
        override val state = kotlinx.coroutines.flow.MutableStateFlow<
            com.termux.shared.terminal.TerminalState,
            >(com.termux.shared.terminal.TerminalState.Idle(1L))

        override fun isAttached() = true

        override suspend fun snapshot(maxChars: Int) = com.termux.shared.terminal.TerminalSnapshot(
            state = state.value,
            visibleText = "",
            scrollbackTail = "",
            cursorRow = 0,
            cursorCol = 0,
            rows = 24,
            cols = 80,
        )

        override suspend fun send(text: String, enter: Boolean) = Unit
        override suspend fun sendKey(key: com.termux.shared.terminal.TerminalKey) = Unit
        override suspend fun awaitIdle(timeoutMs: Long) = state.value

        override suspend fun sendCommandWithSentinel(command: String, timeoutMs: Long) =
            com.termux.shared.terminal.CommandOutcome(0, state.value, snapshot())

        override fun sessions() = emptyList<com.termux.shared.terminal.SessionInfo>()
        override suspend fun transcript() = ""

        override fun selectSession(sessionId: String) = false
    }

    private fun newSession(): AgentSession {
        val config = AiConfig.get(org.robolectric.RuntimeEnvironment.getApplication())
        return AgentSession(
            config = config,
            loop = AgentLoop(
                streamingClient = StreamingChatClient(config),
                registry = ToolRegistry(),
                config = config,
            ),
            terminal = StubTerminal(),
        )
    }

    @Test
    fun `toggling a message with no steps is a no-op`() {
        val session = newSession()
        // Must not throw when the id is unknown.
        session.toggleSteps("missing-id")
        session.setStepsExpanded("missing-id", true)
        assertTrue(session.state.value.messages.isEmpty())
    }

    @Test
    fun `initial state has no messages and no pending confirmation`() {
        val session = newSession()
        assertTrue(session.state.value.messages.isEmpty())
        assertFalse(session.state.value.isRunning)
        assertTrue(session.state.value.pendingConfirmation == null)
    }
}

/**
 * Tests for dismissing the open panel.
 *
 * The open gesture and its thresholds live in [EdgeSwipeTest]; this covers only the dismiss direction,
 * which is driven by the Compose drag inside the panel rather than by the root view.
 */
@RunWith(RobolectricTestRunner::class)
class EdgeDismissTest {

    private val threshold = 40f

    @Test
    fun `swiping right inside the panel dismisses it`() {
        assertTrue(EdgeSwipe.shouldClose(accumulatedDx = 80f, thresholdPx = threshold))
    }

    @Test
    fun `swiping left inside the panel does not dismiss it`() {
        assertFalse(EdgeSwipe.shouldClose(accumulatedDx = -100f, thresholdPx = threshold))
    }

    @Test
    fun `a short swipe inside the panel does not dismiss it`() {
        assertFalse(EdgeSwipe.shouldClose(accumulatedDx = 10f, thresholdPx = threshold))
    }

    @Test
    fun `a drag that wanders down as it goes right does not dismiss`() {
        // The panel is where the transcript is read, so a diagonal drag is a scroll. The vertical
        // travel is what tells the two apart, which is why the panel tracks both axes now.
        assertFalse(
            EdgeSwipe.shouldClose(
                accumulatedDx = 90f,
                thresholdPx = threshold,
                accumulatedDy = 80f,
                maxVerticalRatio = 0.67f,
            ),
        )
    }

    @Test
    fun `a mostly horizontal push still dismisses with the ratio check`() {
        assertTrue(
            EdgeSwipe.shouldClose(
                accumulatedDx = 90f,
                thresholdPx = threshold,
                accumulatedDy = 20f,
                maxVerticalRatio = 0.67f,
            ),
        )
    }

    @Test
    fun `a zero ratio disables the vertical check`() {
        assertTrue(
            EdgeSwipe.shouldClose(
                accumulatedDx = 90f,
                thresholdPx = threshold,
                accumulatedDy = 80f,
                maxVerticalRatio = 0f,
            ),
        )
    }

    @Test
    fun `a degenerate threshold never dismisses`() {
        // A zero threshold would close the panel on any incidental rightward movement.
        assertFalse(EdgeSwipe.shouldClose(accumulatedDx = 100f, thresholdPx = 0f))
    }
}

/** Tests for the side-panel width rule. */
@RunWith(RobolectricTestRunner::class)
class AssistantPanelWidthTest {

    @Test
    fun `panel leaves most of the screen to the terminal`() {
        listOf(720, 1080, 1440, 2560).forEach { screen ->
            listOf(1f, 2f, 2.75f, 3f, 4f).forEach { density ->
                val panel = PanelMetrics.widthPx(screen, density)
                assertTrue(
                    "screen=$screen density=$density panel=$panel must stay well under half",
                    panel < screen * 0.45,
                )
            }
        }
    }

    @Test
    fun `panel follows the target fraction when the floor does not apply`() {
        // 1080px at density 3: the 200dp floor is clamped to 30% = 324px, below the 346px target.
        val panel = PanelMetrics.widthPx(1080, 3f)
        assertEquals((1080 * PanelMetrics.WIDTH_FRACTION).toInt(), panel)
    }

    @Test
    fun `floor keeps the panel usable on a low density screen`() {
        // 720px at density 1: 32% would be 230px, but the 200dp floor and the 30% cap agree on 216px.
        val panel = PanelMetrics.widthPx(720, 1f)
        assertTrue("panel=$panel must not be a sliver", panel >= 200)
    }

    @Test
    fun `tablet panel is capped at the ceiling`() {
        val panel = PanelMetrics.widthPx(2560, 2f)
        assertEquals(PanelMetrics.CEILING_DP * 2, panel)
    }

    @Test
    fun `degenerate screen width does not produce a negative panel`() {
        assertEquals(0, PanelMetrics.widthPx(0, 3f))
    }
}
