package com.stevenfrew.beatprompter.drums

import com.stevenfrew.beatprompter.util.normalize

/**
 * Definition of one instrument in a [DrumKit], mapping [name] to an [audioFilename] along with
 * an optional [chokeGroup] (e.g. hi-hat open/closed), [volume] multiplier, stereo [pan] (`-1..1`),
 * and optional explicit MIDI note numbers [midiNotes] (`0..127`) for SMF pattern playback.
 */
data class DrumKitPiece(
	val name: String,
	val audioFilename: String,
	val chokeGroup: String? = null,
	val volume: Float = 1.0f,
	val pan: Float = 0.0f,
	val lineNumber: Int = 0,
	val midiNotes: Set<Int> = emptySet()
) {
	val normalizedName: String = name.normalize()
	val normalizedAudioFilename: String = audioFilename.normalize()
	val normalizedChokeGroup: String? = chokeGroup?.normalize()?.takeIf { it.isNotEmpty() }
}
