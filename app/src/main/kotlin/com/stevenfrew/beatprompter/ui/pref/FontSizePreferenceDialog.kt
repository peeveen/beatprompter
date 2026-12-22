package com.stevenfrew.beatprompter.ui.pref

import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.SeekBar
import android.widget.TextView
import com.stevenfrew.beatprompter.R
import java.util.Locale

class FontSizePreferenceDialog : BasePreferenceDialogFragment(), SeekBar.OnSeekBarChangeListener {
	private var seekBar: SeekBar? = null
	private var textView: TextView? = null
	private var currentValue = -1

	private val fontSizePreference: FontSizePreference
		get() = preference as FontSizePreference

	override fun onBindDialogView(view: View, savedInstanceState: Bundle?) {
		val pref = fontSizePreference
		currentValue = savedInstanceState?.getInt(SAVE_STATE_VALUE, pref.fontSize) ?: pref.fontSize
		seekBar = view.findViewById(R.id.fontSizeSeekBar)
		textView = view.findViewById(R.id.fontSizeTextView)
		seekBar!!.max = FontSizePreference.FONT_SIZE_MAX
		seekBar!!.progress = currentValue
		seekBar!!.setOnSeekBarChangeListener(this)
		updatePreview(currentValue)
	}

	override fun onSaveInstanceState(outState: Bundle) {
		super.onSaveInstanceState(outState)
		outState.putInt(SAVE_STATE_VALUE, currentValue)
	}

	override fun onDialogClosed(positiveResult: Boolean) {
		if (positiveResult)
			fontSizePreference.fontSize = currentValue
	}

	override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
		currentValue = progress
		updatePreview(progress)
	}

	private fun updatePreview(progress: Int) {
		val size = progress + FontSizePreference.FONT_SIZE_OFFSET
		textView?.text = String.format(Locale.getDefault(), "%d", size)
		textView?.setTextSize(TypedValue.COMPLEX_UNIT_SP, size.toFloat())
	}

	override fun onStartTrackingTouch(seekBar: SeekBar) {}
	override fun onStopTrackingTouch(seekBar: SeekBar) {}

	companion object {
		private const val SAVE_STATE_VALUE = "FontSizePreferenceDialog.value"

		fun newInstance(key: String?): FontSizePreferenceDialog =
			FontSizePreferenceDialog().withPreferenceKey(key)
	}
}
