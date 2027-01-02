package com.stevenfrew.beatprompter.drums

import com.stevenfrew.beatprompter.util.normalize

/**
 * A single step-sequenced drum section (intro, pattern, fill, transition, or outro) with its
 * step [subdivision] per beat, [totalSteps], [swing] ratio (`0.5` = straight, up to `0.75`),
 * and sorted list of [hits].
 */
data class DrumSequence(
	val kind: DrumSectionKind,
	val id: String,
	val subdivision: Int,
	val totalSteps: Int,
	val swing: Float = 0.5f,
	val hits: List<DrumHit>,
	val associatedFills: List<String> = emptyList(),
	val associatedTransitions: List<String> = emptyList(),
	val disableDefaultTransition: Boolean = false,
	val lineNumber: Int = 1
) {
	val normalizedId: String = id.normalize()
	val lengthInBeats: Double =
		if (subdivision > 0) totalSteps.toDouble() / subdivision.toDouble() else 0.0

	/**
	 * Returns the beat offset of [stepIndex] from the start of this sequence, applying [swing]
	 * to odd-numbered subdivisions.
	 */
	fun stepBeatOffset(stepIndex: Int): Double {
		val base = stepIndex.toDouble() / subdivision.toDouble()
		if (swing == 0.5f || stepIndex % 2 == 0)
			return base
		val swingShift = (swing - 0.5) * 2.0 / subdivision.toDouble()
		return base + swingShift
	}
}
