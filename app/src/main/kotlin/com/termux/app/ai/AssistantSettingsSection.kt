package com.termux.app.ai

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.termux.R
import com.termux.app.ui.settings.OptionalSettingsSection
import com.termux.app.ui.settings.components.SettingsCategory
import com.termux.app.ui.settings.components.SettingsChoiceItem
import com.termux.app.ui.settings.components.SettingsDivider
import com.termux.app.ui.settings.components.SettingsEditTextItem
import com.termux.app.ui.settings.components.SettingsSwitchItem

/**
 * The assistant's category on the settings screen.
 *
 * Lives in the `ai` package, not in the settings UI, and is reached from there by class name only. The
 * layering rule is that deleting this package leaves a working app; putting these nine rows in the
 * settings screen's own source would have broken that, and it did — CI rejected it on the first attempt
 * before running a single test.
 *
 * The configuration itself is [AiConfig], which is encrypted. It is not routed through
 * `TerminalSettingsStore` because none of it is terminal state: the assistant reads the terminal through
 * `TerminalControl`, and nothing here touches the terminal at all.
 *
 * Constructed reflectively, so it must keep a public no-argument constructor.
 */
class AssistantSettingsSection : OptionalSettingsSection {

    @Composable
    override fun Content(searchQuery: String) {
        val context = androidx.compose.ui.platform.LocalContext.current
        val config = remember(context) { AiConfig.get(context) }

        // A snapshot per recomposition would read through SharedPreferences on every field access; this
        // holds one copy and re-reads it after each write, which is what makes a row follow its own switch.
        var snapshot by remember { mutableStateOf(config.snapshot()) }

        // No ViewModel: this section is stateless apart from the snapshot, and the settings ViewModel is
        // deliberately not aware of the assistant.
        fun write(block: (AiConfig) -> Unit) {
            runCatching { block(config) }
                .onFailure {
                    com.termux.shared.logger.Logger.logError(
                        "AssistantSettingsSection",
                        "assistant write failed: ${it.message}",
                    )
                }
            snapshot = config.snapshot()
        }

        val isVisible = searchQuery.isEmpty() ||
            listOf(
                stringResource(R.string.assistant_preferences_title),
                stringResource(R.string.assistant_enabled_title),
                "assistant", "ai", "endpoint", "api", "model", "reasoning",
            ).any { it.contains(searchQuery, ignoreCase = true) }

        SettingsCategory(
            title = stringResource(R.string.assistant_preferences_title),
            icon = Icons.Default.SmartToy,
            isVisible = isVisible,
            // Every other settings group is flat; this one was the single category still folded
            // behind a chevron, which is the inconsistency it looked like.
            expandable = false,
        ) {
            val current = snapshot

            SettingsSwitchItem(
                title = stringResource(R.string.assistant_enabled_title),
                description = stringResource(R.string.assistant_enabled_summary),
                checked = current.enabled,
                onCheckedChange = { enabled -> write { it.enabled = enabled } },
            )

            if (current.enabled && !config.isUsable()) {
                // Enabling without an endpoint does nothing except put an entry in the menu that cannot
                // open. Saying so here is the only place the user will look.
                Text(
                    stringResource(R.string.assistant_enable_needs_config),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            SettingsDivider()

            // A radio list, not a "tap to rotate through the presets" row.
            //
            // Two defects were fixed here. The rotate version wrote nothing when the next preset was
            // `Custom`, whose endpoint is empty — the row looked dead. And the selection could not even
            // be *shown* correctly: it was inferred from the endpoint, so choosing a preset with an
            // empty endpoint left the dialog reopening on the previous one. The chosen id is stored now
            // (see `AiConfig.presetId`), which is the only way an empty-endpoint preset can be recorded.
            SettingsChoiceItem(
                title = stringResource(R.string.assistant_preset_title),
                description = stringResource(R.string.assistant_preset_summary),
                selectedValue = current.presetId.ifEmpty { current.presetLabel() },
                options = AiConfig.PRESETS.map { it.id },
                dialogTitle = stringResource(R.string.assistant_preset_title),
                optionLabel = { id ->
                    AiConfig.PRESETS.firstOrNull { it.id == id }?.label ?: id
                },
                onValueChange = { id ->
                    write { cfg ->
                        AiConfig.PRESETS.firstOrNull { it.id == id }?.let { preset ->
                            cfg.applyPreset(preset)
                        }
                    }
                },
            )

            SettingsEditTextItem(
                title = stringResource(R.string.assistant_api_url_title),
                value = current.apiUrl,
                onValueChange = { value -> write { it.apiUrl = value } },
                description = if (current.apiUrl.isBlank()) {
                    stringResource(R.string.assistant_api_url_empty)
                } else {
                    null
                },
                // The format hint belongs under the field it describes. It used to sit after the model
                // row, so the model's row carried the API address's explanation.
                hint = stringResource(R.string.assistant_api_url_hint),
            )

            SettingsEditTextItem(
                title = stringResource(R.string.assistant_api_key_title),
                value = current.apiKey,
                onValueChange = { value -> write { it.apiKey = value } },
                description = if (current.apiKey.isBlank()) {
                    stringResource(R.string.assistant_api_key_empty)
                } else {
                    null
                },
                valueShown = if (current.apiKey.isBlank()) "" else maskKey(current.apiKey),
                secure = true,
            )

            SettingsEditTextItem(
                title = stringResource(R.string.assistant_model_title),
                value = current.model,
                onValueChange = { value -> write { it.model = value } },
                description = if (current.model.isBlank()) {
                    stringResource(R.string.assistant_model_empty)
                } else {
                    null
                },
            )

            SettingsDivider()

            SettingsSwitchItem(
                title = stringResource(R.string.assistant_confirm_title),
                description = stringResource(R.string.assistant_confirm_summary),
                checked = current.confirmCommands,
                onCheckedChange = { enabled -> write { it.confirmCommands = enabled } },
            )

            SettingsSwitchItem(
                title = stringResource(R.string.assistant_confirm_edits_title),
                description = stringResource(R.string.assistant_confirm_edits_summary),
                checked = current.confirmFileEdits,
                onCheckedChange = { enabled -> write { it.confirmFileEdits = enabled } },
            )

            SettingsSwitchItem(
                title = stringResource(R.string.assistant_reasoning_title),
                description = stringResource(R.string.assistant_reasoning_summary),
                checked = current.reasoning,
                onCheckedChange = { enabled -> write { it.reasoning = enabled } },
            )

            SettingsEditTextItem(
                title = stringResource(R.string.assistant_reasoning_effort_title),
                value = current.reasoningEffort,
                onValueChange = { value -> write { it.reasoningEffort = value } },
                description = if (current.reasoningEffort.isBlank()) {
                    stringResource(R.string.assistant_reasoning_effort_unset)
                } else {
                    null
                },
                hint = stringResource(R.string.assistant_reasoning_effort_summary_hint),
            )
        }
    }
}

/** Shows only the first and last few characters of a key, as the 606ffde preference screen did. */
private fun maskKey(key: String): String = when {
    key.isBlank() -> ""
    key.length <= 8 -> "••••••••"
    else -> key.take(4) + "…" + key.takeLast(4)
}

/**
 * The preset the stored endpoint belongs to.
 *
 * Matched by prefix rather than equality because a stored endpoint may carry a path beyond the preset's
 * base, and by the same rule the assistant itself resolves one.
 */
private fun AiConfig.Snapshot.presetLabel(): String =
    AiConfig.PRESETS
        .firstOrNull { it.apiUrl.isNotEmpty() && apiUrl.startsWith(it.apiUrl) }
        ?.label
        ?: AiConfig.PRESETS.last().label
