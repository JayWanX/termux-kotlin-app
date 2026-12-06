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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.termux.R
import com.termux.app.ui.compose.theme.TermuxTheme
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
 * The terminal's overflow menu, as a floating card anchored to the bottom-right corner.
 *
 * This replaces a platform `ContextMenu` (`TermuxActivity.onCreateContextMenu`). That surface could not
 * do any of what is asked of it: a `MenuItem` renders its icon only if the underlying menu builder has
 * optional icons enabled, which `Activity.onCreateContextMenu` offers no supported way to turn on; the
 * framework owns the panel's shape, corner radius and position; and a checkable item draws a check mark
 * instead of an icon. So the menu is a Compose `Popup` instead, laid out the way the app's other panels
 * already are.
 *
 * Ordering is deliberate: a destructive action (重置) is not adjacent to another one, 设置 — which leaves
 * the terminal — is last, and 会话/助手 sit together because they are the two panels.
 */
@Composable
fun TerminalMoreMenu(
    items: List<TerminalMenuItem>,
    palette: TermuxUiColorScheme.Scheme,
    onDismiss: () -> Unit,
) {
    TermuxTheme(palette = palette) {
        Popup(
            onDismissRequest = onDismiss,
            // Not focusable: focus breaks the terminal's input connection while the menu is showing,
            // and the terminal has to stay typeable behind it.
            properties = PopupProperties(focusable = false),
            alignment = Alignment.BottomEnd,
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(palette.surface),
                contentColor = Color(palette.onSurface),
                tonalElevation = 3.dp,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .widthIn(min = 180.dp)
                    // Kept off the very edge so the card reads as floating rather than docked.
                    .padding(12.dp),
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    items.forEach { item ->
                        MenuRow(item = item, palette = palette, onDismiss = onDismiss)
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
    onDismiss: () -> Unit,
) {
    val tint = when {
        !item.enabled -> Color(palette.onSurfaceMuted).copy(alpha = 0.45f)
        else -> Color(palette.onSurface)
    }
    androidx.compose.foundation.layout.Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = item.enabled) {
                onDismiss()
                item.onClick()
            }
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
 * The labels and icons for the six rows, so the activity only has to supply the actions.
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
