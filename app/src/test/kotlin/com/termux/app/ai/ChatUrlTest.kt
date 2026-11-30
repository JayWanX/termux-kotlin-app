package com.termux.app.ai

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Tests for turning what the user typed into the URL that is actually called.
 *
 * The endpoint field accepts a base URL or the full chat-completions route. Getting this wrong is
 * invisible: the request 404s with an HTML body, the stream parser finds no deltas, and the panel
 * shows an empty turn — which reads exactly like the model ignoring the message.
 */
class ChatUrlTest {

    @Test
    fun `a base ending in v1 gains the route`() {
        assertEquals(
            "http://127.0.0.1:8900/v1/chat/completions",
            StreamingChatClient.resolveChatUrl("http://127.0.0.1:8900/v1"),
        )
    }

    @Test
    fun `a full route is left alone`() {
        assertEquals(
            "http://127.0.0.1:8900/v1/chat/completions",
            StreamingChatClient.resolveChatUrl("http://127.0.0.1:8900/v1/chat/completions"),
        )
    }

    @Test
    fun `a bare host gains v1 and the route`() {
        assertEquals(
            "http://127.0.0.1:11434/v1/chat/completions",
            StreamingChatClient.resolveChatUrl("http://127.0.0.1:11434"),
        )
    }

    @Test
    fun `a trailing slash is tolerated`() {
        assertEquals(
            "http://127.0.0.1:8900/v1/chat/completions",
            StreamingChatClient.resolveChatUrl("http://127.0.0.1:8900/v1/"),
        )
    }

    @Test
    fun `surrounding whitespace is trimmed`() {
        assertEquals(
            "https://api.deepseek.com/chat/completions",
            StreamingChatClient.resolveChatUrl("  https://api.deepseek.com/chat/completions \n"),
        )
    }

    @Test
    fun `the bundled presets resolve without duplication`() {
        // Every preset url is already a full route; none may gain a second /chat/completions.
        AiConfig.PRESETS.filter { it.apiUrl.isNotBlank() }.forEach { preset ->
            assertEquals(preset.label, preset.apiUrl, StreamingChatClient.resolveChatUrl(preset.apiUrl))
        }
    }

    @Test
    fun `an empty endpoint stays empty rather than becoming a bogus url`() {
        assertEquals("", StreamingChatClient.resolveChatUrl(""))
        assertEquals("", StreamingChatClient.resolveChatUrl("   "))
    }
}
