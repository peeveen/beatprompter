package com.stevenfrew.beatprompter.ui.pref

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.fragment.app.FragmentTransaction
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceScreen
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.events.EventRouter
import com.stevenfrew.beatprompter.events.Events

class SettingsActivity : AppCompatActivity(),
	PreferenceFragmentCompat.OnPreferenceStartScreenCallback {

	public override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(R.layout.activity_settings)

		val toolbar = findViewById<Toolbar>(R.id.settings_toolbar)
		setSupportActionBar(toolbar)
		supportActionBar?.setDisplayHomeAsUpEnabled(true)

		if (savedInstanceState == null) {
			supportFragmentManager
				.beginTransaction()
				.replace(R.id.settings_container, SettingsFragment())
				.commit()
		}
	}

	override fun onPreferenceStartScreen(
		caller: PreferenceFragmentCompat,
		preferenceScreen: PreferenceScreen
	): Boolean {
		val fragment = SettingsFragment().apply {
			arguments = Bundle().apply {
				putString(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT, preferenceScreen.key)
			}
		}
		val ft: FragmentTransaction = supportFragmentManager.beginTransaction()
		ft.replace(R.id.settings_container, fragment, preferenceScreen.key)
		ft.addToBackStack(preferenceScreen.key)
		ft.commit()
		return true
	}

	override fun onSupportNavigateUp(): Boolean {
		if (supportFragmentManager.popBackStackImmediate()) {
			return true
		}
		finish()
		return true
	}

	override fun onRequestPermissionsResult(
		requestCode: Int,
		permissions: Array<out String>,
		grantResults: IntArray
	) {
		EventRouter.sendEventToSettings(Events.PERMISSIONS_UPDATED)
		super.onRequestPermissionsResult(requestCode, permissions, grantResults)
	}
}
