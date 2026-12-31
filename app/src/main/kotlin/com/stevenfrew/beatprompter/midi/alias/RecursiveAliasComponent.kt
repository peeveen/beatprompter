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
		get() = (arguments.maxOfOrNull { it.maxArgumentIndex } ?: -1) + 1

	override fun resolve(
		sourceAliasSet: AliasSet,
		aliases: List<AliasSet>,
		parameters: IntArray,
		channel: Byte,
		resolving: Set<Alias>
	): Pair<List<MidiMessage>, Set<AliasSet>> {
		val isOptional = referencedAliasName.endsWith("?")
		val cleanReferencedAliasName = if (isOptional) referencedAliasName.dropLast(1).trim() else referencedAliasName
		val normalizedReferencedAliasName = cleanReferencedAliasName.normalize()
		val matches = Alias.findMatches(aliases, normalizedReferencedAliasName, arguments.size)
		if (matches.isEmpty())
			if (isOptional)
				return emptyList<MidiMessage>() to emptySet()
			else
				throw ResolutionException(
					BeatPrompter.appResources.getString(
						R.string.unknown_midi_directive,
						cleanReferencedAliasName
					)
				)
		val resolvedChannel = channelValue?.value ?: channel
		val resolvedArgs = arguments.map { it.resolveInt(parameters, resolvedChannel) }.toIntArray()
		val resolved = matches.map { [alias, set] ->
			alias.resolve(set, aliases, resolvedArgs, resolvedChannel, resolving)
		}
		return resolved.flatMap { it.first } to (resolved.flatMap { it.second }.toSet() + sourceAliasSet)
	}
}
