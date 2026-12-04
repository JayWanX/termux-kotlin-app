package com.termux.app.styling

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.graphics.Typeface
import android.widget.TextView
import com.termux.R
import com.termux.app.ui.settings.LocalizedNames
import com.termux.app.ui.settings.data.CursorStyle
import com.termux.app.ui.settings.data.TermuxSettings

/**
 * The three tabs of the styling screen, rendered from settings the store already read.
 *
 * A plain composable of immutable inputs: the screen used to hold its own copy of every value in a second
 * DataStore, which is why its checkmarks and the terminal disagreed. Here it can only show what it was
 * given, and every change goes out through the store that writes where the terminal reads.
 */
@Composable
fun StylingTabs(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    settings: TermuxSettings?,
    schemes: List<ColorScheme>,
    fonts: List<TerminalFonts.Entry>,
    /** Typeface of each font entry, so a preview shows the face it would install. */
    typefaceOf: (String) -> Typeface?,
    onSchemeSelected: (ColorScheme) -> Unit,
    onFontSelected: (String) -> Unit,
    onFontSizeChanged: (Int) -> Unit,
    onCursorBlinkChanged: (Boolean) -> Unit,
    onCursorStyleChanged: (CursorStyle) -> Unit,
    onBellChanged: (Boolean, Boolean) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { onTabSelected(0) },
                text = { Text(stringResource(R.string.styling_tab_colors)) },
                icon = { Icon(Icons.Default.Palette, null) },
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { onTabSelected(1) },
                text = { Text(stringResource(R.string.styling_tab_fonts)) },
                icon = { Icon(Icons.Default.TextFields, null) },
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { onTabSelected(2) },
                text = { Text(stringResource(R.string.styling_tab_settings)) },
                icon = { Icon(Icons.Default.Settings, null) },
            )
        }

        when (selectedTab) {
            0 -> ColorSchemesTab(
                schemes = schemes,
                currentSchemeName = settings?.colorSchemeName,
                onSchemeSelected = onSchemeSelected,
            )
            1 -> FontsTab(
                fonts = fonts,
                currentFontName = settings?.fontName,
                currentSize = settings?.fontSize ?: TermuxSettings.Defaults.FONT_SIZE,
                typefaceOf = typefaceOf,
                onFontSelected = onFontSelected,
                onSizeChanged = onFontSizeChanged,
            )
            else -> SettingsTab(
                settings = settings,
                onCursorBlinkChanged = onCursorBlinkChanged,
                onCursorStyleChanged = onCursorStyleChanged,
                onBellChanged = onBellChanged,
            )
        }
    }
}

@Composable
fun ColorSchemesTab(
    schemes: List<ColorScheme>,
    currentSchemeName: String?,
    onSchemeSelected: (ColorScheme) -> Unit,
) {
    // The scheme actually in force, which is not necessarily first: the checkmark and the preview both
    // follow this, and they used to follow a value that was never loaded back from disk.
    val current = schemes.firstOrNull { it.name == currentSchemeName }
        ?: schemes.firstOrNull()
        ?: BuiltInColorSchemes.Default

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ColorSchemePreview(scheme = current) }

        item {
            Text(
                stringResource(R.string.styling_color_schemes),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }

        items(schemes, key = { it.name }) { scheme ->
            ColorSchemeCard(
                scheme = scheme,
                isSelected = scheme.name == current.name,
                onClick = { onSchemeSelected(scheme) },
            )
        }
    }
}

@Composable
fun ColorSchemePreview(scheme: ColorScheme) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(scheme.background))
                .padding(16.dp),
        ) {
            Text(
                stringResource(R.string.styling_terminal_preview),
                color = Color(scheme.foreground),
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "$ echo \"Hello, Termux!\"",
                color = Color(scheme.foreground),
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
            )
            Text(
                "Hello, Termux!",
                color = Color(scheme.color2),
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
            )
            Text(
                "$ ls -la",
                color = Color(scheme.foreground),
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
            )
            Row {
                Text("drwxr-xr-x ", color = Color(scheme.color4), fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                Text("home", color = Color(scheme.color6), fontFamily = FontFamily.Monospace, fontSize = 14.sp)
            }
            Row {
                Text("-rw-r--r-- ", color = Color(scheme.foreground), fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                Text("file.txt", color = Color(scheme.foreground), fontFamily = FontFamily.Monospace, fontSize = 14.sp)
            }

            Spacer(modifier = Modifier.height(12.dp))
            for (row in listOf(0..7, 8..15)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (i in row) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(16.dp)
                                .background(Color(scheme.getColor(i))),
                        )
                    }
                }
                if (row.first == 0) Spacer(modifier = Modifier.height(4.dp))
            }
        }
    }
}

