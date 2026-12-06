package com.termux.app.terminal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.termux.R
import com.termux.shared.theme.TermuxUiColorScheme

/**
 * One row of the terminal's overflow menu.
 *
 * @param label resolved by the caller, so the menu itself stays free of resource plumbing.
 * @param enabled false draws the row dimmed and swallows its click.
 */
data class TerminalMenuItem(
    val icon: ImageVector,
    val label: String,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * The terminal's overflow menu, as a floating card.
 *
 * This replaces a platform `ContextMenu`. That surface could not do any of what is asked of it: a
 * `MenuItem` renders its icon only if the underlying menu builder has optional icons enabled, which
 * `Activity.onCreateContextMenu` offers no supported way to turn on; the framework owns the panel's
 * shape, corner radius and position; and a checkable item draws a check mark instead of an icon.
 *
 * **The floating window is supplied by the caller**, which hosts this composable in a `PopupWindow`.
 * This function must therefore draw only card content and open no window of its own: an inner
 * `androidx.compose.ui.window.Popup` here would be a second window nested inside the first, and the
 * theme's window-level inset call would then be addressing an activity window the content is not
 * attached to.
 *
 * For the same reason this uses a plain [MaterialTheme] rather than the app's `TermuxTheme`, which
 * sets status-bar icon appearance through `WindowCompat`: that is correct for a screen, wrong for a
 * popup that lives in its own window.
 *
 * Ordering is deliberate: the destructive action (结束) sits second rather than first, 设置 — which
 * leaves the terminal — is last, and 会话/助手 sit together because they are the two panels.
 */
@Composable
fun TerminalMoreMenu(
    items: List<TerminalMenuItem>,
    palette: TermuxUiColorScheme.Scheme,
) {
    val base = if (palette.isDark) darkColorScheme() else lightColorScheme()
    val colorScheme = base.copy(
        primary = Color(palette.primary),
        onPrimary = Color(palette.onPrimary),
        background = Color(palette.surface),
        onBackground = Color(palette.onSurface),
        surface = Color(palette.surface),
        onSurface = Color(palette.onSurface),
        surfaceVariant = Color(palette.surfaceVariant),
        onSurfaceVariant = Color(palette.onSurfaceVariant),
        outline = Color(palette.outline),
        error = Color(palette.error),
        onError = Color(palette.onError),
    )

    MaterialTheme(colorScheme = colorScheme) {
        // Padding inside the window is what lifts the card off the screen edge; the window itself is
        // wrapped to content, so the shadow has room to draw.
        Box(modifier = Modifier.padding(12.dp)) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(palette.surface),
                contentColor = Color(palette.onSurface),
                tonalElevation = 3.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.widthIn(min = 180.dp),
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    items.forEach { item ->
                        MenuRow(item = item, palette = palette)
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(
    item: TerminalMenuItem,
    palette: TermuxUiColorScheme.Scheme,
) {
    val tint = if (item.enabled) {
        Color(palette.onSurface)
    } else {
        Color(palette.onSurfaceMuted).copy(alpha = 0.45f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = item.enabled) { item.onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = item.label,
            style = MaterialTheme.typography.bodyMedium,
            color = tint,
        )
    }
}

/**
 * The labels and icons for the rows, so the activity only has to supply the actions.
 *
 * Kept as a function rather than inline in the activity because the labels have to resolve against the
 * activity's locale-wrapped context, and the ordering is the part that gets reviewed.
 */
@Composable
fun terminalMenuItems(
    assistantAvailable: Boolean,
    canKill: Boolean,
    onReset: () -> Unit,
    onKill: () -> Unit,
    onWakeLock: () -> Unit,
    onSessions: () -> Unit,
    onAssistant: () -> Unit,
    onSettings: () -> Unit,
): List<TerminalMenuItem> = buildList {
    add(
        TerminalMenuItem(
            icon = Icons.Outlined.Refresh,
            label = stringResource(R.string.terminal_menu_reset),
            onClick = onReset,
        ),
    )
    add(
        TerminalMenuItem(
            icon = Icons.Outlined.Close,
            label = stringResource(R.string.terminal_menu_finish),
            enabled = canKill,
            onClick = onKill,
        ),
    )
    add(
        TerminalMenuItem(
            icon = Icons.Outlined.Lock,
            label = stringResource(R.string.terminal_menu_wake_lock),
            onClick = onWakeLock,
        ),
    )
    add(
        TerminalMenuItem(
            icon = Icons.Outlined.ViewList,
            label = stringResource(R.string.terminal_menu_sessions),
            onClick = onSessions,
        ),
    )
    if (assistantAvailable) {
        add(
            TerminalMenuItem(
                icon = Icons.Outlined.SmartToy,
                label = stringResource(R.string.terminal_menu_assistant),
                onClick = onAssistant,
            ),
        )
    }
    add(
        TerminalMenuItem(
            icon = Icons.Outlined.Settings,
            label = stringResource(R.string.terminal_menu_settings),
            onClick = onSettings,
        ),
    )
}
