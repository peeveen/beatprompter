package com.stevenfrew.beatprompter.drums

import com.stevenfrew.beatprompter.util.normalize

/**
 * A single drum section (intro, pattern, fill, transition, or outro), either authored as an ASCII
 * step grid ([subdivision] per beat, [totalSteps], [swing]) or referencing a Standard MIDI File
 * ([midiFilename]) with an optional [explicitLengthInBeats] override.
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
	val lineNumber: Int = 1,
	val midiFilename: String? = null,
	val explicitLengthInBeats: Double? = null
) {
	val normalizedId: String =
		if (kind == DrumSectionKind.Transition)
			DrumProgram.normalizeTransitionId(id)
		else
			id.normalize()
	val normalizedMidiFilename: String? = midiFilename?.normalize()?.takeIf { it.isNotEmpty() }
	val lengthInBeats: Double =
		explicitLengthInBeats
			?: if (subdivision > 0) totalSteps.toDouble() / subdivision.toDouble() else 0.0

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

	/** Returns the beat offset of [hit] from the start of this sequence. */
	fun hitBeatOffset(hit: DrumHit): Double =
		hit.beatOffset ?: stepBeatOffset(hit.stepIndex)
}
