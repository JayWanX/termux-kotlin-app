package com.termux.app.activities

import android.content.Context
import android.os.Bundle
import android.os.Environment
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.termux.R
import com.termux.shared.activities.ReportActivity
import com.termux.shared.file.FileUtils
import com.termux.shared.models.ReportInfo
import com.termux.app.models.UserAction
import com.termux.app.terminal.TermuxTerminalSessionActivityClient
import com.termux.shared.termux.settings.preferences.TermuxAPIAppSharedPreferences
import com.termux.shared.termux.settings.preferences.TermuxFloatAppSharedPreferences
import com.termux.shared.termux.settings.preferences.TermuxTaskerAppSharedPreferences
import com.termux.shared.termux.settings.preferences.TermuxWidgetAppSharedPreferences
import com.termux.shared.android.AndroidUtils
import com.termux.shared.termux.TermuxConstants
import com.termux.shared.termux.TermuxUtils
import com.termux.shared.activity.media.AppCompatActivityUtils

class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Preference screens are inflated from XML, so they cannot be painted from code the way the
        // Compose surfaces are: the theme has to be chosen before super.onCreate().
        setTheme(
            if (TermuxTerminalSessionActivityClient.preferredPaletteIsDark(this)) {
                R.style.Theme_TermuxApp_Settings
            } else {
                R.style.Theme_TermuxApp_Settings_Light
            }
        )
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_settings)
        if (savedInstanceState == null) {
            supportFragmentManager
                .beginTransaction()
                .replace(R.id.settings, RootPreferencesFragment())
                .commit()
        }

        AppCompatActivityUtils.setToolbar(this, com.termux.shared.R.id.toolbar)
        AppCompatActivityUtils.setShowBackButtonInActionBar(this, true)
        applyStatusBarInset()
    }

    /**
     * Pushes the content down out from under the status bar.
     *
     * The window is translucent-status like the terminal screen, so the layout starts at y = 0 and the
     * toolbar's title ran into the clock. The fix is to inset the content by the height the system
     * actually reports, not to make the bar opaque: an opaque bar only hides the overlap while the bar
     * and the toolbar happen to be the same colour, and it makes this screen's chrome jump relative to
     * the terminal's.
     *
     * Done here rather than with `android:fitsSystemWindows="true"` on the root layout. That flag asks
     * the root to inset its *children*, which for this layout means the frame holding the preference
     * list also loses the height — the list then ends above the navigation bar with a gap that nothing
     * paints. Padding on the root keeps the child's own bounds intact and only moves it down.
     *
     * Accumulated rather than assigned: the listener runs on every inset change (keyboard, rotation,
     * cutout), and overwriting the padding would also discard the horizontal insets in landscape.
     */
    private fun applyStatusBarInset() {
        val root = findViewById<View>(R.id.activity_settings_root) ?: return
        val initialPaddingTop = root.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            var insetTop = bars.top
            // Keep the content clear of the cutout as well, which is taller than the status bar on
            // some devices and is reported under a separate type.
            insetTop = maxOf(insetTop, insets.getInsets(WindowInsetsCompat.Type.displayCutout()).top)
            view.setPadding(
                view.paddingLeft,
                initialPaddingTop + insetTop,
                view.paddingRight,
                view.paddingBottom,
            )
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    @Suppress("DEPRECATION")
    override fun onSupportNavigateUp(): Boolean {
        onBackPressed()
        return true
    }

    class RootPreferencesFragment : PreferenceFragmentCompat() {
        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            val context = context ?: return

            setPreferencesFromResource(R.xml.root_preferences, rootKey)

            Thread {
                configureTermuxAPIPreference(context)
                configureTermuxFloatPreference(context)
                configureTermuxTaskerPreference(context)
                configureTermuxWidgetPreference(context)
                configureAboutPreference(context)
            }.start()
        }

        private fun configureTermuxAPIPreference(context: Context) {
            val termuxAPIPreference = findPreference<Preference>("termux_api")
            if (termuxAPIPreference != null) {
                // Termux:API is built-in since v2.0.5 - always show settings
                termuxAPIPreference.isVisible = true
            }
        }

        private fun configureTermuxFloatPreference(context: Context) {
            val termuxFloatPreference = findPreference<Preference>("termux_float")
            if (termuxFloatPreference != null) {
                // Termux:Float is still a separate app - check if installed
                val preferences = TermuxFloatAppSharedPreferences.build(context, false)
                termuxFloatPreference.isVisible = preferences != null
            }
        }

        private fun configureTermuxTaskerPreference(context: Context) {
            val termuxTaskerPreference = findPreference<Preference>("termux_tasker")
            if (termuxTaskerPreference != null) {
                // Termux:Tasker is still a separate app - check if installed
                val preferences = TermuxTaskerAppSharedPreferences.build(context, false)
                termuxTaskerPreference.isVisible = preferences != null
            }
        }

        private fun configureTermuxWidgetPreference(context: Context) {
            val termuxWidgetPreference = findPreference<Preference>("termux_widget")
            if (termuxWidgetPreference != null) {
                // Termux:Widget is built-in since v2.0.5 - always show settings
                termuxWidgetPreference.isVisible = true
            }
        }

        private fun configureAboutPreference(context: Context) {
            val aboutPreference = findPreference<Preference>("about")
            if (aboutPreference != null) {
                aboutPreference.setOnPreferenceClickListener {
                    Thread {
                        val title = "About"

                        val aboutString = StringBuilder()
                        aboutString.append(TermuxUtils.getAppInfoMarkdownString(context, TermuxUtils.AppInfoMode.TERMUX_AND_PLUGIN_PACKAGES))
                        aboutString.append("\n\n").append(AndroidUtils.getDeviceInfoMarkdownString(context, true))
                        aboutString.append("\n\n").append(TermuxUtils.getImportantLinksMarkdownString(context))

                        val userActionName = UserAction.ABOUT.name

                        val reportInfo = ReportInfo(
                            userActionName,
                            TermuxConstants.TERMUX_APP.TERMUX_SETTINGS_ACTIVITY_NAME,
                            title
                        )
                        reportInfo.setReportString(aboutString.toString())
                        reportInfo.setReportSaveFileLabelAndPath(
                            userActionName,
                            Environment.getExternalStorageDirectory().toString() + "/" +
                                FileUtils.sanitizeFileName(TermuxConstants.TERMUX_APP_NAME + "-" + userActionName + ".log", true, true)
                        )

                        ReportActivity.startReportActivity(context, reportInfo)
                    }.start()

                    true
                }
            }
        }
    }
}
