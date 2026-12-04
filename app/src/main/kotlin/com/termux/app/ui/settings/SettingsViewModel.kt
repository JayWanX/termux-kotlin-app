package com.termux.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.termux.app.ui.settings.data.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for the settings screen.
 *
 * Every setter here writes through [TerminalSettingsStore], which is the single place settings live and the
 * single place that knows where the terminal reads them from. That indirection is the point: the screen used
 * to write a DataStore the terminal never consulted, so most switches did nothing.
 *
 * The palette and font catalogues are exposed from here rather than read inside the composables. Both go to
 * disk — a directory listing, plus a JSON parse per user palette — and the settings flow re-emits on every
 * write, so reading them in composition would do that work once per keystroke of a slider drag.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsStore: TerminalSettingsStore,
    private val profileRepository: ProfileRepository,
    private val stylingManager: com.termux.app.styling.StylingManager,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
) : ViewModel() {

    private companion object {
        const val LOG_TAG = "SettingsViewModel"
    }

    // ========== Settings State ==========

    /** Current settings, emitting on every change. The store primes the palette name itself. */
    val settings: StateFlow<TermuxSettings?> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * The palettes and fonts that actually exist, resolved once.
     *
     * `Eagerly` so the collections are ready before the first frame that needs them, and as `StateFlow`s so
     * recomposition reads a value rather than triggering a disk read.
     */
    val schemes: StateFlow<List<com.termux.app.styling.ColorScheme>> =
        MutableStateFlow(stylingManager.getAvailableSchemes())

    val fonts: StateFlow<List<com.termux.app.styling.TerminalFonts.Entry>> =
        MutableStateFlow(stylingManager.getAvailableFonts())

    /** The face [name] renders with, for a preview. Cheap after the first call: the typeface is cached. */
    fun typefaceOf(name: String): android.graphics.Typeface? =
        runCatching { stylingManager.typefaceOf(name) }.getOrNull()

    /**
     * The assistant's configuration.
     *
     * A flow of a snapshot rather than of the live [com.termux.app.ai.AiConfig] object: that object reads
     * straight through to `SharedPreferences` on every property access, so emitting it would give the UI
     * something that never notifies. The snapshot is re-emitted after each write here.
     */
    private val _aiConfig = MutableStateFlow(readAiConfig())
    val aiConfig: StateFlow<com.termux.app.ai.AiConfig.Snapshot?> = _aiConfig.asStateFlow()

    // ========== Profile State ==========

    val profiles: StateFlow<List<Profile>> = profileRepository.getAllProfiles()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * Currently active profile.
     *
     * There is no "active profile id" stored anywhere any more: the profile list records which one is
     * default, and an activated profile *is* the saved settings. Keeping an id as well meant a second
     * source of truth that could disagree with the settings themselves.
     */
    val activeProfile: StateFlow<Profile?> = profiles
        .map { list -> list.firstOrNull { it.isDefault } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // ========== Search State ==========

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isSearchActive = MutableStateFlow(false)
    val isSearchActive: StateFlow<Boolean> = _isSearchActive.asStateFlow()

    // ========== UI State ==========

    private val _uiState = MutableStateFlow<SettingsUiState>(SettingsUiState.Loading)
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settings.collect { s ->
                _uiState.value = if (s != null) {
                    SettingsUiState.Ready(s)
                } else {
                    SettingsUiState.Loading
                }
            }
        }

        // The list used to open empty on every fresh install because nothing ever created the starter
        // profiles; the method that would have done it had no callers.
        viewModelScope.launch { runCatching { profileRepository.ensureDefaultProfiles() } }
    }

    // ========== Search Actions ==========

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSearchActive(active: Boolean) {
        _isSearchActive.value = active
        if (!active) {
            _searchQuery.value = ""
        }
    }

    // ========== Appearance Actions ==========

    fun updateFontSize(size: Int) = launchWrite { settingsStore.setFontSize(size) }

    fun updateFont(name: String) = launchWrite { settingsStore.setFont(name) }

    /**
     * Applies a palette through the store, which writes `colors.properties` and remembers the name.
     *
     * The screen derives its own colours from [settings], so the page repaints from this write rather than
     * needing to be rebuilt for it. A light/dark *family* change additionally rebuilds the window, because
     * the activity theme and the band behind the translucent status bar are decided before `onCreate`.
     */
    fun updateColorScheme(scheme: com.termux.app.styling.ColorScheme) = launchWrite {
        settingsStore.setColorScheme(scheme.name, scheme.toColorsProperties())
    }

    fun updateCursorBlink(enabled: Boolean) = launchWrite { settingsStore.setCursorBlink(enabled) }

    fun updateCursorStyle(style: CursorStyle) = launchWrite { settingsStore.setCursorStyle(style) }

    // ========== Assistant Actions ==========

    /**
     * Assistant writes go to [com.termux.app.ai.AiConfig], not the terminal store: none of it is terminal
     * state, and the file it lives in is encrypted. Each setter re-reads the snapshot so the rows follow
     * the write without the screen having to know how storage works.
     */
    private fun writeAiConfig(block: (com.termux.app.ai.AiConfig) -> Unit) {
        val context = appContext ?: return
        runCatching { block(com.termux.app.ai.AiConfig.get(context)) }
            .onFailure {
                com.termux.shared.logger.Logger.logError(LOG_TAG, "assistant write failed: ${it.message}")
            }
        _aiConfig.value = readAiConfig()
    }

    fun updateAssistantEnabled(enabled: Boolean) = writeAiConfig { it.enabled = enabled }

    fun updateAssistantConfirmCommands(enabled: Boolean) = writeAiConfig { it.confirmCommands = enabled }

    fun updateAssistantConfirmFileEdits(enabled: Boolean) =
        writeAiConfig { it.confirmFileEdits = enabled }

    fun updateAssistantReasoning(enabled: Boolean) = writeAiConfig { it.reasoning = enabled }

    /** Cycles through the presets, filling in the endpoint and model each represents. */
    fun cycleAssistantPreset() = writeAiConfig { config ->
        val presets = com.termux.app.ai.AiConfig.PRESETS
        val index = presets.indexOfFirst { it.apiUrl.isNotEmpty() && config.apiUrl.startsWith(it.apiUrl) }
        val next = presets[(index + 1).mod(presets.size)]
        if (next.apiUrl.isNotEmpty()) {
            config.apiUrl = next.apiUrl
            config.model = next.model
        }
    }

    private fun readAiConfig(): com.termux.app.ai.AiConfig.Snapshot? {
        val context = appContext ?: return null
        return runCatching { com.termux.app.ai.AiConfig.get(context).snapshot() }
            .onFailure {
                com.termux.shared.logger.Logger.logError(LOG_TAG, "could not read assistant config: ${it.message}")
            }
            .getOrNull()
    }

    // ========== Behavior Actions ==========

    fun updateSoftKeyboard(enabled: Boolean) = launchWrite {
        settingsStore.setSoftKeyboardEnabled(enabled)
    }

    fun updateKeepScreenOn(enabled: Boolean) = launchWrite { settingsStore.setKeepScreenOn(enabled) }

    fun updateToolbarVisible(visible: Boolean) = launchWrite {
        settingsStore.setToolbarVisible(visible)
    }

    /**
     * Bell and vibration are two switches over one terminal property, so both are sent together.
     *
     * Writing either alone would clobber the other: `bell-character` is a single value, and deriving the
     * missing half from a stale snapshot is how the two would drift apart.
     */
    fun updateBell(enabled: Boolean) {
        val current = _uiState.value as? SettingsUiState.Ready ?: return
        launchWrite { settingsStore.setBell(enabled, current.settings.vibrateOnBell) }
    }

    fun updateVibration(enabled: Boolean) {
        val current = _uiState.value as? SettingsUiState.Ready ?: return
        launchWrite { settingsStore.setBell(current.settings.bellEnabled, enabled) }
    }

    // ========== Terminal Actions ==========

    fun updateBackKeyBehavior(behavior: BackKeyBehavior) = launchWrite {
        settingsStore.setBackKeyBehavior(behavior)
    }

    fun updateVolumeKeysBehavior(behavior: VolumeKeysBehavior) = launchWrite {
        settingsStore.setVolumeKeysBehavior(behavior)
    }

    fun updateTerminalMargins(horizontal: Int, vertical: Int) = launchWrite {
        settingsStore.setMargins(horizontal, vertical)
    }

    // ========== Profile Actions ==========

    fun activateProfile(profileId: String) {
        viewModelScope.launch {
            val profile = profileRepository.getProfile(profileId) ?: return@launch
            // Applying a profile means writing every setting it holds, through the same store the
            // individual switches use. It used to write a DataStore a second time, which is why an
            // activated profile changed the settings screen and nothing else.
            settingsStore.setFont(profile.fontName)
            settingsStore.setFontSize(profile.fontSize)
            settingsStore.setSoftKeyboardEnabled(profile.softKeyboardEnabled)
            settingsStore.setKeepScreenOn(profile.keepScreenOn)
            settingsStore.setBell(profile.bellEnabled, profile.vibrationEnabled)
            profileRepository.setDefaultProfile(profileId)
        }
    }

    fun createProfile(name: String, description: String? = null, copyFromId: String? = null) {
        viewModelScope.launch {
            val copyFrom = copyFromId?.let { profileRepository.getProfile(it) }
            profileRepository.createProfile(name, description, copyFrom)
        }
    }

    fun updateProfile(profile: Profile) {
        viewModelScope.launch { profileRepository.updateProfile(profile) }
    }

    fun deleteProfile(profileId: String) {
        viewModelScope.launch {
            profileRepository.getProfile(profileId)?.let { profileRepository.deleteProfile(it) }
        }
    }

    fun setDefaultProfile(profileId: String) {
        viewModelScope.launch { profileRepository.setDefaultProfile(profileId) }
    }

    fun exportProfile(profileId: String): Flow<String> = flow {
        val profile = profileRepository.getProfile(profileId)
        if (profile != null) emit(profileRepository.exportProfile(profile))
    }

    fun importProfile(json: String) {
        viewModelScope.launch {
            runCatching { profileRepository.importProfile(json) }
        }
    }

    // ========== Reset Actions ==========

    /** Restores the terminal's own defaults, through the same store every other write uses. */
    fun resetToDefaults() {
        viewModelScope.launch {
            settingsStore.setFontSize(TermuxSettings.Defaults.FONT_SIZE)
            settingsStore.setSoftKeyboardEnabled(TermuxSettings.Defaults.SOFT_KEYBOARD_ENABLED)
            settingsStore.setKeepScreenOn(TermuxSettings.Defaults.KEEP_SCREEN_ON)
            settingsStore.setToolbarVisible(TermuxSettings.Defaults.TOOLBAR_VISIBLE)
            settingsStore.setCursorBlink(TermuxSettings.Defaults.CURSOR_BLINK)
            settingsStore.setCursorStyle(CursorStyle.BLOCK)
            settingsStore.setBell(
                TermuxSettings.Defaults.BELL_ENABLED,
                TermuxSettings.Defaults.VIBRATE_ON_BELL,
            )
            settingsStore.setBackKeyBehavior(BackKeyBehavior.BACK)
            settingsStore.setVolumeKeysBehavior(VolumeKeysBehavior.VOLUME)
            settingsStore.setMargins(TermuxSettings.Defaults.MARGIN, TermuxSettings.Defaults.MARGIN)
            settingsStore.setFont(TermuxSettings.Defaults.FONT_NAME)
        }
    }

    private fun launchWrite(block: suspend () -> Unit) {
        viewModelScope.launch { runCatching { block() } }
    }
}

/** UI state for the settings screen. */
sealed class SettingsUiState {
    data object Loading : SettingsUiState()
    data class Ready(val settings: TermuxSettings) : SettingsUiState()
    data class Error(val message: String) : SettingsUiState()
}
