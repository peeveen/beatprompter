package com.stevenfrew.beatprompter.midi.alias

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R

internal class IntValue(val intValue: Int) : Value() {
	override fun resolveInt(arguments: IntArray, channel: Byte): Int = intValue

	override fun resolve(arguments: IntArray, channel: Byte): Byte =
		if (intValue in 0..255)
			intValue.toByte()
		else
			throw ResolutionException(
				BeatPrompter.appResources.getString(R.string.midi_value_out_of_range, intValue, 255)
			)

	override fun matches(otherValue: Value?): Boolean =
		when (otherValue) {
			is IntValue -> otherValue.intValue == intValue
			is ByteValue -> (otherValue.value.toInt() and 0xFF) == intValue
			is WildcardValue -> true
			else -> false
		}

	override fun toString(): String = "$intValue"
}
