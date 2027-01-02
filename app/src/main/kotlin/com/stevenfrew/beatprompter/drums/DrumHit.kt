package com.stevenfrew.beatprompter.drums

import com.stevenfrew.beatprompter.util.normalize

/**
 * A single drum hit within a [DrumSequence], targeting [pieceName] with a normalized [velocity]
 * in `(0, 1]`. Grid-authored hits locate themselves via a 0-based [stepIndex], while MIDI-sourced
 * hits carry an exact quarter-note [beatOffset].
 */
data class DrumHit(
	val pieceName: String,
	val stepIndex: Int,
	val velocity: Float,
	val lineNumber: Int = 0,
	val beatOffset: Double? = null
) {
	val normalizedPieceName: String = pieceName.normalize()
}
