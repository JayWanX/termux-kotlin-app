package com.termux.app.ui.settings

import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.termux.R
import com.termux.app.ui.settings.data.CursorStyle
import com.termux.app.ui.settings.data.TermuxSettings
import kotlin.math.roundToInt

/**
 * The appearance screen: colours, fonts and cursor.
 *
 * **Restored to the 606ffde styling screen.** That screen was a standalone `StylingActivity`; the
 * rewrite replaced its Cards, its two-row ANSI preview and its per-font glyph sample with a plainer
 * TabRow-and-OutlinedCard layout, which is the "less attractive than before" report. The look is back.
 *
 * What is deliberately *not* back is a second settings surface: this is the only appearance screen, it
 * writes through [SettingsViewModel] and therefore through the one settings store, and the font size has
 * exactly one range. Two copies previously disagreed about that range, and that class of bug is what the
 * single-surface rule exists to prevent.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
) {
    val settings by viewModel.settings.collectAsState()
    val schemes by viewModel.schemes.collectAsState()
    val fonts by viewModel.fonts.collectAsState()

    AppearanceScreenContent(
        settings = settings,
        schemes = schemes,
        fonts = fonts,
        typefaceOf = { name -> viewModel.typefaceOf(name) },
        onNavigateBack = onNavigateBack,
        onSchemeSelected = { viewModel.updateColorScheme(it) },
        onFontSelected = { viewModel.updateFont(it) },
        onFontSizeChanged = { viewModel.updateFontSize(it) },
        onCursorBlinkChanged = { viewModel.updateCursorBlink(it) },
        onCursorStyleChanged = { viewModel.updateCursorStyle(it) },
    )
}

/**
 * The appearance screen's body, without the ViewModel.
 *
 * Split out so the Cards, the ANSI preview and the font samples can be composed against a fixed
 * snapshot — the visual layout is the subject here, and it needs no injected store to be drawn.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreenContent(
    settings: TermuxSettings?,
    schemes: List<com.termux.app.styling.ColorScheme>,
    fonts: List<com.termux.app.styling.TerminalFonts.Entry>,
    typefaceOf: (String) -> Typeface? = { null },
    onNavigateBack: () -> Unit,
    onSchemeSelected: (com.termux.app.styling.ColorScheme) -> Unit = {},
    onFontSelected: (String) -> Unit = {},
    onFontSizeChanged: (Int) -> Unit = {},
    onCursorBlinkChanged: (Boolean) -> Unit = {},
    onCursorStyleChanged: (CursorStyle) -> Unit = {},
    /** Which tab to open on. Only the screenshot tests pass anything but the first. */
    initialTab: Int = 0,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.styling_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(R.string.styling_tab_colors)) },
                    icon = { Icon(Icons.Default.Palette, null) },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(R.string.styling_tab_fonts)) },
                    icon = { Icon(Icons.Default.TextFields, null) },
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text(stringResource(R.string.styling_tab_settings)) },
                    icon = { Icon(Icons.Default.Settings, null) },
                )
            }

            val currentSettings = settings
            if (currentSettings == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                when (selectedTab) {
                    0 -> ColorSchemesTab(
                        schemes = schemes,
                        currentName = currentSettings.colorSchemeName,
                        onSchemeSelected = onSchemeSelected,
                    )
                    1 -> FontsTab(
                        fonts = fonts,
                        currentFont = currentSettings.fontName,
                        currentSize = currentSettings.fontSize,
                        currentScheme = schemes.firstOrNull {
                            it.name == currentSettings.colorSchemeName
                        } ?: schemes.firstOrNull(),
                        typefaceOf = typefaceOf,
                        onFontSelected = onFontSelected,
                        onSizeChanged = onFontSizeChanged,
                    )
                    else -> CursorSettingsTab(
                        settings = currentSettings,
                        currentScheme = schemes.firstOrNull {
                            it.name == currentSettings.colorSchemeName
                        } ?: schemes.firstOrNull(),
                        onCursorBlinkChanged = onCursorBlinkChanged,
                        onCursorStyleChanged = onCursorStyleChanged,
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorSchemesTab(
    schemes: List<com.termux.app.styling.ColorScheme>,
    currentName: String,
    onSchemeSelected: (com.termux.app.styling.ColorScheme) -> Unit,
) {
    val current = schemes.firstOrNull { it.name == currentName } ?: schemes.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { current?.let { ColorSchemePreview(scheme = it) } }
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
                isSelected = scheme.name == currentName,
                onClick = { onSchemeSelected(scheme) },
            )
        }
    }
}

