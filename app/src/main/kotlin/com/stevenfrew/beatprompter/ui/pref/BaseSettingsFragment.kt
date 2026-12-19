package com.stevenfrew.beatprompter.ui.pref

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.stevenfrew.beatprompter.events.EventRouter

open class BaseSettingsFragment(private val prefsResourceId: Int) :
	PreferenceFragmentCompat() {
	override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
		EventRouter.setSettingsEventHandler(NoOpSettingsEventHandler())

		// Load the preferences from an XML resource
		addPreferencesFromResource(prefsResourceId)
	}

	override fun onDestroy() {
		EventRouter.setSettingsEventHandler(null)
		super.onDestroy()
	}

	protected fun showPreferenceDialog(dialog: BasePreferenceDialogFragment, tag: String) {
		if (childFragmentManager.findFragmentByTag(tag) == null)
			dialog.show(childFragmentManager, tag)
	}

	override fun onDisplayPreferenceDialog(preference: Preference) =
		if (preference is SeekBarPreference)
			showPreferenceDialog(SeekBarPreferenceDialog.newInstance(preference.key), "seekBarDialog")
		else
			super.onDisplayPreferenceDialog(preference)

	class NoOpSettingsEventHandler internal constructor() :
		Handler(Looper.getMainLooper()), SettingsEventHandler {
		override fun handleMessage(msg: Message) {}
	}
}
