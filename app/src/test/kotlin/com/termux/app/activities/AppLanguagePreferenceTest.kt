package com.termux.app.activities

import com.termux.app.locale.AppLocaleManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * Tests the in-app language setting as the user meets it: the language picker is backed by the same
 * tags [AppLocaleManager] accepts, and a tag written by the picker resolves to the right strings.
 *
 * The setting used to live in a `ListPreference` inside the old XML settings screen. That screen is
 * gone; the picker now lives in the Compose LanguageScreen, but the contract is unchanged — the values
 * the UI offers must be exactly the tags the manager accepts, and choosing one must change the strings
 * the app resolves. Those contracts are tested here without depending on the removed Activity.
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

    /** The picker's declared values stay in step with what the manager will actually store. */
    @Test
    fun `every offered entry maps to a supported tag`() {
        val values = context.resources.getStringArray(com.termux.R.array.app_language_values).toList()
        val entries = context.resources.getStringArray(com.termux.R.array.app_language_entries).toList()

        assertEquals(
            "The picker and AppLocaleManager.SUPPORTED_TAGS must list the same languages",
            AppLocaleManager.SUPPORTED_TAGS.toSet(),
            values.toSet(),
        )
        assertEquals(
            "Each entry needs a matching value, or the picker shows a blank row",
            entries.size,
            values.size,
        )
    }

    /** The chosen tag is stored where the manager reads it, unchanged. */
    @Test
    fun `language choice is stored and read back`() {
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_CHINESE_SIMPLIFIED)

        assertEquals(
            AppLocaleManager.TAG_CHINESE_SIMPLIFIED,
            AppLocaleManager.getSelectedTag(context),
        )
    }

    /**
     * The settings screen itself resolves the chosen language.
     *
     * This is the end-to-end check: `AppLocaleManager.wrap` is what `attachBaseContext` calls, so a test
     * that resolves a string through it fails if the chosen locale never reaches resources.
     */
    @Test
    fun `settings screen resolves the chosen language`() {
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_CHINESE_SIMPLIFIED)

        val title = AppLocaleManager.wrap(context)
            .getString(com.termux.R.string.settings_category_language)

        assertEquals("语言", title)
    }

    /** And it resolves English when the system default is used. */
    @Test
    fun `settings screen follows the system when nothing is chosen`() {
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_SYSTEM)

        val title = AppLocaleManager.wrap(context)
            .getString(com.termux.R.string.settings_category_language)

        assertEquals("Language", title)
    }
}
