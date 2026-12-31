package com.stevenfrew.beatprompter.midi.alias

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.comm.midi.message.MidiMessage

/**
 * A simple sequence of MIDI bytes.
 */
class SimpleAliasComponent(
	private val values: List<Value>,
	private val channelValue: ChannelValue?
) : AliasComponent {
	override val parameterCount: Int
		get() = (values.maxOfOrNull { it.maxArgumentIndex } ?: -1) + 1

	override fun resolve(
		sourceAliasSet: AliasSet,
		aliases: List<AliasSet>,
		parameters: IntArray,
		channel: Byte,
		resolving: Set<Alias>
	): Pair<List<MidiMessage>, Set<AliasSet>> {
		val resolvedChannel = channelValue?.value ?: channel
		val bytes = values.mapIndexed { index, value ->
			val resolved = value.resolveInt(parameters, resolvedChannel)
			val maxByte = if (index == 0 || value is ByteValue) 255 else 127
			if (resolved !in 0..maxByte)
				throw ResolutionException(
					BeatPrompter.appResources.getString(R.string.midi_value_out_of_range, resolved, maxByte)
				)
			resolved.toByte()
		}.toByteArray()
		return listOf(MidiMessage(bytes)) to setOf(sourceAliasSet)
	}
}
