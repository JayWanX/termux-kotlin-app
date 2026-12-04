package com.termux.app.fragments.settings

import android.content.Context
import android.content.Intent
import com.termux.shared.termux.TermuxConstants

/**
 * Tells a running terminal to reload the styling it just had changed underneath it.
 *
 * The inherited preference fragments write `TermuxAppSharedPreferences` directly and stop there. That
 * class has no observers and the terminal reads it once when it builds its clients, so a switch flipped on
 * one of those screens appeared to do nothing until the app was restarted — the same defect the Compose
 * settings screen had, in the same app, reached by a different path.
 *
 * One helper rather than a copy in each data store: there are five of these fragments and the broadcast is
 * the one thing all of their writes have in common.
 *
 * `recreateActivity = false` on purpose. These screens change behaviour, not palette: the activity theme,
 * the extra-keys colours and the popup menus are unaffected, so rebuilding the window would only produce a
 * flash. A palette change goes through `TerminalSettingsStore`, which uses the same broadcast and the same
 * flag — the *rebuild* is decided by `TermuxActivity` comparing the palette family, not by the sender.
 */
internal object SettingsReload {

    fun notify(context: Context) {
        runCatching {
            context.sendBroadcast(
                Intent(TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY.ACTION_RELOAD_STYLE).putExtra(
                    TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY,
                    false,
                ),
            )
        }
    }
}
