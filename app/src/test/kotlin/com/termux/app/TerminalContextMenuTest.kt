package com.termux.app

import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Guards the absence of the "share selected text" context-menu entry.
 *
 * The entry was reported as appearing "sometimes, for no reason". The cause was its visibility
 * condition: it was gated on `TerminalView.storedSelectedText`, which is only ever set by the selection
 * toolbar's "Select URL" action and is not cleared until a context menu has been opened and closed. So a
 * single use of that action armed the entry, and it then showed up on every later long-press regardless
 * of what was selected — or whether anything was.
 *
 * It was removed rather than fixed: selecting text already offers Copy in its own floating toolbar,
 * which is the actual path for getting text out of the terminal. Two routes to the same thing, one of
 * them unreliable, is worse than the one that works.
 *
 * A source-level assertion, which is unusual but appropriate here: the defect was a menu row that should
 * not be added at all, and instantiating `TermuxActivity` needs a live Termux service, a bound terminal
 * and a session to build a menu against. Reading the source is a weaker test but it fails loudly and
 * immediately if the entry is reintroduced.
 */
class TerminalContextMenuTest {

    private fun readSource(relative: String): String {
        // The module is the working directory when Gradle runs unit tests.
        val file = java.io.File(relative)
        if (!file.exists()) {
            throw AssertionError("Expected to find $relative from ${java.io.File(".").absolutePath}")
        }
        return file.readText()
    }

    @Test
    fun `the context menu does not offer sharing selected text`() {
        val source = readSource(
            "src/main/kotlin/com/termux/app/TermuxActivity.kt",
        )

        assertNull(
            "The terminal context menu must not add a share-selected-text entry: it was reachable " +
                "long after the selection that produced it was gone, and Copy in the selection " +
                "toolbar already covers this.",
            Regex("CONTEXT_MENU_SHARE_SELECTED_TEXT").find(source),
        )
    }
    @Test
    fun `the menu still offers the actions it is supposed to have`() {
        // The negative assertion above would also pass if the whole menu were gutted, so this pins the
        // actions that must survive.
        //
        // The menu itself moved: a platform `ContextMenu` cannot render icons or a card, so the six
        // actions now live on the Compose overflow card and are named by string resource rather than by
        // `CONTEXT_MENU_*` id. What this test pins is that every action is still reachable from the
        // terminal — the ids for these four are gone on purpose, and the labels they became are below.
        val source = readSource(
            "src/main/kotlin/com/termux/app/terminal/TerminalMoreMenu.kt",
        )

        listOf(
            "terminal_menu_reset",
            "terminal_menu_finish",
            "terminal_menu_wake_lock",
            "terminal_menu_sessions",
            "terminal_menu_assistant",
            "terminal_menu_settings",
        ).forEach { entry ->
            if (!source.contains(entry)) {
                throw AssertionError("The terminal menu must still offer $entry")
            }
        }
    }

    @Test
    fun `the overflow card is what the MORE key opens`() {
        // The extra-keys MORE key and Ctrl+Alt+M both used to call `showContextMenu()`. Pointing them at
        // the card is what makes the new menu the one users actually see.
        val extraKeys = readSource(
            "src/main/kotlin/com/termux/app/terminal/io/TermuxTerminalExtraKeys.kt",
        )
        if (!extraKeys.contains("showTerminalMoreMenu()")) {
            throw AssertionError("the MORE extra key must open the overflow card")
        }

        val viewClient = readSource(
            "src/main/kotlin/com/termux/app/terminal/TermuxTerminalViewClient.kt",
        )
        if (!viewClient.contains("showTerminalMoreMenu()")) {
            throw AssertionError("Ctrl+Alt+M must open the overflow card")
        }
    }
}
