package com.stevenfrew.beatprompter.drums.audio

/**
 * Low-level mixer action scheduled on a [CompiledDrumTimeline]: trigger a kit piece [Hit] or
 * fade out all ringing voices via [CutAll].
 */
sealed class ScheduledDrumAction {
	data class Hit(val pieceIndex: Int, val velocity: Float) : ScheduledDrumAction()
	object CutAll : ScheduledDrumAction()
}
