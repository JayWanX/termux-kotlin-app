package com.termux.app.ai

import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import com.termux.R

/**
 * Settings for the optional assistant.
 *
 * Kept as a plain preference screen rather than a bespoke UI: it is a small amount of configuration and
 * a preference screen is the least surprising place for a user to find it.
 *
 * The assistant stays disabled by default. Enabling it is an explicit act that also implies consent to
 * send terminal contents to the configured endpoint.
 */
class AssistantPreferencesFragment : PreferenceFragmentCompat() {

    private lateinit var config: AiConfig

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        config = AiConfig.get(requireContext())
        preferenceManager.sharedPreferencesName = null
        setPreferencesFromResource(R.xml.assistant_preferences, rootKey)

        bindEnabledSwitch()
        bindPreset()
        bindApiUrl()
        bindApiKey()
        bindModel()
        bindConfirmCommands()
    }

    private fun bindEnabledSwitch() {
        findPreference<SwitchPreferenceCompat>("assistant_enabled")?.apply {
            isChecked = config.enabled
            setOnPreferenceChangeListener { _, value ->
                config.enabled = value as Boolean
                if (config.enabled && !config.isUsable()) {
                    Toast.makeText(
                        requireContext(),
                        R.string.assistant_enable_needs_config,
                        Toast.LENGTH_LONG,
                    ).show()
                }
                true
            }
        }
    }

    private fun bindPreset() {
        findPreference<ListPreference>("assistant_preset")?.apply {
            entries = AiConfig.PRESETS.map { it.label }.toTypedArray()
            entryValues = AiConfig.PRESETS.map { it.id }.toTypedArray()
            value = config.currentPreset().id
            setOnPreferenceChangeListener { _, value ->
                val preset = AiConfig.PRESETS.firstOrNull { it.id == value }
                if (preset != null) {
                    config.applyPreset(preset)
                    // Reflect the preset's endpoint and model in the summary fields.
                    findPreference<EditTextPreference>("assistant_api_url")?.let {
                        it.text = config.apiUrl
                        it.summary = apiUrlSummary(config.apiUrl)
                    }
                    findPreference<EditTextPreference>("assistant_model")?.let {
                        it.text = config.model
                        it.summary = config.model
                    }
                }
                true
            }
        }
    }

    private fun bindApiUrl() {
        findPreference<EditTextPreference>("assistant_api_url")?.apply {
            text = config.apiUrl
            summary = apiUrlSummary(config.apiUrl)
            setOnPreferenceChangeListener { _, value ->
                config.apiUrl = value as String
                summary = apiUrlSummary(config.apiUrl)
                true
            }
        }
    }

    /**
     * Shows the endpoint as the user entered it.
     *
     * The resolved route used to be echoed underneath (`…/v1` → `…/v1/chat/completions`). It was added
     * to make a mis-formed endpoint diagnosable, but it is a second line of URL on a settings row,
     * which reads as clutter and tells the user nothing they can act on — the client appends the route
     * itself, so both spellings work. The failure path now reports the endpoint that was actually
     * called when a request fails, which is where that information is useful.
     */
    private fun apiUrlSummary(raw: String): String =
        raw.trim().ifBlank { getString(R.string.assistant_api_url_empty) }

    private fun bindApiKey() {
        findPreference<EditTextPreference>("assistant_api_key")?.apply {
            text = config.apiKey
            summary = maskKey(config.apiKey)
            setOnPreferenceChangeListener { _, value ->
                config.apiKey = value as String
                summary = maskKey(config.apiKey)
                true
            }
        }
    }

    private fun bindModel() {
        findPreference<EditTextPreference>("assistant_model")?.apply {
            text = config.model
            summary = config.model.ifBlank { getString(R.string.assistant_model_empty) }
            setOnPreferenceChangeListener { _, value ->
                config.model = value as String
                summary = config.model.ifBlank { getString(R.string.assistant_model_empty) }
                true
            }
        }
    }

    private fun bindConfirmCommands() {
        findPreference<SwitchPreferenceCompat>("assistant_confirm_commands")?.apply {
            isChecked = config.confirmCommands
            setOnPreferenceChangeListener { _, value ->
                config.confirmCommands = value as Boolean
                true
            }
        }
        findPreference<SwitchPreferenceCompat>("assistant_confirm_file_edits")?.apply {
            isChecked = config.confirmFileEdits
            setOnPreferenceChangeListener { _, value ->
                config.confirmFileEdits = value as Boolean
                true
            }
        }
        findPreference<SwitchPreferenceCompat>("assistant_reasoning")?.apply {
            isChecked = config.reasoning
            setOnPreferenceChangeListener { _, value ->
                config.reasoning = value as Boolean
                true
            }
        }
        findPreference<EditTextPreference>("assistant_reasoning_effort")?.apply {
            text = config.reasoningEffort
            summary = reasoningEffortSummary(config.reasoningEffort)
            setOnPreferenceChangeListener { _, value ->
                config.reasoningEffort = value as String
                summary = reasoningEffortSummary(config.reasoningEffort)
                true
            }
        }
        findPreference<SwitchPreferenceCompat>("assistant_stream_markdown")?.apply {
            isChecked = config.streamMarkdown
            setOnPreferenceChangeListener { _, value ->
                config.streamMarkdown = value as Boolean
                true
            }
        }
    }

    /**
     * Shows the effort value, or its placeholder when unset.
     *
     * The unset case is stated in words rather than left blank: an empty row reads as "not configured
     * correctly", while "use the model's default" is the actual behaviour and a legitimate choice.
     */
    private fun reasoningEffortSummary(value: String): String =
        value.trim().ifBlank { getString(R.string.assistant_reasoning_effort_unset) }

    /** Shows only the first and last few characters of a key. */
    private fun maskKey(key: String): String = when {
        key.isBlank() -> getString(R.string.assistant_api_key_empty)
        key.length <= 8 -> "••••••••"
        else -> key.take(4) + "…" + key.takeLast(4)
    }

    companion object {
        /** Convenience helper for prompting for a single value, used by other screens if needed. */
        fun promptForValue(
            fragment: PreferenceFragmentCompat,
            title: String,
            initial: String,
            onValue: (String) -> Unit,
        ) {
            val context = fragment.requireContext()
            val input = EditText(context).apply {
                setText(initial)
                inputType = InputType.TYPE_CLASS_TEXT
            }
            val container = LinearLayout(context).apply {
                setPadding(48, 16, 48, 0)
                addView(input)
            }
            AlertDialog.Builder(context)
                .setTitle(title)
                .setView(container)
                .setPositiveButton(android.R.string.ok) { _, _ -> onValue(input.text.toString()) }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }
}
