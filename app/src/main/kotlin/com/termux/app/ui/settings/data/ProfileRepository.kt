package com.termux.app.ui.settings.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Room entity for terminal profiles.
 * 
 * A profile contains a complete set of terminal settings that can be
 * switched as a unit. This enables use cases like:
 * - "Work" profile with SSH agent and dark theme
 * - "Dev" profile with Nerd font and custom PATH
 * - "Minimal" profile with no plugins for fast startup
 */
@Entity(tableName = "profiles")
@Serializable
data class ProfileEntity(
    @PrimaryKey 
    val id: String = UUID.randomUUID().toString(),
    
    val name: String,
    val description: String? = null,
    val isDefault: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    
    // Appearance
    val fontName: String = TermuxSettings.Defaults.FONT_NAME,
    val fontSize: Int = TermuxSettings.Defaults.FONT_SIZE,
    
    // Shell configuration
    val shell: String = com.termux.shared.termux.TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash",
    @ColumnInfo(name = "startup_commands")
    val startupCommandsJson: String = "[]",
    @ColumnInfo(name = "environment_variables")
    val environmentVariablesJson: String = "{}",
    
    // Behavior
    val bellEnabled: Boolean = TermuxSettings.Defaults.BELL_ENABLED,
    val vibrationEnabled: Boolean = TermuxSettings.Defaults.VIBRATION_ENABLED,
    val keepScreenOn: Boolean = TermuxSettings.Defaults.KEEP_SCREEN_ON,
    
    // Keyboard
    val extraKeysStyle: String = "default",
    val softKeyboardEnabled: Boolean = TermuxSettings.Defaults.SOFT_KEYBOARD_ENABLED,
    
    // Plugins
    @ColumnInfo(name = "enabled_plugins")
    val enabledPluginsJson: String = "[]"
) {
    /**
     * Convert to domain Profile model.
     */
    fun toProfile(): Profile = Profile(
        id = id,
        name = name,
        description = description,
        isDefault = isDefault,
        fontName = fontName,
        fontSize = fontSize,
        bellEnabled = bellEnabled,
        vibrationEnabled = vibrationEnabled,
        keepScreenOn = keepScreenOn,
        softKeyboardEnabled = softKeyboardEnabled
    )
    
    companion object {
        /**
         * Create entity from domain Profile.
         */
        fun fromProfile(profile: Profile): ProfileEntity = ProfileEntity(
            id = profile.id,
            name = profile.name,
            description = profile.description,
            isDefault = profile.isDefault,
            fontName = profile.fontName,
            fontSize = profile.fontSize,
            bellEnabled = profile.bellEnabled,
            vibrationEnabled = profile.vibrationEnabled,
            keepScreenOn = profile.keepScreenOn,
            softKeyboardEnabled = profile.softKeyboardEnabled
        )
    }
}

/**
 * DAO for profile database operations.
 */
@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles ORDER BY name ASC")
    fun getAllProfiles(): Flow<List<ProfileEntity>>

    /** The same list, once. A `Flow` never completes, so a suspend caller cannot await one. */
    @Query("SELECT * FROM profiles ORDER BY name ASC")
    suspend fun getAllProfilesOnce(): List<ProfileEntity>
    
    @Query("SELECT * FROM profiles WHERE id = :id")
    suspend fun getProfile(id: String): ProfileEntity?
    
    @Query("SELECT * FROM profiles WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefaultProfile(): ProfileEntity?
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: ProfileEntity)
    
    @Delete
    suspend fun deleteProfile(profile: ProfileEntity)
    
    @Query("UPDATE profiles SET isDefault = 0")
    suspend fun clearDefaultProfile()
    
    @Query("UPDATE profiles SET isDefault = 1 WHERE id = :id")
    suspend fun setDefaultProfile(id: String)
    
    @Query("SELECT COUNT(*) FROM profiles")
    suspend fun getProfileCount(): Int
}

/**
 * Room database for profiles.
 *
 * Version 2 renames `fontFamily` to `fontName` and drops `themeName`. The drop is deliberate rather than
 * migrated: the theme a v1 row stored named an entry in a catalogue that never reached the terminal, so
 * carrying it forward would carry forward a setting that does nothing. The font column is renamed because
 * the value is now a file this app installs, which the old name did not say. `fallbackToDestructiveMigration`
 * turns both changes into a schema rebuild, which is acceptable for a table that holds named settings
 * bundles and no history.
 */
@Database(
    entities = [ProfileEntity::class],
    version = 2,
    exportSchema = true
)
abstract class ProfileDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
}

