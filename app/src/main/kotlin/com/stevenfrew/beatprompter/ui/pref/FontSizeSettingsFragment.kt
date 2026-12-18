package com.stevenfrew.beatprompter.ui.pref

import androidx.preference.Preference
import com.stevenfrew.beatprompter.R

class FontSizeSettingsFragment : BaseSettingsFragment(R.xml.fontsizepreferences) {
	override fun onDisplayPreferenceDialog(preference: Preference) =
		if (preference is FontSizePreference)
			showPreferenceDialog(FontSizePreferenceDialog.newInstance(preference.key), "fontSizeDialog")
		else
			super.onDisplayPreferenceDialog(preference)
}
