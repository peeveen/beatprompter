package com.stevenfrew.beatprompter.cache.parse.tag.drums

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagParsingUtility
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.drums.DrumKitPiece

/**
 * Tag inside a drum kit file defining a single kit piece, its audio sample, and optional
 * `choke`, `volume` (0–200), `pan` (-100..100), and `note` / `notes` / `midi` (0–127) parameters.
 */
@OncePerLine
@TagName("piece")
@TagType(Type.Directive)
class DrumPieceTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ValueTag(name, lineNumber, position, value) {
	val piece: DrumKitPiece

	init {
		val parts = value.split(",").map { it.trim() }.filter { it.isNotEmpty() }
		if (parts.size < 2)
			throw MalformedTagException(R.string.drum_kit_invalid_piece, value)
		val pieceName = parts[0]
		val audioFilename = parts[1]
		if (pieceName.isBlank() || audioFilename.isBlank() || pieceName.contains('=') || audioFilename.contains('='))
			throw MalformedTagException(R.string.drum_kit_invalid_piece, value)

		val params = LinkedHashMap<String, String>()
		var lastKey: String? = null
		for (i in 2 until parts.size) {
			val token = parts[i]
			val eqIdx = token.indexOf('=')
			if (eqIdx > 0) {
				val key = token.substring(0, eqIdx).trim().lowercase()
				val paramVal = token.substring(eqIdx + 1).trim()
				params[key] = paramVal
				lastKey = key
			} else if (lastKey != null && lastKey in NOTE_KEYS)
				params[lastKey] = "${params[lastKey]},$token"
			else
				throw MalformedTagException(R.string.drum_kit_invalid_piece, value)
		}

		var chokeGroup: String? = null
		var volume = 1.0f
		var pan = 0.0f
		val midiNotes = LinkedHashSet<Int>()
		for ([key, paramVal] in params) {
			when (key) {
				"choke", "choke_group", "chokegroup", "group" ->
					chokeGroup = paramVal.takeIf { it.isNotEmpty() }
				"volume", "vol", "gain" ->
					volume = TagParsingUtility.parseIntegerValue(paramVal, 0, 200) / 100.0f
				"pan" ->
					pan = TagParsingUtility.parseIntegerValue(paramVal, -100, 100) / 100.0f
				in NOTE_KEYS -> {
					val noteTokens = paramVal.split(",", "/", " ")
						.map { it.trim() }
						.filter { it.isNotEmpty() }
					if (noteTokens.isEmpty())
						throw MalformedTagException(R.string.drum_kit_invalid_piece, value)
					noteTokens.forEach { token ->
						midiNotes.add(TagParsingUtility.parseIntegerValue(token, 0, 127))
					}
				}
				else -> throw MalformedTagException(R.string.drum_kit_invalid_piece, value)
			}
		}
		piece = DrumKitPiece(pieceName, audioFilename, chokeGroup, volume, pan, lineNumber, midiNotes.toSet())
	}

	companion object {
		private val NOTE_KEYS = setOf("note", "notes", "midi", "midi_note", "midi_notes")
	}
}
