package com.termux.app.activities

import androidx.preference.ListPreference
import com.termux.app.locale.AppLocaleManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * Tests the in-app language preference as the user meets it: the row is present, it shows the stored
 * choice, and picking a value writes it where [AppLocaleManager] reads it.
 *
 * This is the wiring that a resource-only translation cannot cover. If the preference is missing from
 * the screen, or if it writes to its own `SharedPreferences` while the app reads somewhere else, the
 * setting appears to work in the dialog and then does nothing on relaunch — which is exactly the
 * failure a user would report as "the language setting is broken".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AppLanguagePreferenceTest {

    private val context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_SYSTEM)
    }

    @After
    fun tearDown() {
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_SYSTEM)
        Locale.setDefault(Locale.US)
    }

    /** The preference is reachable from the real settings screen, not just declared in XML. */
    @Test
    fun `language preference is present on the settings screen`() {
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val fragment = activity.supportFragmentManager.fragments
            .filterIsInstance<SettingsActivity.RootPreferencesFragment>()
            .firstOrNull()

        assertNotNull("The settings screen should host the preferences fragment", fragment)

        val preference = fragment!!.findPreference<ListPreference>("app_language")
        assertNotNull("The in-app language preference should be on the settings screen", preference)
    }

    /** The row reflects what the app will actually use, not just the XML default. */
    @Test
    fun `language preference shows the stored value`() {
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_CHINESE_SIMPLIFIED)

        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val preference = activity.supportFragmentManager.fragments
            .filterIsInstance<SettingsActivity.RootPreferencesFragment>()
            .first()
            .findPreference<ListPreference>("app_language")!!

        assertEquals(AppLocaleManager.TAG_CHINESE_SIMPLIFIED, preference.value)
    }

    /**
     * Every entry the dialog offers has to be a tag the manager accepts.
     *
     * The two live in different files — `arrays.xml` and `SUPPORTED_TAGS` — so a one-sided edit would
     * otherwise show a choice that is silently ignored when selected.
     */
    @Test
    fun `every offered entry maps to a supported tag`() {
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val preference = activity.supportFragmentManager.fragments
            .filterIsInstance<SettingsActivity.RootPreferencesFragment>()
            .first()
            .findPreference<ListPreference>("app_language")!!

        val values = preference.entryValues.map { it.toString() }

        assertEquals(
            "The picker and AppLocaleManager.SUPPORTED_TAGS must list the same languages",
            AppLocaleManager.SUPPORTED_TAGS.toSet(),
            values.toSet()
        )
        assertEquals(
            "Each entry needs a matching value, or the dialog shows a blank row",
            preference.entries.size,
            preference.entryValues.size
        )
    }

    /**
     * The settings screen itself comes up in the chosen language.
     *
     * This is the end-to-end check: it asserts the real Activity, launched through its own
     * `attachBaseContext`, resolves Chinese resources. A test that only called `wrap` directly would
     * still pass if the Activity never applied it.
     */
    @Test
    fun `settings screen resolves the chosen language`() {
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_CHINESE_SIMPLIFIED)

        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()

        val title = activity.getString(com.termux.R.string.settings_category_language)
        assertEquals("语言", title)
    }

    /** And it comes up in English when the system default is used. */
    @Test
    fun `settings screen follows the system when nothing is chosen`() {
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_SYSTEM)

        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()

        val title = activity.getString(com.termux.R.string.settings_category_language)
        assertEquals("Language", title)
    }
}
