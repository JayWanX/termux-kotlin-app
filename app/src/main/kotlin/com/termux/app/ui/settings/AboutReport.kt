package com.termux.app.ui.settings

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.termux.R

/**
 * Builds the About report and opens `ReportActivity`.
 *
 * Reached directly from the About row on the settings main page. There used to be a `settings_about`
 * Compose destination in between whose only content was one more row that did this, which made About
 * the only entry on the main page that cost two taps to reach its content.
 *
 * The report is built on a background thread because it reads package metadata for every installed
 * plugin and formats the device information; on the main thread that is a visible stall on the tap. The
 * activity is then started back on the main thread.
 *
 * Two things this has to get right, both of which were wrong before:
 *
 * - **The title is a resource.** `ReportInfo`'s third argument is displayed verbatim as the toolbar
 *   title by `ReportActivity`, so the literal `"About"` it used to be given ignored the app's language
 *   entirely. Resolving it here works because the caller's context is the settings Activity, whose base
 *   context is wrapped by `AppLocaleManager`; resolving it inside `ReportActivity` would not, since
 *   that lives in `termux-shared` and never applies the chosen locale.
 * - **The title is resolved on the calling thread**, before the worker starts, so it cannot depend on
 *   whatever locale the process happens to have by the time the thread runs.
 */
fun openAboutReport(context: Context) {
    val title = context.getString(R.string.about_preference_title)

    Thread {
        runCatching {
            val report = com.termux.shared.termux.TermuxUtils.getAppInfoMarkdownString(
                context,
                com.termux.shared.termux.TermuxUtils.AppInfoMode.TERMUX_AND_PLUGIN_PACKAGES,
            ) +
                "\n\n" + com.termux.shared.android.AndroidUtils.getDeviceInfoMarkdownString(context, true) +
                "\n\n" + com.termux.shared.termux.TermuxUtils.getImportantLinksMarkdownString(context)

            val action = com.termux.app.models.UserAction.ABOUT.name
            val info = com.termux.shared.models.ReportInfo(
                action,
                com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SETTINGS_ACTIVITY_NAME,
                title,
            )
            info.setReportString(report)

            Handler(Looper.getMainLooper()).post {
                com.termux.shared.activities.ReportActivity.startReportActivity(context, info)
            }
        }.onFailure {
            com.termux.shared.logger.Logger.logError(
                "AboutReport",
                "could not build the about report: ${it.message}",
            )
        }
    }.start()
}