/**
 * Repository for managing profiles.
 * 
 * Provides high-level operations for profile CRUD and activation.
 */
@Singleton
class ProfileRepository @Inject constructor(
    private val profileDao: ProfileDao,
) {
    private val json = Json { 
        ignoreUnknownKeys = true 
        encodeDefaults = true
    }
    
    /**
     * Get all profiles as a Flow.
     */
    fun getAllProfiles(): Flow<List<Profile>> {
        return profileDao.getAllProfiles().map { entities ->
            entities.map { it.toProfile() }
        }
    }
    
    /**
     * Get a single profile by ID.
     */
    suspend fun getProfile(id: String): Profile? {
        return profileDao.getProfile(id)?.toProfile()
    }
    
    /**
     * Get the default profile.
     */
    suspend fun getDefaultProfile(): Profile? {
        return profileDao.getDefaultProfile()?.toProfile()
    }
    
    /**
     * Create a new profile.
     * 
     * @param name Display name for the profile
     * @param description Optional description
     * @param copyFrom Optional profile to copy settings from
     * @return The created profile
     */
    suspend fun createProfile(
        name: String,
        description: String? = null,
        copyFrom: Profile? = null
    ): Profile {
        val profile = if (copyFrom != null) {
            copyFrom.copy(
                id = UUID.randomUUID().toString(),
                name = name,
                description = description,
                isDefault = false
            )
        } else {
            Profile(
                id = UUID.randomUUID().toString(),
                name = name,
                description = description
            )
        }
        
        profileDao.insertProfile(ProfileEntity.fromProfile(profile))
        return profile
    }
    
    /**
     * Update an existing profile.
     */
    suspend fun updateProfile(profile: Profile) {
        val entity = ProfileEntity.fromProfile(profile).copy(
            updatedAt = System.currentTimeMillis()
        )
        profileDao.insertProfile(entity)
    }
    
    /**
     * Delete a profile.
     */
    suspend fun deleteProfile(profile: Profile) {
        profileDao.deleteProfile(ProfileEntity.fromProfile(profile))
    }
    
    /**
     * Marks a profile as the default.
     *
     * Applying its settings is the caller's job — [SettingsViewModel.activateProfile] does it through the
     * same store the individual switches use. This method used to write a second DataStore directly, which
     * is why activating a profile changed the settings screen and nothing in the terminal.
     */
    suspend fun activateProfile(profileId: String) {
        getProfile(profileId) ?: return
        setDefaultProfile(profileId)
    }
    
    /**
     * Set a profile as the default.
     */
    suspend fun setDefaultProfile(profileId: String) {
        profileDao.clearDefaultProfile()
        profileDao.setDefaultProfile(profileId)
    }
    
    /**
     * Export a profile to JSON string.
     */
    suspend fun exportProfile(profile: Profile): String {
        val entity = profileDao.getProfile(profile.id) ?: ProfileEntity.fromProfile(profile)
        return json.encodeToString(entity)
    }
    
    /**
     * Import a profile from JSON string.
     */
    suspend fun importProfile(jsonString: String): Profile {
        val imported = json.decodeFromString<ProfileEntity>(jsonString)
        val newProfile = imported.copy(
            id = UUID.randomUUID().toString(),
            name = "${imported.name} (Imported)",
            isDefault = false,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        profileDao.insertProfile(newProfile)
        return newProfile.toProfile()
    }
    
    /**
     * Creates the starter profiles when none exist, and marks one as default.
     *
     * Two bugs are fixed here rather than preserved. It had no callers, so the profile list always opened
     * empty and the "active profile" card had nothing to show; and its fallback branch
     * (`profileDao.getAllProfiles().collect { }`) collected a Room `Flow`, which never completes — had
     * anything ever called this, it would have hung at that line forever. The default is now chosen by
     * query instead of by subscribing to a stream.
     */
    suspend fun ensureDefaultProfiles() {
        if (profileDao.getProfileCount() > 0) return

        createProfile("Default", "Default terminal settings")

        // One example beyond the empty default, so the list shows what a profile is for.
        val devProfile = Profile(
            id = UUID.randomUUID().toString(),
            name = "Developer",
            description = "Development environment with larger font",
            fontSize = 16,
        )
        profileDao.insertProfile(ProfileEntity.fromProfile(devProfile))

        // Exactly one row may be default. Prefer the one just created by name rather than "whatever the
        // list returns first", which depended on the ORDER BY.
        profileDao.getAllProfilesOnce()
            .firstOrNull { it.name == "Default" }
            ?.let { profileDao.setDefaultProfile(it.id) }
    }
}
