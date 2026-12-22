package com.stevenfrew.beatprompter.ui.pref

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import android.widget.SeekBar
import android.widget.TextView
import com.stevenfrew.beatprompter.R

class SeekBarPreferenceDialog : BasePreferenceDialogFragment(), SeekBar.OnSeekBarChangeListener {
	private var seekBar: SeekBar? = null
	private var valueLabel: TextView? = null
	private var currentValue = 0

	private val seekBarPreference: SeekBarPreference
		get() = preference as SeekBarPreference

	override fun onBindDialogView(view: View, savedInstanceState: Bundle?) {
		val pref = seekBarPreference
		currentValue = savedInstanceState?.getInt(SAVE_STATE_VALUE, pref.preferenceValue)
			?: pref.preferenceValue
		seekBar = view.findViewById(R.id.seekBarPreferenceSeekBar)
		valueLabel = view.findViewById(R.id.seekBarPreferenceValueLabel)
		seekBar!!.max = pref.max
		seekBar!!.progress = currentValue
		seekBar!!.setOnSeekBarChangeListener(this)
		updateLabel(currentValue)
	}

	override fun onSaveInstanceState(outState: Bundle) {
		super.onSaveInstanceState(outState)
		outState.putInt(SAVE_STATE_VALUE, currentValue)
	}

	@SuppressLint("SetTextI18n")
	private fun updateLabel(value: Int) {
		valueLabel?.text = "${value + seekBarPreference.offset} ${seekBarPreference.suffix}"
	}

	override fun onProgressChanged(seek: SeekBar, value: Int, fromTouch: Boolean) {
		currentValue = value
		updateLabel(value)
	}

	override fun onStartTrackingTouch(seek: SeekBar) {}
	override fun onStopTrackingTouch(seek: SeekBar) {}

	override fun onDialogClosed(positiveResult: Boolean) {
		if (positiveResult)
			seekBarPreference.preferenceValue = currentValue
	}

	companion object {
		private const val SAVE_STATE_VALUE = "SeekBarPreferenceDialog.value"

		fun newInstance(key: String?): SeekBarPreferenceDialog =
			SeekBarPreferenceDialog().withPreferenceKey(key)
	}
}
