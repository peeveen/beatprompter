package com.stevenfrew.beatprompter.song.event

/**
 * Action carried by a scheduled [DrumEvent] on the song timeline.
 */
sealed class DrumEventAction {
	data class SelectPattern(val patternId: String, val playTransition: Boolean = true) : DrumEventAction()
	data class Fill(val fillId: String?) : DrumEventAction()
	data class Break(val cutRinging: Boolean?) : DrumEventAction()
	object End : DrumEventAction()
}
