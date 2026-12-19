package com.stevenfrew.beatprompter.ui.pref

import androidx.preference.Preference
import com.stevenfrew.beatprompter.R

class MidiSettingsFragment : BaseSettingsFragment(R.xml.midipreferences) {

	override fun onDisplayPreferenceDialog(preference: Preference) =
		if (preference is MidiChannelPreference)
			showPreferenceDialog(
				MidiChannelPreferenceDialog.newInstance(preference.key),
				"midiChannelDialog"
			)
		else
			super.onDisplayPreferenceDialog(preference)
}
