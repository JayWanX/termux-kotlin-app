package com.termux.app.locale

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * Tests for the in-app language override.
 *
 * These cover the two things that silently break an in-app language setting: the stored tag not
 * surviving a round trip, and `wrap` not actually changing which resource set is resolved. The second
 * is the one worth guarding — a `Configuration` that sets only [Configuration.setLocale] looks correct
 * but leaves the [android.content.res.LocaleList] pointing at the old language, so the UI stays in the
 * device language and nothing throws.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AppLocaleManagerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_SYSTEM)
    }

    @After
    fun tearDown() {
        // The process-wide default locale is shared by every test in the JVM, so leaving it on Chinese
        // would make any test that formats a date depend on the order the tests ran in.
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_SYSTEM)
        Locale.setDefault(Locale.US)
    }

    @Test
    fun `defaults to following the system when never set`() {
        assertEquals(AppLocaleManager.TAG_SYSTEM, AppLocaleManager.getSelectedTag(context))
    }

    @Test
    fun `stored tag survives a round trip`() {
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_CHINESE_SIMPLIFIED)
        assertEquals(
            AppLocaleManager.TAG_CHINESE_SIMPLIFIED,
            AppLocaleManager.getSelectedTag(context)
        )
    }

    @Test
    fun `an unsupported tag is not stored`() {
        AppLocaleManager.setSelectedTag(context, "zh-CN")
        AppLocaleManager.setSelectedTag(context, "tlh")

        // The bogus value must not be accepted, so the previous valid choice is still what is read.
        assertEquals(
            AppLocaleManager.TAG_CHINESE_SIMPLIFIED,
            AppLocaleManager.getSelectedTag(context)
        )
    }

    @Test
    fun `wrapping with a chosen language resolves that language`() {
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_CHINESE_SIMPLIFIED)

        val wrapped = AppLocaleManager.wrap(context)
        val resolved = wrapped.resources.configuration.locales.get(0)

        assertEquals("zh", resolved.language)
        assertEquals("CN", resolved.country)
    }

    @Test
    fun `wrapping actually changes the resolved string`() {
        val english = AppLocaleManager.wrap(context).getString(com.termux.R.string.settings_title)

        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_CHINESE_SIMPLIFIED)
        val chinese = AppLocaleManager.wrap(context).getString(com.termux.R.string.settings_title)

        assertNotEquals(
            "The same resource must resolve differently once Chinese is selected",
            english,
            chinese
        )
        assertEquals("设置", chinese)
    }

    @Test
    fun `following the system does not force a locale`() {
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_CHINESE_SIMPLIFIED)
        AppLocaleManager.setSelectedTag(context, AppLocaleManager.TAG_SYSTEM)

        val wrapped = AppLocaleManager.wrap(context)

        // Returning the system locale means the device's own language wins; on the Robolectric default
        // that is English, so the Chinese resource must not be the one resolved.
        assertTrue(
            "Following the system must fall back to the device language, not the last picked one",
            wrapped.resources.configuration.locales.get(0).language != "zh"
        )
    }
}
