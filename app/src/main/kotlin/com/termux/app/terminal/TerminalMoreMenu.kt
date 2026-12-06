package com.termux.app.terminal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.LockOpen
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

object TerminalMoreMenuMetrics {

    /**
     * The card's width, as half a side panel's.
     *
     * Half a panel reads as a menu beside the terminal rather than as a sheet over it, which is the
     * proportion wanted. The division is of [SidePanelMetrics.widthPx], so the card tracks the same rule
     * the panels do — screen fraction, floor, ceiling — instead of being a dp constant that stops
     * fitting when the screen changes.
     *
     * @param screenWidthPx the display width in pixels.
     * @param density the display density, used to convert between px and dp.
     */
    fun widthDp(screenWidthPx: Int, density: Float): Float {
        if (density <= 0f) return MIN_WIDTH_DP
        val panelPx = SidePanelMetrics.widthPx(screenWidthPx, density)
        val halfDp = panelPx / 2f / density
        return maxOf(halfDp, MIN_WIDTH_DP)
    }

    /**
     * The narrowest the card may be, in dp.
     *
     * Half a panel is the right proportion on a tablet, where a panel is ~288dp and half of it holds a
     * label comfortably. On a phone the panel is only ~140dp, so half of it is ~70dp — narrow enough
     * that "唤醒锁" wrapped to one character per line. The floor is sized from what a row actually
     * needs: the icon, the gap, the longest label, and both paddings.
     */
    const val MIN_WIDTH_DP = 176f
}

/**
 * The terminal's overflow menu, as a floating card.
 *
 * This replaces a platform `ContextMenu`. That surface could not do any of what is asked of it: a
 * `MenuItem` renders its icon only if the underlying menu builder has optional icons enabled, which
 * `Activity.onCreateContextMenu` offers no supported way to turn on; the framework owns the panel's
 * shape, corner radius and position; and a checkable item draws a check mark instead of an icon.
 *
 * **The card is drawn into the activity's own view tree**, not into a window of its own — see
 * `TermuxActivity.showTerminalMoreMenu`. This composable therefore draws a card and nothing else.
 *
 * **The width comes from the caller.** It is half a side panel's width, so it reads as a menu beside
 * the terminal rather than as a sheet covering it. The width is not derived here because it depends on
 * the screen, and the caller is what knows it.
 *
 * Ordering is deliberate: the destructive action (结束) sits second rather than first, 设置 — which
 * leaves the terminal — is last, and 会话/助手 sit together because they are the two panels.
 */
@Composable
fun TerminalMoreMenu(
    items: List<TerminalMenuItem>,
    palette: TermuxUiColorScheme.Scheme,
    width: androidx.compose.ui.unit.Dp,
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
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(palette.surface),
            contentColor = Color(palette.onSurface),
            tonalElevation = 3.dp,
            shadowElevation = 8.dp,
            // Fixed width, and no padding on this modifier: padding here would be *outside* the shape,
            // so the card's visible surface would be narrower than the number says. What separates the
            // card from the screen edge is the host's inset (`showTerminalMoreMenu`), not this.
            modifier = Modifier.width(width),
        ) {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                items.forEach { item ->
                    MenuRow(item = item, palette = palette)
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
 *
 * @param keepScreenOn the wake lock's current state. The row's icon and its "selected" mark both come
 *   from it, so the menu shows what the toggle is doing rather than merely naming it.
 */
@Composable
fun terminalMenuItems(
    assistantAvailable: Boolean,
    canKill: Boolean,
    keepScreenOn: Boolean,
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
            // A filled padlock while the lock is held, an open outline while it is not.
            //
            // The icon alone carries the state: no text marker, no colour accent. Both plainer options
            // were tried and both read as "unchanged" at 20dp — two *outlined* padlocks differ by a
            // couple of pixels of shackle, invisible in a list of six rows. Filled-versus-open is a
            // difference the eye catches without comparing.
            icon = if (keepScreenOn) Icons.Filled.Lock else Icons.Outlined.LockOpen,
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
