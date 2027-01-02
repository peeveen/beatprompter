package com.stevenfrew.beatprompter.drums

import com.stevenfrew.beatprompter.util.normalize

/**
 * A single drum hit at a 0-based [stepIndex] within a [DrumSequence], targeting [pieceName]
 * with a normalized [velocity] in `(0, 1]`.
 */
data class DrumHit(
	val pieceName: String,
	val stepIndex: Int,
	val velocity: Float,
	val lineNumber: Int = 0
) {
	val normalizedPieceName: String = pieceName.normalize()
}
