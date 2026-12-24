package com.stevenfrew.beatprompter.ui.pref

import android.content.Context
import android.content.res.TypedArray
import android.util.AttributeSet
import androidx.preference.DialogPreference
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.midi.MidiControlMapping

class MidiControlMappingPreference(
	context: Context?,
	attrs: AttributeSet?,
	defStyleAttr: Int,
	defStyleRes: Int
) : DialogPreference(context!!, attrs, defStyleAttr, defStyleRes) {
	// Required constructor for XML inflation.
	constructor(context: Context?, attrs: AttributeSet?) : this(
		context,
		attrs,
		androidx.preference.R.attr.dialogPreferenceStyle,
		0
	)

	val isContinuous: Boolean =
		attrs?.getAttributeBooleanValue(
			SettingsFragment.STEVEN_FREW_NAMESPACE,
			"isContinuous",
			false
		) == true

	val actionDescription: CharSequence? = super.getSummary()

	var mapping: MidiControlMapping?
		get() = MidiControlMapping.parse(getPersistedString(""))
		set(value) {
			persistString(value?.serialize() ?: "")
			notifyChanged()
		}

	override fun getSummary(): CharSequence {
		val mappingSummary = mapping?.formatDisplay(
			context.getString(R.string.midi_control_any_channel),
			context.getString(R.string.midi_control_any_value),
			includeValue = !isContinuous
		) ?: context.getString(R.string.midi_control_not_assigned)
		val desc = actionDescription
		return if (!desc.isNullOrBlank()) "$desc\n$mappingSummary" else mappingSummary
	}

	override fun onGetDefaultValue(a: TypedArray, index: Int): Any = a.getString(index) ?: ""

	override fun onSetInitialValue(defaultValue: Any?) {
		if (defaultValue is String && !shouldPersist())
			return
		if (getPersistedString(null) == null && defaultValue is String)
			persistString(defaultValue)
	}
}
