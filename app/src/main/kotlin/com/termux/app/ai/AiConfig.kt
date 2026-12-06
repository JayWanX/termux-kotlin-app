package com.termux.app.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.termux.shared.logger.Logger

/**
 * Persistent settings for the optional assistant.
 *
 * Everything lives in [EncryptedSharedPreferences] because the API key is a credential: storing it in
 * plain preferences would expose it to any app with root or a backup.
 *
 * The assistant is off unless the user explicitly enables it and supplies an endpoint.
 */
class AiConfig private constructor(private val context: Context) {

    companion object {
        private const val LOG_TAG = "AiConfig"
        private const val PREFS_NAME = "termux_assistant_secure"

        private const val KEY_ENABLED = "enabled"
        private const val KEY_API_URL = "api_url"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_MODEL = "model"
        private const val KEY_CONFIRM_COMMANDS = "confirm_commands"
        private const val KEY_CONFIRM_FILE_EDITS = "confirm_file_edits"
        private const val KEY_REASONING = "reasoning"
        private const val KEY_REASONING_EFFORT = "reasoning_effort"
        private const val KEY_PRESET_ID = "preset_id"

        /** Presets. All of them speak the OpenAI chat-completions protocol. */
        val PRESETS: List<Preset> = listOf(
            Preset("deepseek", "DeepSeek", "https://api.deepseek.com/chat/completions", "deepseek-chat"),
            Preset("custom", "Custom", "", ""),
        )

        @Volatile
        private var instance: AiConfig? = null

        fun get(context: Context): AiConfig =
            instance ?: synchronized(this) {
                instance ?: AiConfig(context.applicationContext).also { instance = it }
            }
    }

