package com.termux.app.ui.settings

import android.graphics.Typeface
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.termux.R
import com.termux.app.styling.ColorScheme
import com.termux.app.styling.TerminalFonts
import com.termux.app.ui.settings.components.*
import com.termux.app.ui.settings.data.*

/**
 * The four categories, each its own composable.
 *
 * Split by subject, not by screen: every row here writes `termux.properties`, `TermuxAppSharedPreferences`,
 * `colors.properties` or `~/.termux/font.ttf` through the one store, so "which category a row belongs to"
 * is a question about meaning rather than about plumbing.
 *
 * Behaviour and Terminal were two categories in the old layout — the first holding the soft keyboard,
 * keep-screen-on, toolbar and bell, the second holding only the back and volume keys. Both answer "how does
 * the terminal behave", and the split made the answer to "where is that switch" depend on when it was
 * added. They are one category.
 */

@Composable
internal fun AppearanceSection(
    settings: TermuxSettings,
    schemes: List<ColorScheme>,
    fonts: List<TerminalFonts.Entry>,
    typefaceOf: (String) -> Typeface?,
    searchQuery: String,
    onSchemeSelected: (ColorScheme) -> Unit,
    viewModel: SettingsViewModel,
) {
    var fontPickerOpen by remember { mutableStateOf(false) }

    val isVisible = searchQuery.isEmpty() ||
        listOf(
            stringResource(R.string.settings_category_appearance),
            stringResource(R.string.styling_color_schemes),
            stringResource(R.string.styling_available_fonts),
            stringResource(R.string.settings_font_size),
            stringResource(R.string.styling_cursor),
            "appearance", "font", "theme", "color", "size", "palette", "cursor", "blink",
        ).any { it.contains(searchQuery, ignoreCase = true) }

    SettingsCategory(
        title = stringResource(R.string.settings_category_appearance),
        icon = Icons.Default.Palette,
        isVisible = isVisible,
    ) {
        SettingsInlineBlock(
            title = stringResource(R.string.styling_color_schemes),
            description = stringResource(R.string.settings_theme_select),
        ) {
            ColorSchemeStrip(
                schemes = schemes,
                selectedName = settings.colorSchemeName,
                onSelected = onSchemeSelected,
            )
        }

        SettingsDivider()

        SettingsClickableItem(
            title = stringResource(R.string.styling_available_fonts),
            value = fontDisplayName(settings.fontName, fonts),
            onClick = { fontPickerOpen = true },
            icon = Icons.Default.TextFields,
        )

        // The preview is the point of having the choice inline: the face is shown before it is installed.
        FontSampleRow(
            typeface = typefaceOf(settings.fontName),
            fontSizeSp = settings.fontSize,
        )

        SettingsDivider()

        // One slider, one range. The standalone styling screen had 6–42/35 steps and this screen had
        // 8–32/23 steps for the same setting.
        SettingsSliderItem(
            title = stringResource(R.string.settings_font_size),
            value = settings.fontSize.toFloat(),
            onValueChange = { viewModel.updateFontSize(it.toInt()) },
            onValueChangeFinished = {},
            valueRange = SettingsFontSizeRange.MIN..SettingsFontSizeRange.MAX,
            steps = SettingsFontSizeRange.STEPS,
            valueLabel = "${settings.fontSize}sp",
        )

        SettingsDivider()

        SettingsSwitchItem(
            title = stringResource(R.string.styling_cursor_blink_title),
            description = stringResource(R.string.styling_cursor_blink_description),
            checked = settings.cursorBlink,
            onCheckedChange = viewModel::updateCursorBlink,
        )

        SettingsDropdownItem(
            title = stringResource(R.string.styling_cursor_style),
            selectedValue = settings.cursorStyle,
            options = CursorStyle.entries.toList(),
            onValueChange = viewModel::updateCursorStyle,
            optionLabel = {
                stringResource(
                    when (it) {
                        CursorStyle.BLOCK -> R.string.styling_cursor_block
                        CursorStyle.UNDERLINE -> R.string.styling_cursor_underline
                        CursorStyle.BAR -> R.string.styling_cursor_bar
                    }
                )
            },
        )
    }

    if (fontPickerOpen) {
        FontPickerDialog(
            fonts = fonts,
            currentName = settings.fontName,
            typefaceOf = typefaceOf,
            onSelect = {
                viewModel.updateFont(it)
                fontPickerOpen = false
            },
            onDismiss = { fontPickerOpen = false },
        )
    }
}

/**
 * The font list, as a dialog rather than a visible list.
 *
 * A user can have any number of `.ttf` files in `~/.termux/fonts`, so the list has no fixed length and
 * putting it in the page would make the page's length depend on a directory listing.
 */
@Composable
private fun FontPickerDialog(
    fonts: List<TerminalFonts.Entry>,
    currentName: String,
    typefaceOf: (String) -> Typeface?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.styling_available_fonts)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                fonts.forEach { font ->
                    val selected = font.name == currentName
                    Surface(
                        onClick = { onSelect(font.name) },
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(font.displayName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    // The face's own glyphs, so a font that will render as platform
                                    // monospace is visible as such before it is chosen.
                                    "Ag 明明 ▸ 0123",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = typefaceOf(font.name)?.let { FontFamily(it) }
                                        ?: FontFamily.Monospace,
                                )
                            }
                            if (selected) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = stringResource(R.string.action_selected),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
                Text(
                    stringResource(R.string.styling_fonts_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

/** The chosen font's real face at the chosen size, in a terminal-coloured box. */
@Composable
private fun FontSampleRow(typeface: Typeface?, fontSizeSp: Int) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            SampleLine("$ echo 山有木兮 0123", typeface, fontSizeSp, MaterialTheme.colorScheme.onSurface)
            SampleLine(
                "$ ls -la ~/.termux",
                typeface,
                fontSizeSp,
                MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun SampleLine(text: String, typeface: Typeface?, sizeSp: Int, color: androidx.compose.ui.graphics.Color) {
    // Caps the sample so a 32sp face does not push the font row off the card.
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        fontFamily = typeface?.let { FontFamily(it) } ?: FontFamily.Monospace,
        maxLines = 1,
        color = color,
        // Deliberately not `sizeSp`: at 32sp the sample would be taller than the row it explains. The
        // slider above already shows the number, and this line's job is to show the *face*.
        fontSize = if (sizeSp > 20) 20.sp else sizeSp.sp,
    )
}

/** A font's display name, falling back to the stored name when it is no longer installed. */
internal fun fontDisplayName(name: String, fonts: List<TerminalFonts.Entry>): String =
    fonts.firstOrNull { it.name == name }?.displayName ?: name

/**
 * The one font-size range in the app.
 *
 * Named so a second copy is visible in review rather than silently diverging: the two screens that both
 * had a slider for this setting used 8–32 and 6–42 with 23 and 35 steps, which meant the same value was
 * reachable at a different thumb position depending on which screen you opened.
 */
internal object SettingsFontSizeRange {
    const val MIN = 8f
    const val MAX = 32f

    /** Gaps between stops, so the slider has MAX-MIN discrete values. */
    const val STEPS = 23
}
