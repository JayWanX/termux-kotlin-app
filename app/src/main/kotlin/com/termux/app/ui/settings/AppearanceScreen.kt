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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.termux.R
import com.termux.app.ui.settings.data.TermuxSettings
import androidx.hilt.navigation.compose.hiltViewModel

/**
 * The appearance screen: colours, font and cursor.
 *
 * **Every control has a preview.** The terminal preview draws the current palette as a real
 * terminal would; each colour scheme card shows its own ANSI stripes; each font card shows the
 * glyphs in that font's own typeface. What you are choosing is visible before you choose it.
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

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_category_appearance)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(R.string.styling_tab_colors)) },
                    icon = { Icon(Icons.Default.Palette, contentDescription = null) },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(R.string.styling_tab_fonts)) },
                    icon = { Icon(Icons.Default.TextFields, contentDescription = null) },
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text(stringResource(R.string.styling_tab_settings)) },
                )
            }

            val currentSettings = settings
            if (currentSettings == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.CircularProgressIndicator()
                }
            } else {
                when (selectedTab) {
                    0 -> ColoursTab(
                        schemes = schemes,
                        currentName = currentSettings.colorSchemeName,
                        onSelected = { viewModel.updateColorScheme(it) },
                    )
                    1 -> FontsTab(
                        fonts = fonts,
                        currentName = currentSettings.fontName,
                        currentSize = currentSettings.fontSize,
                        typefaceOf = { viewModel.typefaceOf(it) },
                        onFontSelected = { viewModel.updateFont(it) },
                        onSizeSelected = { viewModel.updateFontSize(it) },
                    )
                    else -> CursorTab(
                        settings = currentSettings,
                        onBlinkChanged = { viewModel.updateCursorBlink(it) },
                        onStyleChanged = { viewModel.updateCursorStyle(it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ColoursTab(
    schemes: List<com.termux.app.styling.ColorScheme>,
    currentName: String,
    onSelected: (com.termux.app.styling.ColorScheme) -> Unit,
) {
    val current = schemes.firstOrNull { it.name == currentName } ?: schemes.firstOrNull()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            current?.let { ColorSchemePreview(it) }
        }
        item {
            Text(
                stringResource(R.string.styling_color_schemes),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        items(schemes, key = { it.name }) { scheme ->
            ColorSchemeCard(
                scheme = scheme,
                isSelected = scheme.name == currentName,
                onClick = { onSelected(scheme); },
            )
        }
    }
}

@Composable
private fun ColorSchemePreview(scheme: com.termux.app.styling.ColorScheme) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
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
            Spacer(Modifier.height(12.dp))
            repeat(2) { rowBase ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (i in rowBase * 8 until rowBase * 8 + 8) {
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
}

@Composable
private fun ColorSchemeCard(
    scheme: com.termux.app.styling.ColorScheme,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    OutlinedCard(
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
            Column(modifier = Modifier.weight(1f)) {
                Text(scheme.name, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (i in 0..7) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(
                                    androidx.compose.ui.graphics.Color(scheme.getColor(i)),
                                    RoundedCornerShape(2.dp),
                                ),
                        )
                    }
                }
            }
            if (isSelected) {
                Icon(
                    Icons.Default.Check,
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
    currentName: String,
    currentSize: Int,
    typefaceOf: (String) -> Typeface?,
    onFontSelected: (String) -> Unit,
    onSizeSelected: (Int) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                stringResource(R.string.styling_font_size),
                style = MaterialTheme.typography.titleMedium,
            )
            // Local state while the thumb is down: onValueChange fires once per frame and each write
            // broadcasts a settings reload, so committing on every frame would rebuild the terminal
            // throughout the drag. Re-key on the stored size so an external change resets the local value.
            var size by remember(currentSize) { mutableFloatStateOf(currentSize.toFloat()) }
            androidx.compose.material3.Slider(
                value = size,
                onValueChange = { size = it },
                onValueChangeFinished = { onSizeSelected(size.toInt()) },
                valueRange = 8f..32f,
                steps = 23,
            )
            Text("${size.toInt()} sp", style = MaterialTheme.typography.bodySmall)
        }
        items(fonts, key = { it.name }) { font ->
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onFontSelected(font.name) }
                    .then(
                        if (font.name == currentName) {
                            Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                        } else Modifier
                    ),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(font.displayName, style = MaterialTheme.typography.titleMedium)
                    val typeface = typefaceOf(font.name)
                    Text(
                        "Ag 明明 █ 0123",
                        fontFamily = typeface?.let { FontFamily(it) } ?: FontFamily.Monospace,
                        fontSize = 20.sp,
                    )
                    Text(
                        stringResource(
                            if (font.isBundled) R.string.styling_font_builtin
                            else R.string.styling_font_custom,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun CursorTab(
    settings: com.termux.app.ui.settings.data.TermuxSettings,
    onBlinkChanged: (Boolean) -> Unit,
    onStyleChanged: (com.termux.app.ui.settings.data.CursorStyle) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.styling_cursor_blink_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.styling_cursor_blink_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = settings.cursorBlink, onCheckedChange = onBlinkChanged)
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.styling_cursor_style), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.termux.app.ui.settings.data.CursorStyle.entries.forEach { style ->
                OutlinedCard(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onStyleChanged(style) }
                        .then(
                            if (settings.cursorStyle == style) {
                                Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                            } else Modifier
                        ),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier.size(32.dp).background(androidx.compose.ui.graphics.Color.Black),
                            contentAlignment = Alignment.Center,
                        ) {
                            when (style) {
                                com.termux.app.ui.settings.data.CursorStyle.BLOCK ->
                                    Box(Modifier.size(16.dp).background(androidx.compose.ui.graphics.Color.White))
                                com.termux.app.ui.settings.data.CursorStyle.UNDERLINE ->
                                    Box(Modifier.width(16.dp).height(2.dp).align(Alignment.BottomCenter).background(androidx.compose.ui.graphics.Color.White))
                                com.termux.app.ui.settings.data.CursorStyle.BAR ->
                                    Box(Modifier.width(2.dp).height(16.dp).align(Alignment.CenterStart).background(androidx.compose.ui.graphics.Color.White))
                            }
                        }
                    }
                }
            }
        }
    }
}
