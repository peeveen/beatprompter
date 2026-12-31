package com.stevenfrew.beatprompter.midi.alias

/**
 * A value in a MIDI component definition.
 * It can be a simple byte value, (CommandValue)
 * or a partial byte value with channel specifier, (ChannelCommandValue)
 * or a reference to an argument (ArgumentValue)
 */
abstract class Value {
	internal open val maxArgumentIndex: Int = -1

	internal abstract fun resolve(arguments: IntArray, channel: Byte): Byte

	internal open fun resolveInt(arguments: IntArray, channel: Byte): Int =
		resolve(arguments, channel).toInt() and 0xFF

	internal abstract fun matches(otherValue: Value?): Boolean

	fun resolve(): Byte = resolve(IntArray(0), 0)

	companion object {
		internal const val ZERO_BYTE: Byte = 0
	}
}
