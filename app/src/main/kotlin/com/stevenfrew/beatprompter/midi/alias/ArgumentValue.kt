package com.stevenfrew.beatprompter.midi.alias

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R

internal class ArgumentValue(val argumentIndex: Int) : Value() {
	init {
		if (argumentIndex < 0)
			throw ValueException(BeatPrompter.appResources.getString(R.string.not_a_valid_argument_index))
	}

	override val maxArgumentIndex: Int get() = argumentIndex

	override fun resolveInt(arguments: IntArray, channel: Byte): Int {
		if (argumentIndex >= arguments.size)
			throw ResolutionException(BeatPrompter.appResources.getString(R.string.not_enough_parameters_supplied))
		return arguments[argumentIndex]
	}

	override fun resolve(arguments: IntArray, channel: Byte): Byte =
		resolveInt(arguments, channel).also {
			if (it !in 0..255)
				throw ResolutionException(BeatPrompter.appResources.getString(R.string.midi_value_out_of_range, it, 255))
		}.toByte()

	override fun matches(otherValue: Value?): Boolean =
		if (otherValue is ArgumentValue) otherValue.argumentIndex == argumentIndex else otherValue is WildcardValue
}