/** The 606ffde preview: real terminal lines over the scheme's own background, then two ANSI rows. */
@Composable
private fun ColorSchemePreview(scheme: com.termux.app.styling.ColorScheme) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(androidx.compose.ui.graphics.Color(scheme.background))
                .padding(16.dp),
        ) {
            Text(
                stringResource(R.string.styling_terminal_preview),
                color = androidx.compose.ui.graphics.Color(scheme.foreground),
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "$ echo \"Hello, Termux!\"",
                color = androidx.compose.ui.graphics.Color(scheme.foreground),
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
            )
            Text(
                "Hello, Termux!",
                color = androidx.compose.ui.graphics.Color(scheme.color2),
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
            )
            Text(
                "$ ls -la",
                color = androidx.compose.ui.graphics.Color(scheme.foreground),
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
            )
            Row {
                Text(
                    "drwxr-xr-x ",
                    color = androidx.compose.ui.graphics.Color(scheme.color4),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                )
                Text(
                    "home",
                    color = androidx.compose.ui.graphics.Color(scheme.color6),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                )
            }
            Row {
                Text(
                    "-rw-r--r-- ",
                    color = androidx.compose.ui.graphics.Color(scheme.foreground),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                )
                Text(
                    "file.txt",
                    color = androidx.compose.ui.graphics.Color(scheme.foreground),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in 0..7) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(16.dp)
                            .background(androidx.compose.ui.graphics.Color(scheme.getColor(i))),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in 8..15) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(16.dp)
                            .background(androidx.compose.ui.graphics.Color(scheme.getColor(i))),
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorSchemeCard(
    scheme: com.termux.app.styling.ColorScheme,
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
                } else Modifier
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(androidx.compose.ui.graphics.Color(scheme.background))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (i in listOf(1, 2, 3, 4, 5, 6)) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .background(androidx.compose.ui.graphics.Color(scheme.getColor(i))),
                    )
                }
            }

            Spacer(Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    LocalizedNames.colorSchemeNameRes(scheme.name)?.let { stringResource(it) } ?: scheme.name,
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
private fun FontsTab(
    fonts: List<com.termux.app.styling.TerminalFonts.Entry>,
    currentFont: String,
    currentSize: Int,
    currentScheme: com.termux.app.styling.ColorScheme?,
    typefaceOf: (String) -> Typeface?,
    onFontSelected: (String) -> Unit,
    onSizeChanged: (Int) -> Unit,
) {
    // The terminal stores a **pixel** size (`Paint.textSize` takes pixels straight from it), while the
    // slider and its label speak in sp. Rendering the stored number as sp drew 33 as "33sp" and stored
    // "32sp" as 32px, so the preview and the terminal disagreed with each other by the display density
    // — the "the font looks half the size it used to" report.
    //
    // Converted with `density`, not `scaledDensity`: the terminal's own default is computed in dip
    // (`TermuxAppSharedPreferences.getDefaultFontSizes`), and a user who enlarges system text settings
    // should not get a terminal that doubles.
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    // Clamped to the slider's own bounds. A stored pixel value outside them — the terminal allows up
    // to 256px — would otherwise be shown in the label while the thumb sat pinned at the end of the
    // track, so the number and the control disagreed.
    val sizeSp = (currentSize / density).roundToInt().coerceIn(8, 32)

    val previewBackground = currentScheme?.background?.let {
        androidx.compose.ui.graphics.Color(it)
    } ?: MaterialTheme.colorScheme.surface
    val previewForeground = currentScheme?.foreground?.let {
        androidx.compose.ui.graphics.Color(it)
    } ?: MaterialTheme.colorScheme.onSurface

    // The size control is local while the thumb is down: onValueChange fires once per frame and every
    // write broadcasts a settings reload, so committing per frame would rebuild the terminal throughout
    // the drag. Keyed on the stored sp value so an external change resets the local one.
    //
    // Hoisted above the list because the glyph sample below has to render at the same size the slider
    // is showing — including while the thumb is mid-drag, which is what makes the preview a preview.
    var previewSp by remember(sizeSp) { mutableFloatStateOf(sizeSp.toFloat()) }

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
                        Text("${previewSp.toInt()}sp", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = previewSp,
                        onValueChange = { previewSp = it },
                        // sp -> px on the way out, so what the terminal renders is the size the label
                        // promised.
                        onValueChangeFinished = {
                            onSizeChanged((previewSp * density).roundToInt())
                        },
                        valueRange = 8f..32f,
                        steps = 23,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("8sp", style = MaterialTheme.typography.bodySmall)
                        Text("32sp", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // The glyph sample, drawn in the font that is actually selected, over the palette the terminal
        // is using. It was hardcoded black-on-white, which read as a hole punched in a light theme.
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(previewBackground)
                        .padding(16.dp),
                ) {
                    val face = typefaceOf(currentFont)?.let { FontFamily(it) } ?: FontFamily.Monospace
                    val sampleSize = previewSp.toInt().sp
                    // Horizontal scroll, not wrapping. A wrapped monospace sample reads as broken: the
                    // letters reflow and the line count changes with the size, so comparing two sizes
                    // means reading two different shapes. Held on one line each, the sample is a ruler.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        Text("ABCDEFGHIJKLMNOPQRSTUVWXYZ", color = previewForeground, fontFamily = face, fontSize = sampleSize, softWrap = false)
                        Text("abcdefghijklmnopqrstuvwxyz", color = previewForeground, fontFamily = face, fontSize = sampleSize, softWrap = false)
                        Text("0123456789 !@#$%^&*()_+-=", color = previewForeground, fontFamily = face, fontSize = sampleSize, softWrap = false)
                    }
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
                isSelected = font.name == currentFont,
                onClick = { onFontSelected(font.name) },
            )
        }
    }
}

