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
 * `choke`, `volume` (0–200), and `pan` (-100..100) parameters.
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

		var chokeGroup: String? = null
		var volume = 1.0f
		var pan = 0.0f
		for (i in 2 until parts.size) {
			val eqIdx = parts[i].indexOf('=')
			if (eqIdx <= 0)
				throw MalformedTagException(R.string.drum_kit_invalid_piece, value)
			val key = parts[i].substring(0, eqIdx).trim().lowercase()
			val paramVal = parts[i].substring(eqIdx + 1).trim()
			when (key) {
				"choke", "choke_group", "chokegroup", "group" ->
					chokeGroup = paramVal.takeIf { it.isNotEmpty() }
				"volume", "vol", "gain" ->
					volume = TagParsingUtility.parseIntegerValue(paramVal, 0, 200) / 100.0f
				"pan" ->
					pan = TagParsingUtility.parseIntegerValue(paramVal, -100, 100) / 100.0f
				else -> throw MalformedTagException(R.string.drum_kit_invalid_piece, value)
			}
		}
		piece = DrumKitPiece(pieceName, audioFilename, chokeGroup, volume, pan, lineNumber)
	}
}
