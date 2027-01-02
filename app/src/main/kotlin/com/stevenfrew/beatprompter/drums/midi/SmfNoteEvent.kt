package com.stevenfrew.beatprompter.drums.midi

/**
 * A single Note-On event parsed from a Standard MIDI File, with its beat position relative to the
 * start of the file, MIDI [note] number (`0..127`), normalized [velocity] (`(0, 1]`), and 0-based
 * MIDI [channel] (`0..15`, where `9` is GM drum channel 10).
 */
data class SmfNoteEvent(
	val beatOffset: Double,
	val note: Int,
	val velocity: Float,
	val channel: Int
)
