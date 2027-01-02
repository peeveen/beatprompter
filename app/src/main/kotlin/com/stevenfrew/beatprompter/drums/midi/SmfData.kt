package com.stevenfrew.beatprompter.drums.midi

/**
 * Parsed drum-relevant contents of a Standard MIDI File (`.mid` / `.smf`), containing beat-aligned
 * [notes], the derived loop [lengthInBeats], optional initial [tempoBpm] (`0.0` if absent), and
 * the initial time signature.
 */
data class SmfData(
	val ppqn: Int,
	val notes: List<SmfNoteEvent>,
	val lengthInBeats: Double,
	val tempoBpm: Double = 0.0,
	val timeSignatureNumerator: Int = 4,
	val timeSignatureDenominator: Int = 4
)
