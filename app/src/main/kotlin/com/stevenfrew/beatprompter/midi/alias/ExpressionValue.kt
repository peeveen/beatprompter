package com.stevenfrew.beatprompter.midi.alias

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R

internal class ExpressionValue(
	private val source: String,
	private val expression: MidiExpression
) : Value() {
	override val maxArgumentIndex: Int get() = expression.maxArgumentIndex

	override fun resolveInt(arguments: IntArray, channel: Byte): Int =
		expression.evaluate(arguments, source)

	override fun resolve(arguments: IntArray, channel: Byte): Byte =
		resolveInt(arguments, channel).also {
			if (it !in 0..255)
				throw ResolutionException(BeatPrompter.appResources.getString(R.string.midi_value_out_of_range, it, 255))
		}.toByte()

	override fun matches(otherValue: Value?): Boolean =
		otherValue is WildcardValue || (otherValue is ExpressionValue && otherValue.source == source)

	override fun toString(): String = source
}
