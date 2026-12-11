package com.stevenfrew.beatprompter.ui.pref

import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.SeekBar
import android.widget.TextView
import androidx.preference.PreferenceDialogFragmentCompat
import com.stevenfrew.beatprompter.R
import java.util.Locale


class FontSizePreferenceDialog : PreferenceDialogFragmentCompat(), SeekBar.OnSeekBarChangeListener {
	private var seekBar: SeekBar? = null
	private var textView: TextView? = null
	private var currentValue = -1

	override fun onBindDialogView(view: View) {
		seekBar = view.findViewById(R.id.fontSizeSeekBar)
		textView = view.findViewById(R.id.fontSizeTextView)
		seekBar!!.setOnSeekBarChangeListener(this)
		currentValue = (preference as FontSizePreference).fontSize
		seekBar!!.progress = currentValue
		seekBar!!.max = FontSizePreference.FONT_SIZE_MAX
		super.onBindDialogView(view)
		updatePreview(currentValue)
	}

	override fun onDialogClosed(positiveResult: Boolean) {
		// When the user selects "OK", persist the new value
		if (positiveResult) {
			val value = seekBar!!.progress
			(preference as FontSizePreference).fontSize = value
		}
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
		fun newInstance(
			key: String?
		): FontSizePreferenceDialog {
			val fragment = FontSizePreferenceDialog()
			val b = Bundle(1)
			b.putString(ARG_KEY, key)
			fragment.arguments = b
			return fragment
		}
	}
}
