package com.stevenfrew.beatprompter.drums.audio

/**
 * A beat range `[startBeat, endBeat)` during which [patternId] is the active pattern on the
 * compiled timeline, anchored to loop origin [patternStartBeat].
 */
data class ActivePatternSpan(
	val startBeat: Double,
	val endBeat: Double,
	val patternId: String,
	val patternStartBeat: Double
)
