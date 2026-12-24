package com.stevenfrew.beatprompter.ui.pref

import androidx.preference.Preference
import com.stevenfrew.beatprompter.R

class MidiControlsSettingsFragment : BaseSettingsFragment(R.xml.midicontrolpreferences) {
	override fun onDisplayPreferenceDialog(preference: Preference) =
		if (preference is MidiControlMappingPreference)
			showPreferenceDialog(
				MidiControlMappingPreferenceDialog.newInstance(preference.key),
				"midiControlMappingDialog"
			)
		else
			super.onDisplayPreferenceDialog(preference)
}
