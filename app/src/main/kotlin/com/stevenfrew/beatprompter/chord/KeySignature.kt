package com.stevenfrew.beatprompter.chord

import com.stevenfrew.beatprompter.chord.ChordMap.Companion.NUMBER_OF_KEYS

class KeySignature(
	val chord: IChord,
	keySignatureDefinition: KeySignatureDefinition
) : KeySignatureDefinition(keySignatureDefinition) {
	val mode: String
		get() = when (chord) {
			is Chord -> when {
				chord.isMinor -> "m"
				Chord.isExplicitMajorSuffix(chord.suffix) -> "M"
				else -> ""
			}

			else -> ""
		}

	val modeName: String
		get() = when (chord) {
			is Chord -> if (chord.isMinor) "Minor" else "Major"
			else -> "Major"
		}

	val relativeKey: KeySignature
		get() = if ((chord as? Chord)?.isMinor == true) {
			KeySignature(Chord(majorKey), this)
		} else if (relativeMinor != null) {
			KeySignature(Chord(relativeMinor, "m"), this)
		} else {
			val minorChord = Chord(chromaticScale[Math.floorMod(rank - 3, NUMBER_OF_KEYS)], "m")
			valueOf(minorChord) ?: KeySignature(minorChord, this)
		}

	fun getTonicDisplayString(useUnicodeAccidentals: Boolean): String =
		(chord as? Chord)?.root?.toDisplayString(
			alwaysUseSharps = false,
			useUnicodeAccidentals = useUnicodeAccidentals,
			majorOrMinorRootOnly = false,
			suffix = null
		) ?: chord.toDisplayString(alwaysUseSharps = false, useUnicodeAccidentals = useUnicodeAccidentals, majorOrMinorRootOnly = true)

	fun getDisplayString(
		useUnicodeAccidentals: Boolean,
		includeExplicitMajor: Boolean = false
	): String =
		if (includeExplicitMajor)
			"${getTonicDisplayString(useUnicodeAccidentals)}$mode"
		else
			chord.toDisplayString(false, useUnicodeAccidentals, true)

	/**
	 * Finds the key that is a specified number of semitones above/below the current
	 * key.
	 */
	fun shift(
		semitones: Int
	): KeySignature? {
		if (semitones % NUMBER_OF_KEYS == 0)
			return this
		val newRank = Math.floorMod(rank + semitones, NUMBER_OF_KEYS)
		val newKeySignatureDefinition = forRank(newRank)
		val transpositionMap = newKeySignatureDefinition?.let { createTranspositionMap(it) }
		val transposedChord = transpositionMap?.let { chord.transpose(it) }
		return transposedChord?.let { KeySignature(it, newKeySignatureDefinition) }
	}
}
