package com.stevenfrew.beatprompter.drums.audio

/**
 * Pre-compiled, sample-indexed drum event schedule for a scripted song, along with the
 * [patternSpans] needed to preserve phase when switching into live MIDI control and the trailing
 * [tailPatternId] to loop if no `{drum_end}` tag is present.
 */
data class CompiledDrumTimeline(
	val sampleRate: Int,
	val beatTimeMap: BeatTimeMap,
	val events: List<ScheduledDrumEvent>,
	val patternSpans: List<ActivePatternSpan>,
	val tailPatternId: String?,
	val tailPatternStartBeat: Double
) {
	/** Returns the pattern span active at [beat], or `null` if no pattern is active there. */
	fun activeSpanAtBeat(beat: Double): ActivePatternSpan? =
		patternSpans.lastOrNull { beat >= it.startBeat - EPSILON && beat < it.endBeat - EPSILON }

	companion object {
		internal const val EPSILON = 1e-6
	}
}
