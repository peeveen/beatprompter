package com.stevenfrew.beatprompter.ui.pref

import android.content.SharedPreferences
import android.os.Bundle
import android.widget.Toast
import androidx.preference.EditTextPreference
import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.Cache

class SongDisplaySettingsFragment :
	BaseSettingsFragment(R.xml.songdisplaypreferences),
	SharedPreferences.OnSharedPreferenceChangeListener {
	override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
		super.onCreatePreferences(savedInstanceState, rootKey)
		findPreference<EditTextPreference>(getString(R.string.pref_customComments_key))
			?.setOnPreferenceChangeListener { _, newValue ->
				if ((newValue as? String)?.contains(',') == true) {
					Toast.makeText(requireContext(), R.string.pref_userName_no_commas, Toast.LENGTH_LONG).show()
					false
				} else
					true
			}
	}

	override fun onResume() {
		super.onResume()
		BeatPrompter.preferences.registerOnSharedPreferenceChangeListener(this)
	}

	override fun onPause() {
		BeatPrompter.preferences.unregisterOnSharedPreferenceChangeListener(this)
		super.onPause()
	}

	override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
		if (key == getString(R.string.pref_customComments_key))
			Cache.reparseSongFiles(requireContext())
	}
}
