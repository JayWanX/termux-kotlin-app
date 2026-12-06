package com.termux.app.ui.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import com.termux.app.ui.settings.data.BackKeyBehavior
import com.termux.app.ui.settings.data.CursorStyle
import com.termux.app.ui.settings.data.TermuxSettings
import com.termux.app.ui.settings.data.VolumeKeysBehavior
import com.termux.shared.theme.TermuxUiColorScheme
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the settings pages to PNGs so their layout can be reviewed without a device.
 *
 * The complaints that started this round were entirely visual — a margin that was not there, groups
 * folded behind chevrons, an appearance page that had lost its cards. No string assertion describes
 * any of that, so the pages are drawn and the files are the review.
 *
 * **One page per class.** Robolectric can only lay out a Compose tree once per JVM: a second
 * `ComposeView` in the same process measures at zero, and its `LazyColumn` reports no items. The build
 * forks every class for that reason (`forkEvery = 1`), so each page gets its own class.
 */
private object SettingsShot {

    val sample = TermuxSettings(
        fontSize = 14,
        softKeyboardEnabled = true,
        keepScreenOn = false,
        toolbarVisible = true,
        cursorBlink = true,
        cursorStyle = CursorStyle.BLOCK,
        bellEnabled = true,
        vibrateOnBell = true,
        backKeyBehavior = BackKeyBehavior.BACK,
        volumeKeysBehavior = VolumeKeysBehavior.VOLUME,
        marginHorizontal = 0,
        marginVertical = 0,
        toolbarHeightScaleFactor = 1f,
        extraKeysTextAllCaps = false,
        logLevel = 1,
        terminalViewKeyLogging = false,
        pluginErrorNotifications = true,
        crashReportNotifications = true,
        colorSchemeName = "Default",
        fontName = "default",
    )

    fun render(fileName: String, content: @Composable () -> Unit) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val scheme = TermuxUiColorScheme.LIGHT
        val palette = com.termux.app.terminal.TerminalPalette.fromBackground(0xFFFFFFFF)

        activity.setContentView(
            ComposeView(activity).apply {
                setContent {
                    com.termux.app.ui.compose.theme.TermuxTheme(palette = palette) {
                        Surface(color = Color(scheme.surface), modifier = Modifier.fillMaxSize()) {
                            content()
                        }
                    }
                }
            },
        )

