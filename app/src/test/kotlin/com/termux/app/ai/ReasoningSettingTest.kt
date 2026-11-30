package com.termux.app.ai

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests for the reasoning setting.
 *
 * The requirement has two halves that are easy to get wrong in opposite directions: the setting must be
 * off by default, and when it is on the thinking must still not appear as message text. The second half
 * is what the parser tests pin; this file pins the first, plus the fact that the state the panel reads
 * actually carries the setting.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ReasoningSettingTest {

    private fun config(): AiConfig {
        val context = org.robolectric.RuntimeEnvironment.getApplication() as Context
        // The instance is a process-wide singleton, so it would otherwise carry the previous test's
        // values and the "off by default" assertion would depend on test order.
        @Suppress("UNCHECKED_CAST")
        val field = AiConfig::class.java.getDeclaredField("instance")
        field.isAccessible = true
        field.set(null, null)
        return AiConfig.get(context)
    }

    @Test
    fun `reasoning is off by default`() {
        // A user who has never opened settings must not have their replies padded with thinking they did
        // not ask for, and must not pay the latency of a model that reasons.
        assertFalse(config().reasoning)
    }

    @Test
    fun `the setting round-trips`() {
        val config = config()
        config.reasoning = true
        assertTrue(config.reasoning)
        config.reasoning = false
        assertFalse(config.reasoning)
    }

    @Test
    fun `the setting is independent of the confirmation switches`() {
        // Easy to wire to the wrong key; the four switches are bound in one method.
        val config = config()
        config.reasoning = true
        config.confirmCommands = true
        config.confirmFileEdits = true

        config.reasoning = false

        assertTrue("turning reasoning off must not touch the confirms", config.confirmCommands)
        assertTrue(config.confirmFileEdits)
    }

    @Test
    fun `enabling reasoning does not by itself make the assistant usable`() {
        // Reasoning is a behaviour, not a configuration: it must not stand in for an endpoint.
        val config = config()
        config.enabled = false
        config.reasoning = true
        assertFalse(config.isUsable())
    }

    @Test
    fun `a message records how much reasoning happened, not the reasoning`() {
        // The message model carries a count. Keeping the text there is what put the thinking in the
        // bubble and made it jitter while it streamed.
        val message = TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = "answer", reasoningChars = 812)
        assertEquals(812, message.reasoningChars)
        assertEquals("answer", message.text)
        assertFalse(
            "the transcript must not contain the thinking",
            message.text.contains("812"),
        )
    }

    @Test
    fun `a message without reasoning is indistinguishable from before`() {
        val message = TurnMessage(role = ChatMsg.ROLE_ASSISTANT, text = "answer")
        assertEquals(0, message.reasoningChars)
    }

    @Test
    fun `session state carries the setting so the panel can render it`() {
        val state = SessionState(reasoningEnabled = true)
        assertTrue(state.reasoningEnabled)
        assertFalse(SessionState().reasoningEnabled)
    }
}
