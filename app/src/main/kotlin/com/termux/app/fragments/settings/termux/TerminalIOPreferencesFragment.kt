package com.termux.app.fragments.settings.termux

import android.content.Context
import android.os.Bundle
import androidx.annotation.Keep
import androidx.preference.PreferenceDataStore
import androidx.preference.PreferenceFragmentCompat
import com.termux.R
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences

@Keep
class TerminalIOPreferencesFragment : PreferenceFragmentCompat() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = context ?: return

        preferenceManager.preferenceDataStore = TerminalIOPreferencesDataStore.getInstance(context)
        setPreferencesFromResource(R.xml.termux_terminal_io_preferences, rootKey)
    }
}

class TerminalIOPreferencesDataStore private constructor(context: Context) : PreferenceDataStore() {

    private val mContext: Context = context
    private val mPreferences: TermuxAppSharedPreferences? = TermuxAppSharedPreferences.build(context, true)

    companion object {
        @Volatile
        private var instance: TerminalIOPreferencesDataStore? = null

        @JvmStatic
        @Synchronized
        fun getInstance(context: Context): TerminalIOPreferencesDataStore {
            return instance ?: TerminalIOPreferencesDataStore(context).also { instance = it }
        }
    }

    override fun putBoolean(key: String?, value: Boolean) {
        if (mPreferences == null || key == null) return

        when (key) {
            // `soft_keyboard_enabled` is deliberately absent: its control moved to the settings screen's
            // Terminal category. Handling it here as well would leave two writers for one switch.
            "soft_keyboard_enabled_only_if_no_hardware" ->
                mPreferences.setSoftKeyboardEnabledOnlyIfNoHardware(value)
            else -> return
        }
        // Written into SharedPreferences, which nothing observes: without this the running terminal kept
        // the old value until the app was restarted.
        com.termux.app.fragments.settings.SettingsReload.notify(mContext)
    }

    override fun getBoolean(key: String?, defValue: Boolean): Boolean {
        if (mPreferences == null) return defValue

        return when (key) {
            "soft_keyboard_enabled" -> mPreferences.isSoftKeyboardEnabled()
            "soft_keyboard_enabled_only_if_no_hardware" ->
                mPreferences.isSoftKeyboardEnabledOnlyIfNoHardware()
            else -> defValue
        }
    }
}