        val width = 720
        val height = 1600
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, width, height)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))

        val out = File("build/settings").apply { mkdirs() }.resolve(fileName)
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        assertTrue(
            "$fileName painted only ${pixels.toHashSet().size} colour(s) — nothing was laid out",
            pixels.toHashSet().size > 5,
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class SettingsMainScreenshotTest {
    @Test
    fun `the main settings page`() {
        // A new file name each change: a screenshot replaced under the same path is served from cache
        // in review tools, so an old layout gets read as the current one.
        SettingsShot.render("main-v4.png") {
            SettingsScreenContent(onNavigateBack = {})
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class SettingsAppearanceScreenshotTest {
    @Test
    fun `the appearance page`() {
        val fonts = com.termux.app.styling.TerminalFonts(
            org.robolectric.RuntimeEnvironment.getApplication(),
        )
        val manager = com.termux.app.styling.StylingManager(fonts)
        SettingsShot.render("appearance-v5.png") {
            AppearanceScreenContent(
                settings = SettingsShot.sample,
                schemes = manager.getAvailableSchemes(),
                fonts = manager.getAvailableFonts(),
                typefaceOf = { name -> runCatching { manager.typefaceOf(name) }.getOrNull() },
                onNavigateBack = {},
            )
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class SettingsPluginsScreenshotTest {
    @Test
    fun `the plugins hub`() {
        SettingsShot.render("plugins.png") {
            PluginsScreen(onNavigateBack = {})
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class SettingsAppearanceFontsScreenshotTest {
    @Test
    fun `the fonts tab`() {
        val fonts = com.termux.app.styling.TerminalFonts(
            org.robolectric.RuntimeEnvironment.getApplication(),
        )
        val manager = com.termux.app.styling.StylingManager(fonts)
        SettingsShot.render("appearance-fonts.png") {
            AppearanceScreenContent(
                // 16sp with a 2.75x density is the case that used to render as 16dp-tall text: the
                // store's pixel value was drawn as sp, and the slider wrote the opposite way.
                settings = SettingsShot.sample.copy(fontSize = 44, colorSchemeName = "Default"),
                schemes = manager.getAvailableSchemes(),
                fonts = manager.getAvailableFonts(),
                typefaceOf = { name -> runCatching { manager.typefaceOf(name) }.getOrNull() },
                onNavigateBack = {},
                initialTab = 1,
            )
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class SettingsAppearanceFontsLightScreenshotTest {
    @Test
    fun `the fonts tab follows a light colour scheme`() {
        // The preview used to be hardcoded black-on-white, so a light scheme showed a black block in
        // the middle of a pale page. This screenshot is the check that it now takes the palette's own
        // background and foreground.
        val fonts = com.termux.app.styling.TerminalFonts(
            org.robolectric.RuntimeEnvironment.getApplication(),
        )
        val manager = com.termux.app.styling.StylingManager(fonts)
        val lightScheme = manager.getAvailableSchemes()
            .firstOrNull { !com.termux.app.terminal.TerminalPalette.fromBackground(it.background.toLong()).isDark }
            ?: manager.getAvailableSchemes().first()

        SettingsShot.render("appearance-fonts-light.png") {
            AppearanceScreenContent(
                settings = SettingsShot.sample.copy(
                    fontSize = 44,
                    colorSchemeName = lightScheme.name,
                ),
                schemes = manager.getAvailableSchemes(),
                fonts = manager.getAvailableFonts(),
                typefaceOf = { name -> runCatching { manager.typefaceOf(name) }.getOrNull() },
                onNavigateBack = {},
                initialTab = 1,
            )
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class SettingsTermuxScreenshotTest {
    @Test
    fun `the termux entry`() {
        // The ViewModel-free body: this page has no injectable state to supply, and Hilt is not
        // available in a bare ComponentActivity.
        SettingsShot.render("termux-v2.png") {
            TermuxScreenContent(
                settings = SettingsShot.sample.copy(softKeyboardEnabledOnlyIfNoHardware = true),
                onNavigateBack = {},
            )
        }
    }
}

/**
 * The terminal's overflow card.
 *
 * Drawn on its own (no page around it) because the two things under review are its width and whether
 * the wake-lock row reads as engaged: the card is half a side panel wide, and the lock row shows an open
 * padlock with an "On" marker while the wake lock is held.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class TerminalMoreMenuScreenshotTest {

    private fun render(fileName: String, keepScreenOn: Boolean, screenWidthPx: Int, density: Float) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val palette = TermuxUiColorScheme.DARK
        val menuWidth = androidx.compose.ui.unit.Dp(
            com.termux.app.terminal.TerminalMoreMenuMetrics.widthDp(screenWidthPx, density),
        )

        activity.setContentView(
            ComposeView(activity).apply {
                setContent {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier
                                .align(androidx.compose.ui.Alignment.BottomEnd)
                                // The same 12dp inset the activity puts on the card's host, so the
                                // screenshot shows the card where it really appears.
                                .padding(12.dp),
                        ) {
                            com.termux.app.terminal.TerminalMoreMenu(
                                items = com.termux.app.terminal.terminalMenuItems(
                                    assistantAvailable = true,
                                    canKill = true,
                                    keepScreenOn = keepScreenOn,
                                    onReset = {},
                                    onKill = {},
                                    onWakeLock = {},
                                    onSessions = {},
                                    onAssistant = {},
                                    onSettings = {},
                                ),
                                palette = palette,
                                width = menuWidth,
                            )
                        }
                    }
                }
            },
        )

        val width = 720
        val height = 900
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, width, height)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))

        val out = File("build/settings").apply { mkdirs() }.resolve(fileName)
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        assertTrue(
            "$fileName painted only ${pixels.toHashSet().size} colour(s) — nothing was laid out",
            pixels.toHashSet().size > 5,
        )
    }

    @Test
    fun `the menu with the wake lock off`() = render(
        "more-menu-off.png",
        keepScreenOn = false,
        // The user's device: 1600px wide at density 2.0, so an 800dp tablet. A side panel is 288dp and
        // half of it is 144dp.
        screenWidthPx = 1600,
        density = 2.0f,
    )

    @Test
    fun `the menu with the wake lock on`() = render(
        "more-menu-on.png",
        keepScreenOn = true,
        screenWidthPx = 1600,
        density = 2.0f,
    )

    @Test
    fun `the menu stays readable on a narrow phone`() = render(
        // 1080px at 2.75 density: a 393dp phone. Half a panel there is ~70dp, which wrapped every label
        // to one character per line; the floor is what keeps it legible.
        "more-menu-phone.png",
        keepScreenOn = false,
        screenWidthPx = 1080,
        density = 2.75f,
    )
}

