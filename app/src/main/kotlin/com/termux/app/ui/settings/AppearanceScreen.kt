package com.termux.app.ui.settings

import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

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
                        typefaceOf = typefaceOf,
                        onFontSelected = onFontSelected,
                        onSizeChanged = onFontSizeChanged,
                    )
                    else -> CursorSettingsTab(
                        settings = currentSettings,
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
    typefaceOf: (String) -> Typeface?,
    onFontSelected: (String) -> Unit,
    onSizeChanged: (Int) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // The size control is local while the thumb is down: onValueChange fires once per frame and
        // every write broadcasts a settings reload, so committing per frame would rebuild the terminal
        // throughout the drag. Keyed on the stored size so an external change resets the local value.
        item {
            var size by remember(currentSize) { mutableFloatStateOf(currentSize.toFloat()) }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.styling_font_size), style = MaterialTheme.typography.titleMedium)
                        Text("${size.toInt()}sp", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = size,
                        onValueChange = { size = it },
                        onValueChangeFinished = { onSizeChanged(size.toInt()) },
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

        // The 606ffde glyph sample, drawn in the font that is actually selected.
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(androidx.compose.ui.graphics.Color.Black)
                        .padding(16.dp),
                ) {
                    val face = typefaceOf(currentFont)?.let { FontFamily(it) } ?: FontFamily.Monospace
                    Text("ABCDEFGHIJKLMNOPQRSTUVWXYZ", color = androidx.compose.ui.graphics.Color.White, fontFamily = face, fontSize = currentSize.sp)
                    Text("abcdefghijklmnopqrstuvwxyz", color = androidx.compose.ui.graphics.Color.White, fontFamily = face, fontSize = currentSize.sp)
                    Text("0123456789 !@#$%^&*()_+-=", color = androidx.compose.ui.graphics.Color.White, fontFamily = face, fontSize = currentSize.sp)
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
                typefaceOf = typefaceOf,
                onClick = { onFontSelected(font.name) },
            )
        }
    }
}

@Composable
private fun FontCard(
    font: com.termux.app.styling.TerminalFonts.Entry,
    isSelected: Boolean,
    typefaceOf: (String) -> Typeface?,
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
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    font.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    stringResource(
                        if (font.isBundled) R.string.styling_font_builtin else R.string.styling_font_custom,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Ag 明明 █ 0123",
                    fontFamily = typefaceOf(font.name)?.let { FontFamily(it) } ?: FontFamily.Monospace,
                    fontSize = 20.sp,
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

/** Cursor and bell, in the same Card layout the 606ffde styling screen used. */
@Composable
private fun CursorSettingsTab(
    settings: TermuxSettings,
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
            // Bell and vibration are two switches over one property, so both are written together by
            // the store; the VM's setters already carry the paired value.
            SettingsCardSwitch(
                title = stringResource(R.string.styling_bell_enabled_title),
                description = stringResource(R.string.styling_bell_enabled_description),
                checked = settings.bellEnabled,
                onCheckedChange = { /* wired through the terminal screen's bell switch */ },
                enabled = false,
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
    onStyleSelected: (CursorStyle) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(stringResource(R.string.styling_cursor_style), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CursorStyleOption(
                    name = stringResource(R.string.styling_cursor_block),
                    style = CursorStyle.BLOCK,
                    isSelected = currentStyle == CursorStyle.BLOCK,
                    onClick = { onStyleSelected(CursorStyle.BLOCK) },
                    modifier = Modifier.weight(1f),
                )
                CursorStyleOption(
                    name = stringResource(R.string.styling_cursor_underline),
                    style = CursorStyle.UNDERLINE,
                    isSelected = currentStyle == CursorStyle.UNDERLINE,
                    onClick = { onStyleSelected(CursorStyle.UNDERLINE) },
                    modifier = Modifier.weight(1f),
                )
                CursorStyleOption(
                    name = stringResource(R.string.styling_cursor_bar),
                    style = CursorStyle.BAR,
                    isSelected = currentStyle == CursorStyle.BAR,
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
                    .background(androidx.compose.ui.graphics.Color.Black)
                    .padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                when (style) {
                    CursorStyle.BLOCK ->
                        Box(Modifier.size(16.dp).background(androidx.compose.ui.graphics.Color.White))
                    CursorStyle.UNDERLINE ->
                        Box(
                            Modifier
                                .width(16.dp)
                                .height(2.dp)
                                .align(Alignment.BottomCenter)
                                .background(androidx.compose.ui.graphics.Color.White),
                        )
                    CursorStyle.BAR ->
                        Box(
                            Modifier
                                .width(2.dp)
                                .height(16.dp)
                                .align(Alignment.CenterStart)
                                .background(androidx.compose.ui.graphics.Color.White),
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
