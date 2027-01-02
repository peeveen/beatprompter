package com.stevenfrew.beatprompter.drums.audio

/**
 * A [ScheduledDrumAction] placed at an exact playback [sampleIndex] on a [CompiledDrumTimeline].
 */
data class ScheduledDrumEvent(
	val sampleIndex: Long,
	val action: ScheduledDrumAction
)