    private val prefs: SharedPreferences = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    } catch (e: Exception) {
        // Encrypted storage can fail on unusual devices; degrade to plain preferences so the assistant
        // is still usable, but log loudly because the key is then less protected.
        Logger.logError(LOG_TAG, "Encrypted preferences unavailable, falling back to plain: ${e.message}")
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    } catch (e: Error) {
        // Tink can fail to initialise with an Error rather than an Exception (missing provider, keystore
        // unavailable). Letting that escape would crash whichever screen touched the assistant settings.
        Logger.logError(LOG_TAG, "Encrypted preferences failed to load: ${e.message}")
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    /** Whether the user has switched the assistant on. */
    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    var apiUrl: String
        get() = prefs.getString(KEY_API_URL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_API_URL, value.trim()).apply()

    var apiKey: String
        get() = prefs.getString(KEY_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_API_KEY, value.trim()).apply()

    var model: String
        get() = prefs.getString(KEY_MODEL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_MODEL, value.trim()).apply()

    /** Whether running shell commands requires an explicit confirmation each time. */
    var confirmCommands: Boolean
        get() = prefs.getBoolean(KEY_CONFIRM_COMMANDS, true)
        set(value) = prefs.edit().putBoolean(KEY_CONFIRM_COMMANDS, value).apply()

    /**
     * Whether editing files requires an explicit confirmation each time.
     *
     * Kept separate from [confirmCommands]: commands are opaque and can do anything, while file edits
     * are reversed by the backup store, so a user may reasonably want approval for one but not the
     * other.
     */
    var confirmFileEdits: Boolean
        get() = prefs.getBoolean(KEY_CONFIRM_FILE_EDITS, true)
        set(value) = prefs.edit().putBoolean(KEY_CONFIRM_FILE_EDITS, value).apply()

    /**
     * The preset the user last chose, by id.
     *
     * Stored rather than inferred from [apiUrl]. Inferring was the reason the row could not be changed:
     * the `Custom` preset carries an empty URL, so choosing it wrote nothing, the endpoint stayed on
     * DeepSeek's, and the next read matched DeepSeek again — the dialog closed with the old choice still
     * selected, which reads as "tapping Custom does nothing".
     *
     * Empty means "never chosen", in which case the stored endpoint is matched against the presets as a
     * fallback, so a configuration written before this field existed still shows the right name.
     */
    var presetId: String
        get() = prefs.getString(KEY_PRESET_ID, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_PRESET_ID, value).apply()

    /**
     * Whether the model may think before answering, and whether its thinking is kept at all.
     *
     * Off by default. A reasoning model spends its first seconds producing text that is not the answer,
     * and a side panel is the wrong place to read several hundred words of it. It also has a concrete
     * cost: the panel re-lays-out on every delta, so a long reasoning stream visibly jitters the bubble
     * it is being written into.
     *
     * When switched on, the thinking is kept and shown — as one line that opens a detail dialog — rather
     * than rendered as message text. See [TurnBlock.Reasoning].
     */
    var reasoning: Boolean
        get() = prefs.getBoolean(KEY_REASONING, false)
        set(value) = prefs.edit().putBoolean(KEY_REASONING, value).apply()

    /**
     * The thinking effort to request, sent verbatim as the request body's `reasoning_effort`.
     *
     * Empty by default, and **empty means the field is not sent at all** rather than sent as null: providers
     * that do not implement it reject or ignore an explicit null, while an absent field is simply the
     * default behaviour every OpenAI-compatible endpoint already has.
     *
     * A free-text value rather than an enum. The accepted vocabulary differs per provider and changes
     * between model generations; pinning it to `low`/`medium`/`high` here would go stale and would refuse
     * values the server accepts.
     */
    var reasoningEffort: String
        get() = prefs.getString(KEY_REASONING_EFFORT, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_REASONING_EFFORT, value.trim()).apply()

    /** True when the assistant both is enabled and has enough configuration to run. */
    fun isUsable(): Boolean = enabled && apiUrl.isNotBlank() && model.isNotBlank()

    /**
     * A provider preset.
     *
     * @property id stable identifier used for persistence.
     * @property label user-visible name.
     * @property apiUrl default chat-completions endpoint.
     * @property model default model name.
     */
    data class Preset(
        val id: String,
        val label: String,
        val apiUrl: String,
        val model: String,
    )

    /**
     * Applies a preset's defaults, keeping the stored API key.
     *
     * The chosen id is recorded first. A preset with an empty endpoint (`Custom`) has nothing to write
     * to [apiUrl], and without the id that choice would leave no trace at all.
     */
    fun applyPreset(preset: Preset) {
        presetId = preset.id
        if (preset.apiUrl.isNotBlank()) {
            apiUrl = preset.apiUrl
        }
        if (preset.model.isNotBlank()) {
            model = preset.model
        }
    }

    /**
     * The preset the user chose, or — when none was ever recorded — the one the endpoint matches.
     *
     * The fallback exists for a configuration written before [presetId] did; guessing from the endpoint
     * is a reasonable second best, but it must not be the primary answer, because a preset may have an
     * empty endpoint by design.
     */
    fun currentPreset(): Preset {
        val chosen = presetId
        if (chosen.isNotEmpty()) {
            PRESETS.firstOrNull { it.id == chosen }?.let { return it }
        }
        return PRESETS.firstOrNull {
            it.apiUrl.isNotBlank() && it.apiUrl == apiUrl
        } ?: PRESETS.last()
    }

    /**
     * A point-in-time copy of every field, for a UI that needs to observe changes.
     *
     * This class reads straight through to `SharedPreferences` on each property access, so handing the
     * object itself to a composable would give it something that never notifies: the row would keep showing
     * the value from the frame it first composed. A snapshot can be compared and re-emitted.
     */
    data class Snapshot(
        val enabled: Boolean,
        val apiUrl: String,
        val apiKey: String,
        val model: String,
        val confirmCommands: Boolean,
        val confirmFileEdits: Boolean,
        val reasoning: Boolean,
        val reasoningEffort: String,
        /** The chosen preset's id; see [AiConfig.presetId]. */
        val presetId: String = "",
    )

    fun snapshot(): Snapshot = Snapshot(
        enabled = enabled,
        apiUrl = apiUrl,
        apiKey = apiKey,
        model = model,
        confirmCommands = confirmCommands,
        confirmFileEdits = confirmFileEdits,
        reasoning = reasoning,
        reasoningEffort = reasoningEffort,
        presetId = presetId,
    )
}
