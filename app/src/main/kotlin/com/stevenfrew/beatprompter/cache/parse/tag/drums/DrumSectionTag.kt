package com.stevenfrew.beatprompter.cache.parse.tag.drums

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.Tag
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagParsingUtility
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.drums.DrumSectionKind

/**
 * Tag inside a drum pattern file that starts a grid or SMF MIDI section (`{intro}`, `{pattern:n}`,
 * `{fill:id}`, `{transition:id}`, or `{outro}`) along with its subdivision, swing, MIDI file
 * reference (`midi=...`), optional explicit beat length (`beats=...`), and associated fills/transitions.
 */
@OncePerLine
@TagName("intro", "pattern", "fill", "transition", "outro", "end")
@TagType(Type.Directive)
class DrumSectionTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : Tag(name, lineNumber, position) {
	val kind: DrumSectionKind = when (name.lowercase()) {
		"intro" -> DrumSectionKind.Intro
		"pattern" -> DrumSectionKind.Pattern
		"fill" -> DrumSectionKind.Fill
		"transition" -> DrumSectionKind.Transition
		"outro", "end" -> DrumSectionKind.Outro
		else -> throw MalformedTagException(R.string.drum_file_invalid_section, name)
	}
	val sectionId: String
	val subdivision: Int
	val swing: Float
	val associatedFills: List<String>
	val associatedTransitions: List<String>
	val disableDefaultTransition: Boolean
	val midiFilename: String?
	val explicitBeats: Double?

	init {
		val [positional, params] = parseKeyValueParams(value)
		sectionId = positional?.takeIf { it.isNotBlank() } ?: when (kind) {
			DrumSectionKind.Intro -> "intro"
			DrumSectionKind.Outro -> "outro"
			DrumSectionKind.Fill -> "default"
			DrumSectionKind.Transition -> "default"
			DrumSectionKind.Pattern -> throw MalformedTagException(R.string.drum_file_invalid_section, value)
		}

		var parsedSubdivision = DEFAULT_SUBDIVISION
		var parsedSwing = 0.5f
		var parsedFills = emptyList<String>()
		var parsedTransitions = emptyList<String>()
		var noDefaultTransition = false
		var parsedMidiFilename: String? = null
		var parsedBeats: Double? = null

		for ([key, paramVal] in params) {
			when (key) {
				"subdivision", "sub", "steps_per_beat" ->
					parsedSubdivision = TagParsingUtility.parseIntegerValue(paramVal, 1, 16)
				"swing" -> {
					val cleaned = paramVal.removeSuffix("%").trim()
					val swingInt = TagParsingUtility.parseIntegerValue(cleaned, 50, 75)
					parsedSwing = swingInt / 100.0f
				}
				"midi", "smf" -> {
					if (paramVal.isBlank())
						throw MalformedTagException(R.string.drum_file_invalid_section, "$key=$paramVal")
					parsedMidiFilename = paramVal
				}
				"beats", "length" -> {
					val beats = paramVal.toDoubleOrNull()
					if (beats == null || !beats.isFinite() || beats < 0.25 || beats > 64.0)
						throw MalformedTagException(R.string.drum_file_invalid_section, "$key=$paramVal")
					parsedBeats = beats
				}
				"fill", "fills" ->
					parsedFills = paramVal.split(",", "/", " ")
						.map { it.trim() }
						.filter { it.isNotEmpty() }
				"transition", "transitions" -> {
					if (paramVal.equals("none", ignoreCase = true))
						noDefaultTransition = true
					else
						parsedTransitions = paramVal.split(",", "/", " ")
							.map { it.trim() }
							.filter { it.isNotEmpty() }
				}
				else -> throw MalformedTagException(R.string.drum_file_invalid_section, "$key=$paramVal")
			}
		}

		subdivision = parsedSubdivision
		swing = parsedSwing
		associatedFills = parsedFills
		associatedTransitions = parsedTransitions
		disableDefaultTransition = noDefaultTransition
		midiFilename = parsedMidiFilename
		explicitBeats = parsedBeats
	}

	companion object {
		const val DEFAULT_SUBDIVISION = 4

		internal fun parseKeyValueParams(raw: String): Pair<String?, Map<String, String>> {
			if (raw.isBlank())
				return null to emptyMap()
			val tokens = raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
			var positional: String? = null
			val params = LinkedHashMap<String, String>()
			var lastKey: String? = null
			for (token in tokens) {
				val eqIndex = token.indexOf('=')
				if (eqIndex > 0) {
					val key = token.substring(0, eqIndex).trim().lowercase()
					val value = token.substring(eqIndex + 1).trim()
					params[key] = value
					lastKey = key
				} else if (lastKey != null)
					params[lastKey] = "${params[lastKey]},$token"
				else if (positional == null)
					positional = token
				else
					positional = "$positional,$token"
			}
			return positional to params
		}
	}
}
