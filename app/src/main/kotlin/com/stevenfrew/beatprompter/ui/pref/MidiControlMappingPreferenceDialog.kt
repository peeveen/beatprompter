package com.stevenfrew.beatprompter.ui.pref

import android.app.Dialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.comm.midi.Midi
import com.stevenfrew.beatprompter.midi.MidiControlMapping

class MidiControlMappingPreferenceDialog : BasePreferenceDialogFragment() {
	private val mainHandler = Handler(Looper.getMainLooper())
	private var isLearning = false

	private var learnButton: Button? = null
	private var learnStatusTextView: TextView? = null
	private var channelSpinner: Spinner? = null
	private var ccEditText: EditText? = null
	private var anyValueCheckBox: CheckBox? = null
	private var valueEditText: EditText? = null

	private val mappingPreference: MidiControlMappingPreference
		get() = preference as MidiControlMappingPreference

	override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
		val dialog = super.onCreateDialog(savedInstanceState) as AlertDialog
		dialog.setButton(AlertDialog.BUTTON_NEUTRAL, getString(R.string.midi_control_clear)) { _, _ -> }
		return dialog
	}

	override fun onBindDialogView(view: View, savedInstanceState: Bundle?) {
		val pref = mappingPreference
		val descView = view.findViewById<TextView>(R.id.midiControlDescriptionTextView)
		val valueContainer = view.findViewById<View>(R.id.midiControlValueContainer)
		learnButton = view.findViewById(R.id.midiControlLearnButton)
		learnStatusTextView = view.findViewById(R.id.midiControlLearnStatusTextView)
		channelSpinner = view.findViewById(R.id.midiControlChannelSpinner)
		ccEditText = view.findViewById(R.id.midiControlCcEditText)
		anyValueCheckBox = view.findViewById(R.id.midiControlAnyValueCheckBox)
		valueEditText = view.findViewById(R.id.midiControlValueEditText)

		descView.text = pref.actionDescription ?: ""
		descView.visibility = if (pref.actionDescription.isNullOrBlank()) View.GONE else View.VISIBLE
		valueContainer.visibility = if (pref.isContinuous) View.GONE else View.VISIBLE

		val channelOptions = listOf(getString(R.string.midi_control_any_channel)) +
			(1..16).map { it.toString() }
		channelSpinner!!.adapter = ArrayAdapter(
			requireContext(),
			android.R.layout.simple_spinner_dropdown_item,
			channelOptions
		)

		anyValueCheckBox!!.setOnCheckedChangeListener { _, isChecked ->
			valueEditText?.isEnabled = !isChecked
			if (isChecked)
				valueEditText?.error = null
		}

		learnButton!!.setOnClickListener {
			if (isLearning) stopLearning() else startLearning()
		}

		if (savedInstanceState != null) {
			channelSpinner!!.setSelection(savedInstanceState.getInt(STATE_CHANNEL_POS, 0))
			ccEditText!!.setText(savedInstanceState.getString(STATE_CC, ""))
			val anyVal = savedInstanceState.getBoolean(STATE_ANY_VALUE, false)
			anyValueCheckBox!!.isChecked = anyVal
			valueEditText!!.setText(savedInstanceState.getString(STATE_VALUE, ""))
			valueEditText!!.isEnabled = !anyVal
		} else {
			val current = pref.mapping
			channelSpinner!!.setSelection(current?.channel?.plus(1) ?: 0)
			ccEditText!!.setText(current?.controller?.toString() ?: "")
			val anyVal = current != null && current.value == null
			anyValueCheckBox!!.isChecked = anyVal
			valueEditText!!.setText(current?.value?.toString() ?: "")
			valueEditText!!.isEnabled = !anyVal
		}
	}

	override fun onStart() {
		super.onStart()
		val alertDialog = dialog as? AlertDialog ?: return
		alertDialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
			if (validateAndSave())
				dismiss()
		}
		alertDialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
			stopLearning()
			mappingPreference.mapping = null
			dismiss()
		}
	}

	override fun onStop() {
		stopLearning()
		super.onStop()
	}

	override fun onSaveInstanceState(outState: Bundle) {
		super.onSaveInstanceState(outState)
		outState.putInt(STATE_CHANNEL_POS, channelSpinner?.selectedItemPosition ?: 0)
		outState.putString(STATE_CC, ccEditText?.text?.toString() ?: "")
		outState.putBoolean(STATE_ANY_VALUE, anyValueCheckBox?.isChecked == true)
		outState.putString(STATE_VALUE, valueEditText?.text?.toString() ?: "")
	}

	override fun onDialogClosed(positiveResult: Boolean) = Unit

	private fun startLearning() {
		isLearning = true
		learnButton?.setText(R.string.midi_control_learning)
		learnStatusTextView?.visibility = View.GONE
		Midi.setControlChangeLearnListener { controller, value, channel ->
			val cc = controller.toInt() and 0x7F
			val v = value.toInt() and 0x7F
			val ch = channel.toInt() and 0x0F
			mainHandler.post {
				if (!isLearning || !isAdded)
					return@post
				stopLearning()
				channelSpinner?.setSelection(ch + 1)
				ccEditText?.setText(cc.toString())
				ccEditText?.error = null
				if (!mappingPreference.isContinuous) {
					anyValueCheckBox?.isChecked = false
					valueEditText?.isEnabled = true
					valueEditText?.setText(v.toString())
					valueEditText?.error = null
				}
				val captured = MidiControlMapping(
					cc,
					if (mappingPreference.isContinuous) null else v,
					ch
				).formatDisplay(
					getString(R.string.midi_control_any_channel),
					getString(R.string.midi_control_any_value),
					includeValue = !mappingPreference.isContinuous
				)
				learnStatusTextView?.text = getString(R.string.midi_control_learned, captured)
				learnStatusTextView?.visibility = View.VISIBLE
			}
		}
	}

	private fun stopLearning() {
		if (!isLearning)
			return
		isLearning = false
		Midi.setControlChangeLearnListener(null)
		learnButton?.setText(R.string.midi_control_learn)
	}

	private fun validateAndSave(): Boolean {
		val ccText = ccEditText?.text?.toString()?.trim() ?: ""
		if (ccText.isEmpty()) {
			mappingPreference.mapping = null
			return true
		}
		val cc = ccText.toIntOrNull()
		if (cc == null || cc !in 1..127 || MidiControlMapping.isReservedBankSelectController(cc)) {
			ccEditText?.error = getString(R.string.midi_control_invalid_cc)
			return false
		}

		val selectedPos = channelSpinner?.selectedItemPosition ?: 0
		val channel = if (selectedPos == 0) null else selectedPos - 1

		val value = if (mappingPreference.isContinuous || anyValueCheckBox?.isChecked == true)
			null
		else {
			val valText = valueEditText?.text?.toString()?.trim() ?: ""
			val parsedVal = valText.toIntOrNull()
			if (parsedVal == null || parsedVal !in 0..127) {
				valueEditText?.error = getString(R.string.midi_control_invalid_value)
				return false
			}
			parsedVal
		}

		mappingPreference.mapping = MidiControlMapping(cc, value, channel)
		return true
	}

	companion object {
		private const val STATE_CHANNEL_POS = "MidiControlMappingDialog.channelPos"
		private const val STATE_CC = "MidiControlMappingDialog.cc"
		private const val STATE_ANY_VALUE = "MidiControlMappingDialog.anyValue"
		private const val STATE_VALUE = "MidiControlMappingDialog.value"

		fun newInstance(key: String?): MidiControlMappingPreferenceDialog =
			MidiControlMappingPreferenceDialog().withPreferenceKey(key)
	}
}
