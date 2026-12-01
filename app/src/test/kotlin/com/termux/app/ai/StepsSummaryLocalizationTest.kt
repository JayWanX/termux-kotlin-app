package com.termux.app.ai

import android.content.Context
import com.termux.app.locale.AppLocaleManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The tool-call summary must come out in the user's language, and must say "tool calls", not "Done".
 *
 * This is the localized overload, which the panel actually renders. It exists because the data class
 * holds no `Context`: [TurnMessage.stepsSummary] stays as an English default so plain-JVM tests can
 * assert on it without Android, and the panel passes a context in. Both paths are covered here so they
 * cannot drift into saying different things.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StepsSummaryLocalizationTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun message(vararg steps: TurnStep) = TurnMessage(
        role = ChatMsg.ROLE_ASSISTANT,
        text = "ok",
        steps = steps.toList(),
    )

    private fun step(label: String = "run", isError: Boolean = false, finished: Boolean = true) =
        TurnStep(
            label = label,
            detail = if (isError) "Error: nope" else "ok",
            finished = finished,
            isError = isError,
        )

    private fun localized(ctx: Context): Context {
        // `wrap` resolves the *stored* choice, so the choice has to be stored first. Calling wrap alone
        // returns the untouched context when the preference still says "system", which is why the first
        // version of this test asserted English text and failed.
        AppLocaleManager.setSelectedTag(ctx, AppLocaleManager.TAG_CHINESE_SIMPLIFIED)
        return AppLocaleManager.wrap(ctx)
    }


    @Test
    fun `the settled summary names tool calls in English`() {
        val summary = message(step(), step()).stepsSummary(context)

        assertTrue("Expected the row to name itself: $summary", summary.contains("Tool calls"))
        assertTrue("Expected the step count: $summary", summary.contains("2 steps"))
        assertTrue(
            "Expected no completion claim: $summary",
            !summary.contains("Done") && !summary.contains("Working"),
        )
    }

    @Test
    fun `an unfinished step reads as running`() {
        val summary = message(step(finished = false)).stepsSummary(context)

        assertTrue("A step still in flight must not read as settled: $summary", summary.contains("Running"))
    }

    @Test
    fun `one step is singular`() {
        val summary = message(step()).stepsSummary(context)

        assertTrue(summary.contains("1 step"))
        assertTrue("'1 steps' is wrong in English: $summary", !summary.contains("1 steps"))
    }

    @Test
    fun `a failure is counted`() {
        val summary = message(step(), step(isError = true)).stepsSummary(context)

        assertTrue("Expected the failure tally: $summary", summary.contains("1 failed"))
    }

    @Test
    fun `no failure tally when every step succeeded`() {
        val summary = message(step()).stepsSummary(context)

        assertTrue("Nothing failed, so nothing to report: $summary", !summary.contains("failed"))
    }

    @Test
    fun `no steps produces no summary`() {
        assertEquals("", message().stepsSummary(context))
    }

    @Test
    fun `the summary is translated`() {
        // Pinned in Chinese because that is the translation this project ships. The point is that the
        // rendered row uses resources at all: the previous implementation built the string in Kotlin,
        // so it stayed English in every locale.
        val chinese = localized(context)
        val summary = message(step(), step()).stepsSummary(chinese)

        assertTrue(
            "The summary must be localized, not built in code: $summary",
            summary.contains("工具调用"),
        )
        assertTrue("Each step counts: $summary", summary.contains("2 步"))
        assertTrue("No leftover English: $summary", !summary.contains("steps"))
    }

    @Test
    fun `the failure tally is translated`() {
        val summary = message(step(), step(isError = true)).stepsSummary(localized(context))

        assertTrue("Expected a localized failure tally: $summary", summary.contains("失败"))
    }
}