/**
 * One font in the list: its name and whether it is built in. Nothing else.
 *
 * This used to draw a per-font glyph sample under the name. Every row in the list is the same
 * sentence in a different face, which is more noise than help once the large sample above is already
 * showing the selected font at its real size, and it made six rows tall enough to need scrolling for
 * what is a one-tap choice.
 */
@Composable
private fun FontCard(
    font: com.termux.app.styling.TerminalFonts.Entry,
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
                } else Modifier
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                font.displayName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )

            if (font.isBundled) {
                // Only the bundled face is labelled. "Custom" on every third-party font is a word that
                // repeats down the list without telling anyone anything.
                Text(
                    stringResource(R.string.styling_font_builtin),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline,
                            RoundedCornerShape(4.dp),
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
                Spacer(Modifier.width(12.dp))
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

/**
 * Cursor style, in the same Card layout the 606ffde styling screen used.
 *
 * The bell switch that used to sit at the bottom is gone. Bell and vibration are terminal *behaviour*,
 * and the Terminal page already carries both switches, wired to the one property they share. Repeating
 * one of them here meant the same setting had two controls in two places, and this copy was disabled —
 * a control that looks like a setting and cannot change anything is worse than its absence.
 */
@Composable
private fun CursorSettingsTab(
    settings: TermuxSettings,
    currentScheme: com.termux.app.styling.ColorScheme?,
    onCursorBlinkChanged: (Boolean) -> Unit,
    onCursorStyleChanged: (CursorStyle) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                stringResource(R.string.styling_cursor),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        item {
            SettingsCardSwitch(
                title = stringResource(R.string.styling_cursor_blink_title),
                description = stringResource(R.string.styling_cursor_blink_description),
                checked = settings.cursorBlink,
                onCheckedChange = onCursorBlinkChanged,
            )
        }
        item {
            CursorStyleSelector(
                currentStyle = settings.cursorStyle,
                scheme = currentScheme,
                onStyleSelected = onCursorStyleChanged,
            )
        }
    }
}

@Composable
private fun SettingsCardSwitch(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled) { onCheckedChange(!checked) }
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
            Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
        }
    }
}

@Composable
private fun CursorStyleSelector(
    currentStyle: CursorStyle,
    scheme: com.termux.app.styling.ColorScheme?,
    onStyleSelected: (CursorStyle) -> Unit,
) {
    // The little cursor swatches are drawn over the palette's own background and cursor colour, not
    // over hardcoded black and white: "block, underline, bar" is a shape question, but a black square
    // on a light theme reads as an empty box.
    val swatchBackground = scheme?.background?.let { androidx.compose.ui.graphics.Color(it) }
        ?: MaterialTheme.colorScheme.surfaceVariant
    val swatchInk = scheme?.cursor?.let { androidx.compose.ui.graphics.Color(it) }
        ?: MaterialTheme.colorScheme.onSurface

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(stringResource(R.string.styling_cursor_style), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CursorStyleOption(
                    name = stringResource(R.string.styling_cursor_block),
                    style = CursorStyle.BLOCK,
                    isSelected = currentStyle == CursorStyle.BLOCK,
                    background = swatchBackground,
                    ink = swatchInk,
                    onClick = { onStyleSelected(CursorStyle.BLOCK) },
                    modifier = Modifier.weight(1f),
                )
                CursorStyleOption(
                    name = stringResource(R.string.styling_cursor_underline),
                    style = CursorStyle.UNDERLINE,
                    isSelected = currentStyle == CursorStyle.UNDERLINE,
                    background = swatchBackground,
                    ink = swatchInk,
                    onClick = { onStyleSelected(CursorStyle.UNDERLINE) },
                    modifier = Modifier.weight(1f),
                )
                CursorStyleOption(
                    name = stringResource(R.string.styling_cursor_bar),
                    style = CursorStyle.BAR,
                    isSelected = currentStyle == CursorStyle.BAR,
                    background = swatchBackground,
                    ink = swatchInk,
                    onClick = { onStyleSelected(CursorStyle.BAR) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CursorStyleOption(
    name: String,
    style: CursorStyle,
    isSelected: Boolean,
    background: androidx.compose.ui.graphics.Color,
    ink: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedCard(
        modifier = modifier
            .clickable(onClick = onClick)
            .then(
                if (isSelected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                } else Modifier
            ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(background)
                    .padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                when (style) {
                    CursorStyle.BLOCK ->
                        Box(Modifier.size(16.dp).background(ink))
                    CursorStyle.UNDERLINE ->
                        Box(
                            Modifier
                                .width(16.dp)
                                .height(2.dp)
                                .align(Alignment.BottomCenter)
                                .background(ink),
                        )
                    CursorStyle.BAR ->
                        Box(
                            Modifier
                                .width(2.dp)
                                .height(16.dp)
                                .align(Alignment.CenterStart)
                                .background(ink),
                        )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
}
