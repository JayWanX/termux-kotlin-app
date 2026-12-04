package com.termux.app.styling

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.termux.R
import com.termux.app.locale.AppLocaleManager
import com.termux.app.terminal.TerminalPalette
import com.termux.app.ui.compose.theme.TermuxTheme
import com.termux.app.ui.settings.LocalizedNames
import com.termux.shared.logger.Logger
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Activity for terminal styling configuration.
 * 
 * Allows users to:
 * - Select color schemes
 * - Choose fonts
 * - Adjust font size
 * - Configure terminal appearance settings
 */
@AndroidEntryPoint
class StylingActivity : ComponentActivity() {

    /** Applies the language chosen inside the app before any resource is inflated. */
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(AppLocaleManager.wrap(newBase))
    }

    companion object {
        private const val LOG_TAG = "StylingActivity"
    }
    
    @Inject
    lateinit var stylingManager: StylingManager
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        Logger.logInfo(LOG_TAG, "StylingActivity opened")
        
        setContent {
            // Derived straight from the active scheme's background instead of looking a Theme up by
            // name: the palette only depends on whether that background is dark, and the old
            // name-matching silently fell back to Dark Steel whenever a custom scheme did not
            // happen to share a built-in theme's name.
            //
            // Keyed on the scheme, and that key is load-bearing: this screen's whole purpose is changing
            // that scheme, and an unkeyed `remember` computed the palette once and kept it. The page then
            // stayed in whatever colours it opened with — so switching to a light scheme left a dark-styled
            // settings page over a light terminal, which is the "colours are a mess" report.
            var paletteScheme by remember { mutableStateOf(stylingManager.getCurrentScheme()) }
            val palette = remember(paletteScheme) {
                TerminalPalette.fromBackground(paletteScheme.background.toLong())
            }

            TermuxTheme(palette = palette) {
                StylingScreen(
                    stylingManager = stylingManager,
                    onSchemeApplied = { paletteScheme = it },
                    onClose = { finish() }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StylingScreen(
    stylingManager: StylingManager,
    /** Reports a scheme the user picked, so the activity can repaint the whole screen in it. */
    onSchemeApplied: (ColorScheme) -> Unit = {},
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    
    // State
    var selectedTab by remember { mutableStateOf(0) }
    var currentScheme by remember { mutableStateOf(stylingManager.getCurrentScheme()) }
    var currentSettings by remember { mutableStateOf<StylingSettings?>(null) }
    var schemes by remember { mutableStateOf(emptyList<ColorScheme>()) }
    var fonts by remember { mutableStateOf(emptyList<FontManager.FontInfo>()) }
    
    // Load data
    LaunchedEffect(Unit) {
        schemes = stylingManager.getAvailableSchemes()
        fonts = stylingManager.getAvailableFonts()
        currentSettings = stylingManager.getCurrentSettings()
    }
    
    // The screen is already wrapped in [TermuxTheme] by the activity, which resolves the active
    // terminal scheme; re-wrapping here with no argument would reset it to the fallback palette.
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.styling_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.ArrowBack, stringResource(R.string.action_back))
                    }
                },
                // Explicit, not the defaults. The default title colour is `onSurface`, which is correct
                // only when the bar's container is also the surface; without pairing them the title could
                // be drawn in one role over a container of another and disappear. The settings screen had
                // this right and this one did not, which is why the title was the part missing here.
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Tabs
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(R.string.styling_tab_colors)) },
                    icon = { Icon(Icons.Default.Palette, null) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(R.string.styling_tab_fonts)) },
                    icon = { Icon(Icons.Default.TextFields, null) }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text(stringResource(R.string.styling_tab_settings)) },
                    icon = { Icon(Icons.Default.Settings, null) }
                )
            }

            // Tab content
            when (selectedTab) {
                0 -> ColorSchemesTab(
                    schemes = schemes,
                    currentScheme = currentScheme,
                    onSchemeSelected = { scheme ->
                        scope.launch {
                            stylingManager.setColorScheme(scheme)
                            currentScheme = scheme
                            // Repaints this screen in the scheme just chosen, so what the user sees while
                            // picking matches what the terminal will render.
                            onSchemeApplied(scheme)
                        }
                    }
                )
                1 -> FontsTab(
                    fonts = fonts,
                    currentFont = currentSettings?.fontName ?: "default",
                    currentSize = currentSettings?.fontSize ?: 14,
                    onFontSelected = { fontName ->
                        scope.launch {
                            stylingManager.setFont(fontName)
                            currentSettings = stylingManager.getCurrentSettings()
                        }
                    },
                    onSizeChanged = { size ->
                        scope.launch {
                            stylingManager.setFontSize(size)
                            currentSettings = stylingManager.getCurrentSettings()
                        }
                    }
                )
                2 -> SettingsTab(
                    settings = currentSettings,
                    onSettingsChanged = { settings ->
                        scope.launch {
                            stylingManager.setBoldText(settings.boldText)
                            stylingManager.setCursorBlink(settings.cursorBlink)
                            stylingManager.setCursorStyle(settings.cursorStyle)
                            stylingManager.setBellEnabled(settings.bellEnabled)
                            stylingManager.setVibrateOnBell(settings.vibrateOnBell)
                            currentSettings = stylingManager.getCurrentSettings()
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun ColorSchemesTab(
    schemes: List<ColorScheme>,
    currentScheme: ColorScheme,
    onSchemeSelected: (ColorScheme) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Preview
        item {
            ColorSchemePreview(scheme = currentScheme)
        }
        
        // Scheme list
        item {
            Text(
                stringResource(R.string.styling_color_schemes),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
        
        items(schemes) { scheme ->
            ColorSchemeCard(
                scheme = scheme,
                isSelected = scheme.name == currentScheme.name,
                onClick = { onSchemeSelected(scheme) }
            )
        }
    }
}

@Composable
fun ColorSchemePreview(scheme: ColorScheme) {
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(scheme.background))
                .padding(16.dp)
        ) {
            Text(
                stringResource(R.string.styling_terminal_preview),
                color = Color(scheme.foreground),
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "$ echo \"Hello, Termux!\"",
                color = Color(scheme.foreground),
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp
            )
            Text(
                "Hello, Termux!",
                color = Color(scheme.color2), // Green
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp
            )
            Text(
                "$ ls -la",
                color = Color(scheme.foreground),
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp
            )
            Row {
                Text("drwxr-xr-x ", color = Color(scheme.color4), fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                Text("home", color = Color(scheme.color6), fontFamily = FontFamily.Monospace, fontSize = 14.sp)
            }
            Row {
                Text("-rw-r--r-- ", color = Color(scheme.foreground), fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                Text("file.txt", color = Color(scheme.foreground), fontFamily = FontFamily.Monospace, fontSize = 14.sp)
            }
            
            // Color palette preview
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (i in 0..7) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(16.dp)
                            .background(Color(scheme.getColor(i)))
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (i in 8..15) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(16.dp)
                            .background(Color(scheme.getColor(i)))
                    )
                }
            }
        }
    }
}

@Composable
fun ColorSchemeCard(
    scheme: ColorScheme,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .then(
                if (isSelected) Modifier.border(
                    2.dp,
                    MaterialTheme.colorScheme.primary,
                    RoundedCornerShape(12.dp)
                ) else Modifier
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Color preview squares
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(scheme.background))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                for (i in listOf(1, 2, 3, 4, 5, 6)) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .background(Color(scheme.getColor(i)))
                    )
                }
            }
            
            Spacer(modifier = Modifier.width(16.dp))
            
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    LocalizedNames.colorSchemeNameRes(scheme.name)
                        ?.let { stringResource(it) } ?: scheme.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
                if (scheme.description.isNotEmpty()) {
                    Text(
                        LocalizedNames.colorSchemeDescriptionRes(scheme.description)
                            ?.let { stringResource(it) } ?: scheme.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            
            if (isSelected) {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = stringResource(R.string.action_selected),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun FontsTab(
    fonts: List<FontManager.FontInfo>,
    currentFont: String,
    currentSize: Int,
    onFontSelected: (String) -> Unit,
    onSizeChanged: (Int) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Font size slider
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.styling_font_size),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "${currentSize}sp",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = currentSize.toFloat(),
                        onValueChange = { onSizeChanged(it.toInt()) },
                        valueRange = 6f..42f,
                        steps = 35,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("6sp", style = MaterialTheme.typography.bodySmall)
                        Text("42sp", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        
        // Font preview
        item {
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black)
                        .padding(16.dp)
                ) {
                    Text(
                        "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        fontSize = currentSize.sp
                    )
                    Text(
                        "abcdefghijklmnopqrstuvwxyz",
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        fontSize = currentSize.sp
                    )
                    Text(
                        "0123456789 !@#$%^&*()_+-=",
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        fontSize = currentSize.sp
                    )
                    Text(
                        "{}[]|\\:\";<>?,./`~",
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        fontSize = currentSize.sp
                    )
                }
            }
        }
        
        item {
            Text(
                stringResource(R.string.styling_available_fonts),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
        
        items(fonts) { font ->
            FontCard(
                font = font,
                isSelected = font.name == currentFont,
                onClick = { onFontSelected(font.name) }
            )
        }
    }
}

@Composable
fun FontCard(
    font: FontManager.FontInfo,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .then(
                if (isSelected) Modifier.border(
                    2.dp,
                    MaterialTheme.colorScheme.primary,
                    RoundedCornerShape(12.dp)
                ) else Modifier
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    font.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    stringResource(
                        if (font.isBuiltIn) R.string.styling_font_builtin
                        else R.string.styling_font_custom
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            
            if (isSelected) {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = stringResource(R.string.action_selected),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun SettingsTab(
    settings: StylingSettings?,
    onSettingsChanged: (StylingSettings) -> Unit
) {
    if (settings == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }
    
    var localSettings by remember(settings) { mutableStateOf(settings) }
    
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text(
                stringResource(R.string.styling_text_rendering),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
        
        item {
            SettingsSwitch(
                title = stringResource(R.string.styling_bold_text_title),
                description = stringResource(R.string.styling_bold_text_description),
                checked = localSettings.boldText,
                onCheckedChange = { 
                    localSettings = localSettings.copy(boldText = it)
                    onSettingsChanged(localSettings)
                }
            )
        }
        
        item {
            Text(
                stringResource(R.string.styling_cursor),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
        
        item {
            SettingsSwitch(
                title = stringResource(R.string.styling_cursor_blink_title),
                description = stringResource(R.string.styling_cursor_blink_description),
                checked = localSettings.cursorBlink,
                onCheckedChange = { 
                    localSettings = localSettings.copy(cursorBlink = it)
                    onSettingsChanged(localSettings)
                }
            )
        }
        
        item {
            CursorStyleSelector(
                currentStyle = localSettings.cursorStyle,
                onStyleSelected = { style ->
                    localSettings = localSettings.copy(cursorStyle = style)
                    onSettingsChanged(localSettings)
                }
            )
        }
        
        item {
            Text(
                stringResource(R.string.styling_bell),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
        
        item {
            SettingsSwitch(
                title = stringResource(R.string.styling_bell_enabled_title),
                description = stringResource(R.string.styling_bell_enabled_description),
                checked = localSettings.bellEnabled,
                onCheckedChange = { 
                    localSettings = localSettings.copy(bellEnabled = it)
                    onSettingsChanged(localSettings)
                }
            )
        }
        
        item {
            SettingsSwitch(
                title = stringResource(R.string.styling_vibrate_on_bell_title),
                description = stringResource(R.string.styling_vibrate_on_bell_description),
                checked = localSettings.vibrateOnBell,
                onCheckedChange = { 
                    localSettings = localSettings.copy(vibrateOnBell = it)
                    onSettingsChanged(localSettings)
                }
            )
        }
    }
}

@Composable
fun SettingsSwitch(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onCheckedChange(!checked) }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}

@Composable
fun CursorStyleSelector(
    currentStyle: String,
    onStyleSelected: (String) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.styling_cursor_style),
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CursorStyleOption(
                    name = stringResource(R.string.styling_cursor_block),
                    style = "block",
                    isSelected = currentStyle == "block",
                    onClick = { onStyleSelected("block") },
                    modifier = Modifier.weight(1f)
                )
                CursorStyleOption(
                    name = stringResource(R.string.styling_cursor_underline),
                    style = "underline",
                    isSelected = currentStyle == "underline",
                    onClick = { onStyleSelected("underline") },
                    modifier = Modifier.weight(1f)
                )
                CursorStyleOption(
                    name = stringResource(R.string.styling_cursor_bar),
                    style = "bar",
                    isSelected = currentStyle == "bar",
                    onClick = { onStyleSelected("bar") },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun CursorStyleOption(
    name: String,
    style: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedCard(
        modifier = modifier
            .clickable(onClick = onClick)
            .then(
                if (isSelected) Modifier.border(
                    2.dp,
                    MaterialTheme.colorScheme.primary,
                    RoundedCornerShape(8.dp)
                ) else Modifier
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Cursor preview
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(Color.Black)
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                when (style) {
                    "block" -> Box(
                        modifier = Modifier
                            .size(16.dp)
                            .background(Color.White)
                    )
                    "underline" -> Box(
                        modifier = Modifier
                            .width(16.dp)
                            .height(2.dp)
                            .align(Alignment.BottomCenter)
                            .background(Color.White)
                    )
                    "bar" -> Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(16.dp)
                            .align(Alignment.CenterStart)
                            .background(Color.White)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
            )
        }
    }
}
