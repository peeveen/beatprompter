package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.Cache
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.Tag
import com.stevenfrew.beatprompter.cache.parse.tag.TagParsingUtility
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.comm.midi.message.MidiMessage
import com.stevenfrew.beatprompter.midi.EventOffset
import com.stevenfrew.beatprompter.midi.EventOffsetType
import com.stevenfrew.beatprompter.midi.alias.Alias
import com.stevenfrew.beatprompter.midi.alias.AliasSet
import com.stevenfrew.beatprompter.midi.alias.ChannelValue
import com.stevenfrew.beatprompter.midi.alias.ResolutionException
import com.stevenfrew.beatprompter.midi.alias.Value
import com.stevenfrew.beatprompter.song.event.MidiEvent
import com.stevenfrew.beatprompter.util.normalize
import com.stevenfrew.beatprompter.util.splitAndTrim

@TagType(Type.Directive)
/**
 * Tag that defines a MIDI event to be output to any connected devices.
 */
class MidiEventTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : Tag(name, lineNumber, position) {
	data class ResolvedMessages(val messages: List<MidiMessage>, val aliasSetsUsed: Set<AliasSet>)

	val resolvedMessages: List<ResolvedMessages>
	val messages: List<MidiMessage>
		get() = resolvedMessages.flatMap { it.messages }
	val offset: EventOffset

	init {
		val [resolved, parsedOffset] = parseMIDIEvent(
			name,
			value, lineNumber, Cache.cachedCloudItems.midiAliasSets
		)
		resolvedMessages = resolved
		offset = parsedOffset
	}

	fun activeMessages(activeMidiAliasSets: Set<AliasSet>): List<MidiMessage> =
		resolvedMessages
			.filter { activeMidiAliasSets.containsAll(it.aliasSetsUsed) }
			.flatMap { it.messages }

	fun toMIDIEvent(time: Long, messages: List<MidiMessage> = this.messages): MidiEvent =
		MidiEvent(time, messages, offset.copy(sourceFile = sourceFile))

	companion object {
		const val MIDI_SEND_TAG = "midi_send"
		private val MIDI_SEND_TAGS = setOf(MIDI_SEND_TAG, "midisend")

		fun isMidiSendTag(name: String): Boolean =
			MIDI_SEND_TAGS.any { it.equals(name, ignoreCase = true) }

		fun parseMIDIEvent(
			name: String,
			value: String,
			lineNumber: Int,
			aliasSets: List<AliasSet>
		): Pair<List<ResolvedMessages>, EventOffset> =
			normalizeMIDIValues(name, value, lineNumber).let { [rawTagName, tagValue, eventOffset] ->
				val isOptional = rawTagName.endsWith("?")
				val tagName = if (isOptional) rawTagName.dropLast(1).trim() else rawTagName
				val isMidiSend = isMidiSendTag(tagName)
				val firstPassParamValues =
					tagValue
						.splitAndTrim(",")
						.asSequence()
						.filter { it.isNotBlank() }
						.map { bit -> parseValue(bit, !isMidiSend) }
						.toList()

				val [params, channelValue] =
					separateParametersFromChannel(
						firstPassParamValues,
						MidiMessage.getChannelFromBitmask(BeatPrompter.preferences.defaultMIDIOutputChannel)
					)

				try {
					val channel = channelValue.resolve()
					val normalizedTagName = tagName.normalize()
					val matchedAliases = Alias.findMatches(aliasSets, normalizedTagName, params.size)
					when {
						isMidiSend -> listOf(
							ResolvedMessages(
								listOf(MidiMessage(params.map { it.resolve(IntArray(0), channel) }.toByteArray())),
								setOf(Cache.cachedCloudItems.defaultMidiAliasSet)
							)
						)

						matchedAliases.isNotEmpty() -> {
							val resolvedParams = params.map { it.resolveInt(IntArray(0), channel) }.toIntArray()
							matchedAliases.map { [alias, set] ->
								val [msgs, usedSets] = alias.resolve(set, aliasSets, resolvedParams, channel)
								ResolvedMessages(msgs, usedSets)
							}
						}

						isOptional -> emptyList()
						else -> throw MalformedTagException(R.string.unknown_midi_directive, tagName)
					} to eventOffset
				} catch (re: ResolutionException) {
					throw MalformedTagException(re.message)
				}
			}

		private fun separateParametersFromChannel(
			params: List<Value>,
			defaultChannel: Byte
		): Pair<List<Value>, ChannelValue> =
			// Ensure channel is last parameter.
			params.mapIndexed { index, param ->
				if (param is ChannelValue && index != params.size - 1)
					throw MalformedTagException(R.string.channel_must_be_last_parameter)
				param
			}.filterIsInstance<ChannelValue>().firstOrNull().let { channelValue ->
				Pair(
					if (channelValue == null) params else params.dropLast(1),
					channelValue ?: ChannelValue(defaultChannel)
				)
			}

		private fun normalizeMIDIValues(
			name: String,
			value: String,
			lineNumber: Int
		): Triple<String, String, EventOffset> =
			if (value.isEmpty())
				if (name.contains(";")) // A MIDI tag of {blah;+33} ends up with "blah;+33" as the tag name. Fix it here.
					parseSemiColonDataFromTag(
						name,
						name,
						value,
						lineNumber,
						{ bits -> bits[0] },
						{ _ -> value }
					)
				else
					Triple(name, value, EventOffset(lineNumber))
			else
				parseSemiColonDataFromTag(
					value,
					name,
					value,
					lineNumber,
					{ _ -> name },
					{ bits -> bits[0] }
				)

		private fun parseSemiColonDataFromTag(
			toParse: String,
			name: String,
			value: String,
			lineNumber: Int,
			nameSelector: (List<String>) -> String,
			valueSelector: (List<String>) -> String
		): Triple<String, String, EventOffset> =
			toParse.splitAndTrim(";").takeUnless { it.size > 2 }?.let {
				if (it.size > 1)
					Triple(
						nameSelector(it),
						valueSelector(it),
						parseMIDIEventOffset(it[1], lineNumber)
					)
				else
					Triple(name, value, EventOffset(lineNumber))
			} ?: throw MalformedTagException(R.string.multiple_semi_colons_in_midi_tag)

		private fun parseMIDIEventOffset(offsetString: String, lineNumber: Int): EventOffset =
			offsetString.trim().takeUnless { it.isEmpty() }?.let { trimmedOffsetString ->
				try {
					try {
						EventOffset(
							trimmedOffsetString.toInt(),
							EventOffsetType.Milliseconds, lineNumber
						)
					} catch (_: NumberFormatException) {
						// Might be in the beat format
						val offsetChars = trimmedOffsetString.toCharArray()
						val upDiff = offsetChars.count { it == '>' }
						val downDiff = offsetChars.count { it == '<' }
						if (offsetChars.any { it != '<' && it != '>' })
							throw MalformedTagException(R.string.non_beat_characters_in_midi_offset)
						EventOffset(upDiff - downDiff, EventOffsetType.Beats, lineNumber)
					}
				} catch (badValueEx: IllegalArgumentException) {
					throw MalformedTagException(badValueEx.message!!)
				}
			} ?: EventOffset(lineNumber)

		private fun parseValue(strVal: String, allowWideInt: Boolean): Value =
			TagParsingUtility.parseMIDIValue(strVal, 0, 1, allowWideInt)
	}
}
