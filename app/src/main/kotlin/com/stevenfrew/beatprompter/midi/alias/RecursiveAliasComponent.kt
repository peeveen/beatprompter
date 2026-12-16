package com.stevenfrew.beatprompter.midi.alias

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.comm.midi.message.MidiMessage
import com.stevenfrew.beatprompter.util.normalize

class RecursiveAliasComponent(
	private val referencedAliasName: String,
	private val arguments: List<Value>,
	private val channelValue: ChannelValue?
) : AliasComponent {
	override val parameterCount: Int
		get() = (arguments.maxOfOrNull { (it as? ArgumentValue)?.argumentIndex ?: -1 } ?: -1) + 1

	override fun resolve(
		sourceAliasSet: AliasSet,
		aliases: List<AliasSet>,
		parameters: ByteArray,
		channel: Byte
	): Pair<List<MidiMessage>, Set<AliasSet>> {
		val isOptional = referencedAliasName.endsWith("?")
		val cleanReferencedAliasName = if (isOptional) referencedAliasName.dropLast(1).trim() else referencedAliasName
		val normalizedReferencedAliasName = cleanReferencedAliasName.normalize()
		val match = aliases.firstNotNullOfOrNull { set ->
			set.aliases.firstOrNull {
				it.normalizedName == normalizedReferencedAliasName && it.parameterCount == arguments.size
			}?.let {
				it to set
			}
		} ?: if (isOptional)
			return emptyList<MidiMessage>() to emptySet()
		else
			throw ResolutionException(
				BeatPrompter.appResources.getString(
					R.string.unknown_midi_directive,
					cleanReferencedAliasName
				)
			)
		val [alias, set] = match
		val [midiMessages, usedSets] = alias.resolve(set, aliases, arguments.map {
			it.resolve(parameters, channelValue?.value ?: channel)
		}.toByteArray(), channelValue?.value ?: channel)
		return midiMessages to mutableSetOf(sourceAliasSet, *usedSets.toTypedArray())
	}
}
