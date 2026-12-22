package com.stevenfrew.beatprompter.midi.alias

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.comm.midi.message.MidiMessage
import com.stevenfrew.beatprompter.midi.MidiTrigger
import com.stevenfrew.beatprompter.util.normalize

class Alias(
	val name: String,
	private val components: List<AliasComponent>,
	val triggers: List<MidiTrigger>,
	val withMidiStart: Boolean = false,
	val withMidiContinue: Boolean = false,
	val withMidiStop: Boolean = false,
	val withSongLoad: Boolean = false,
	val withSongLoadOrder: Int = 0,
	val commandName: String? = null
) : AliasComponent {
	val normalizedName: String = name.normalize()
	val isWildcard: Boolean = normalizedName.contains('*')
	private val wildcardRegex: Regex? =
		if (isWildcard)
			Regex("^" + normalizedName.split('*').joinToString(".*") { Regex.escape(it) } + "$")
		else
			null

	fun matchesName(normalizedTarget: String): Boolean =
		wildcardRegex?.matches(normalizedTarget) ?: (normalizedName == normalizedTarget)

	override val parameterCount
		get() = components.maxOfOrNull { it.parameterCount } ?: 0

	override fun resolve(
		sourceAliasSet: AliasSet,
		aliases: List<AliasSet>,
		parameters: ByteArray,
		channel: Byte,
		resolving: Set<Alias>
	): Pair<List<MidiMessage>, Set<AliasSet>> {
		if (this in resolving)
			throw ResolutionException(
				BeatPrompter.appResources.getString(R.string.circular_midi_alias_reference, name)
			)
		val nextResolving = resolving + this
		return components.map { it.resolve(sourceAliasSet, aliases, parameters, channel, nextResolving) }
			.let { comp ->
				comp.flatMap { it.first } to comp.flatMap { it.second }.toSet()
			}
	}

	companion object {
		fun findMatches(
			aliasSets: List<AliasSet>,
			normalizedTarget: String,
			parameterCount: Int
		): List<Pair<Alias, AliasSet>> {
			aliasSets.firstNotNullOfOrNull { set ->
				set.aliases.firstOrNull {
					!it.isWildcard && it.normalizedName == normalizedTarget && it.parameterCount == parameterCount
				}?.let { it to set }
			}?.let { return listOf(it) }

			return aliasSets.flatMap { set ->
				set.aliases
					.filter { it.isWildcard && it.parameterCount == parameterCount && it.matchesName(normalizedTarget) }
					.map { it to set }
			}
		}
	}
}
