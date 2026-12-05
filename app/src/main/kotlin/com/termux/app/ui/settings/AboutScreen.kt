package com.termux.app.ui.settings

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.termux.R
import com.termux.app.ui.settings.components.SettingsClickableItem

/**
 * About, restored to the 606ffde behaviour: build the report and open `ReportActivity`.
 *
 * The rewrite had replaced this with two read-only rows showing a hard-coded `"1.0.0"` and the package
 * name, which told the user nothing they could act on and dropped the app/plugin/device information the
 * report carries.
 *
 * The report is built on a background thread because it reads package metadata for every installed
 * plugin and formats device information; on the main thread that is a visible stall on the tap. The
 * activity is then started back on the main thread.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onNavigateBack: () -> Unit) {
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.about_preference_title)) },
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
        Column(
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                SettingsClickableItem(
                    title = stringResource(R.string.about_preference_title),
                    description = stringResource(R.string.settings_category_about_description),
                    onClick = { openAboutReport(context) },
                    icon = Icons.Default.Info,
                )
            }
        }
    }
}

/** Builds the 606ffde About report off the main thread and opens it. */
private fun openAboutReport(context: android.content.Context) {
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
                "About",
            )
            info.setReportString(report)

            Handler(Looper.getMainLooper()).post {
                com.termux.shared.activities.ReportActivity.startReportActivity(context, info)
            }
        }.onFailure {
            com.termux.shared.logger.Logger.logError(
                "AboutScreen",
                "could not build the about report: ${it.message}",
            )
        }
    }.start()
}
