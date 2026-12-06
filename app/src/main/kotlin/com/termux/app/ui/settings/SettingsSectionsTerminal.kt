package com.termux.app.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.termux.R
import com.termux.app.ui.settings.components.*
import com.termux.app.ui.settings.data.*

/**
 * Terminal behaviour: the switches that change how the terminal itself responds.
 *
 * The bell and vibration rows are two switches over one property (`bell-character` is a single value), so
 * the two setters are sent together — writing either alone would clobber the other from a stale snapshot.
 *
 * "Extra keys text all caps" used to be the last row here, and it was removed rather than repaired. It
 * maps to `ExtraKeysView.setButtonTextAllCaps` → `MaterialButton.isAllCaps`, and the default layout's
 * labels are already written in upper case (`'ESC'`, `'HOME'`, `'CTRL'` … in
 * `TermuxPropertyConstants.DEFAULT_IVALUE_EXTRA_KEYS`), so `isAllCaps` has nothing left to change: the
 * switch stored a value that no keycap ever reflected. Only a hand-written lower-case `extra-keys`
 * layout in `termux.properties` is affected, and that user edits the property directly. The property
 * itself still works — this only drops a control that lied.
 */
@Composable
internal fun TerminalSection(
    settings: TermuxSettings,
    searchQuery: String,
    onSoftKeyboardChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onToolbarVisibleChange: (Boolean) -> Unit,
    onBellChange: (Boolean) -> Unit,
    onVibrationChange: (Boolean) -> Unit,
    onBackKeyBehaviorChange: (BackKeyBehavior) -> Unit,
    onVolumeKeysBehaviorChange: (VolumeKeysBehavior) -> Unit,
    onMarginsChanged: (Int, Int) -> Unit,
    onToolbarHeightChanged: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isVisible = searchQuery.isEmpty() ||
        listOf(
            stringResource(R.string.settings_category_terminal),
            stringResource(R.string.settings_soft_keyboard),
            stringResource(R.string.settings_keep_screen_on),
            stringResource(R.string.settings_show_toolbar),
            stringResource(R.string.settings_terminal_bell),
            stringResource(R.string.settings_vibration),
            "terminal", "behavior", "keyboard", "screen", "toolbar",
            "bell", "vibration", "back", "volume", "key", "margin", "height",
        ).any { it.contains(searchQuery, ignoreCase = true) }

    SettingsCategory(
        title = stringResource(R.string.settings_category_terminal),
        icon = Icons.Default.Terminal,
        modifier = modifier,
        isVisible = isVisible,
        // Flat like every other settings group: all these switches are one topic, so there is
        // nothing to gain from hiding half of them behind a chevron.
        expandable = false,
    ) {
        SettingsSwitchItem(
            title = stringResource(R.string.settings_show_toolbar),
            description = stringResource(R.string.settings_show_toolbar_description),
            checked = settings.toolbarVisible,
            onCheckedChange = onToolbarVisibleChange,
        )

        SettingsSwitchItem(
            title = stringResource(R.string.settings_soft_keyboard),
            description = stringResource(R.string.settings_soft_keyboard_description),
            checked = settings.softKeyboardEnabled,
            onCheckedChange = onSoftKeyboardChange,
        )

        SettingsSwitchItem(
            title = stringResource(R.string.settings_keep_screen_on),
            description = stringResource(R.string.settings_keep_screen_on_description),
            checked = settings.keepScreenOn,
            onCheckedChange = onKeepScreenOnChange,
        )

        SettingsDivider()

        SettingsSwitchItem(
            title = stringResource(R.string.settings_terminal_bell),
            description = stringResource(R.string.settings_terminal_bell_description),
            checked = settings.bellEnabled,
            onCheckedChange = onBellChange,
        )

        SettingsSwitchItem(
            title = stringResource(R.string.settings_vibration),
            description = stringResource(R.string.settings_vibration_description),
            checked = settings.vibrateOnBell,
            onCheckedChange = onVibrationChange,
        )

        SettingsDivider()

        SettingsChoiceItem(
            title = stringResource(R.string.settings_back_key_behavior),
            description = stringResource(R.string.settings_back_key_behavior_description),
            selectedValue = settings.backKeyBehavior,
            options = BackKeyBehavior.entries.toList(),
            onValueChange = onBackKeyBehaviorChange,
            optionLabel = {
                stringResource(
                    when (it) {
                        BackKeyBehavior.BACK -> R.string.settings_back_key_navigate
                        BackKeyBehavior.ESCAPE -> R.string.settings_back_key_escape
                    }
                )
            },
        )

        SettingsChoiceItem(
            title = stringResource(R.string.settings_volume_keys_behavior),
            description = stringResource(R.string.settings_volume_keys_behavior_description),
            selectedValue = settings.volumeKeysBehavior,
            options = VolumeKeysBehavior.entries.toList(),
            onValueChange = onVolumeKeysBehaviorChange,
            optionLabel = {
                stringResource(
                    when (it) {
                        VolumeKeysBehavior.VOLUME -> R.string.settings_volume_adjust
                        VolumeKeysBehavior.FONT_SIZE -> R.string.settings_volume_font_size
                    }
                )
            },
        )

        SettingsDivider()

        // The three layout settings that used to live only in the XML preference screen. They were one
        // step away from becoming unreachable when that screen lost its entry point, so they are here.
        //
        // Local state while the thumb is down, one write on release: a write broadcasts a reload, and a
        // reload per frame of a drag is the defect the font-size slider already had.
        var marginH by remember(settings.marginHorizontal) {
            mutableFloatStateOf(settings.marginHorizontal.toFloat())
        }
        var marginV by remember(settings.marginVertical) {
            mutableFloatStateOf(settings.marginVertical.toFloat())
        }
        var toolbarHeight by remember(settings.toolbarHeightScaleFactor) {
            mutableFloatStateOf(settings.toolbarHeightScaleFactor)
        }

        SettingsSliderItem(
            title = stringResource(R.string.settings_margin_horizontal),
            value = marginH,
            onValueChange = { marginH = it },
            onValueChangeFinished = { onMarginsChanged(marginH.toInt(), marginV.toInt()) },
            valueRange = 0f..40f,
            steps = 39,
            valueLabel = "${marginH.toInt()} dp",
        )

        SettingsSliderItem(
            title = stringResource(R.string.settings_margin_vertical),
            value = marginV,
            onValueChange = { marginV = it },
            onValueChangeFinished = { onMarginsChanged(marginH.toInt(), marginV.toInt()) },
            valueRange = 0f..40f,
            steps = 39,
            valueLabel = "${marginV.toInt()} dp",
        )

        SettingsSliderItem(
            title = stringResource(R.string.settings_toolbar_height),
            value = toolbarHeight,
            onValueChange = { toolbarHeight = it },
            onValueChangeFinished = { onToolbarHeightChanged(toolbarHeight) },
            valueRange = 0.5f..2.0f,
            steps = 14,
            valueLabel = "${"%.1f".format(toolbarHeight)}x",
        )
    }
}