@Composable
fun ColorSchemeCard(
    scheme: ColorScheme,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .then(
                if (isSelected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(scheme.background))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (i in listOf(1, 2, 3, 4, 5, 6)) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .background(Color(scheme.getColor(i))),
                    )
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    LocalizedNames.colorSchemeNameRes(scheme.name)
                        ?.let { stringResource(it) } ?: scheme.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                )
                if (scheme.description.isNotEmpty()) {
                    Text(
                        LocalizedNames.colorSchemeDescriptionRes(scheme.description)
                            ?.let { stringResource(it) } ?: scheme.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (isSelected) {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = stringResource(R.string.action_selected),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
fun FontsTab(
    fonts: List<TerminalFonts.Entry>,
    currentFontName: String?,
    currentSize: Int,
    typefaceOf: (String) -> Typeface?,
    onFontSelected: (String) -> Unit,
    onSizeChanged: (Int) -> Unit,
) {
    // While the thumb is under the finger the preview follows it locally; the value is written once, on
    // release. Every tick used to write SharedPreferences and broadcast a style reload — a disk write, a
    // broadcast and a terminal re-render per frame of a drag.
    var draggingSize by remember { mutableStateOf<Int?>(null) }
    val shownSize = draggingSize ?: currentSize

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.styling_font_size), style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${shownSize}sp",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Slider(
                        value = shownSize.toFloat(),
                        // The readout and the preview follow the thumb; the write waits for release.
                        onValueChange = { draggingSize = it.toInt() },
                        onValueChangeFinished = {
                            draggingSize?.let(onSizeChanged)
                            draggingSize = null
                        },
                        valueRange = 6f..42f,
                        steps = 35,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("6sp", style = MaterialTheme.typography.bodySmall)
                        Text("42sp", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item {
            // The preview renders the selected font's real typeface at the selected size, in an actual
            // TextView. It used to be a Compose Text hardcoded to `FontFamily.Monospace`, so it showed
            // platform monospace no matter what was chosen — a preview that agreed with nothing.
            val typeface = typefaceOf(currentFontName ?: TermuxSettings.Defaults.FONT_NAME)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black)
                        .padding(16.dp),
                ) {
                    FontSample(
                        typeface = typeface,
                        fontSizeSp = shownSize,
                        lineColor = Color.White,
                        lines = listOf(
                            "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
                            "abcdefghijklmnopqrstuvwxyz",
                            "0123456789 !@#\$%^&*()_+-=",
                            "{}[]|\\:\";<>?,./`~",
                        ),
                    )
                }
            }
        }

        item {
            Text(
                stringResource(R.string.styling_available_fonts),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }

        items(fonts, key = { it.name }) { font ->
            FontCard(
                font = font,
                isSelected = font.name == currentFontName,
                typeface = typefaceOf(font.name),
                onClick = { onFontSelected(font.name) },
            )
        }

        item {
            Text(
                stringResource(R.string.styling_fonts_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/**
 * A sample of [lines] drawn with [typeface] at [fontSizeSp].
 *
 * An [AndroidView] rather than a Compose `Text`: the terminal renders with an `android.graphics.Typeface`
 * loaded from a file, and the only way to show that same face here is to hand the same object to a real
 * TextView. Going through Compose's `FontFamily` would mean resolving the file to a resource, which is the
 * step where "the preview shows a different font than the terminal" came from.
 */
@Composable
fun FontSample(
    typeface: Typeface?,
    fontSizeSp: Int,
    lineColor: Color,
    lines: List<String>,
) {
    AndroidView(
        factory = { ctx ->
            TextView(ctx).apply { setLineSpacing(0f, 1.15f) }
        },
        update = { view ->
            typeface?.let { view.typeface = it }
            view.textSize = fontSizeSp.toFloat()
            view.text = lines.joinToString("\n")
            view.setTextColor(lineColor.toArgb())
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun FontCard(
    font: TerminalFonts.Entry,
    isSelected: Boolean,
    typeface: Typeface?,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .then(
                if (isSelected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    font.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    // The font's own glyphs in its own face, so a name that sounds right but renders as
                    // monospace is visible as such before it is chosen.
                    "Ag 明明 ▸ 0123",
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = if (typeface != null) FontFamily(typeface) else FontFamily.Monospace,
                )
                Text(
                    stringResource(
                        if (font.isBundled) R.string.styling_font_builtin else R.string.styling_font_custom,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (isSelected) {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = stringResource(R.string.action_selected),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
fun SettingsTab(
    settings: TermuxSettings?,
    onCursorBlinkChanged: (Boolean) -> Unit,
    onCursorStyleChanged: (CursorStyle) -> Unit,
    onBellChanged: (Boolean, Boolean) -> Unit,
) {
    if (settings == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // One heading for the whole section. There used to be a "文本渲染" heading here with nothing under
        // it: the group it named lost its only switch when the bold-text setting was removed, and only the
        // heading was left behind.
        item {
            Text(
                stringResource(R.string.styling_cursor),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }

        item {
            SettingsSwitch(
                title = stringResource(R.string.styling_cursor_blink_title),
                description = stringResource(R.string.styling_cursor_blink_description),
                checked = settings.cursorBlink,
                onCheckedChange = onCursorBlinkChanged,
            )
        }

        item {
            CursorStyleSelector(
                currentStyle = settings.cursorStyle,
                onStyleSelected = onCursorStyleChanged,
            )
        }

        item {
            Text(
                stringResource(R.string.styling_bell),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }

        item {
            SettingsSwitch(
                title = stringResource(R.string.styling_bell_enabled_title),
                description = stringResource(R.string.styling_bell_enabled_description),
                checked = settings.bellEnabled,
                // Both halves of `bell-character` travel together: it is one value with three states, and
                // deriving the other half from a stale snapshot is how the two switches drifted apart.
                onCheckedChange = { onBellChanged(it, settings.vibrateOnBell) },
            )
        }

        item {
            SettingsSwitch(
                title = stringResource(R.string.styling_vibrate_on_bell_title),
                description = stringResource(R.string.styling_vibrate_on_bell_description),
                checked = settings.vibrateOnBell,
                onCheckedChange = { onBellChanged(settings.bellEnabled, it) },
            )
        }
    }
}

@Composable
fun SettingsSwitch(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onCheckedChange(!checked) }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
fun CursorStyleSelector(
    currentStyle: CursorStyle,
    onStyleSelected: (CursorStyle) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(stringResource(R.string.styling_cursor_style), style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CursorStyle.entries.forEach { style ->
                    CursorStyleOption(
                        name = stringResource(
                            when (style) {
                                CursorStyle.BLOCK -> R.string.styling_cursor_block
                                CursorStyle.UNDERLINE -> R.string.styling_cursor_underline
                                CursorStyle.BAR -> R.string.styling_cursor_bar
                            },
                        ),
                        style = style,
                        isSelected = currentStyle == style,
                        onClick = { onStyleSelected(style) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
fun CursorStyleOption(
    name: String,
    style: CursorStyle,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedCard(
        modifier = modifier
            .clickable(onClick = onClick)
            .then(
                if (isSelected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                } else {
                    Modifier
                },
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(Color.Black)
                    .padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                when (style) {
                    CursorStyle.BLOCK -> Box(
                        modifier = Modifier
                            .size(16.dp)
                            .background(Color.White),
                    )
                    CursorStyle.UNDERLINE -> Box(
                        modifier = Modifier
                            .width(16.dp)
                            .height(2.dp)
                            .align(Alignment.BottomCenter)
                            .background(Color.White),
                    )
                    CursorStyle.BAR -> Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(16.dp)
                            .align(Alignment.CenterStart)
                            .background(Color.White),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
}
