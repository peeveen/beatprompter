package com.stevenfrew.beatprompter.drums.audio

/**
 * Commands enqueued lock-free from UI or MIDI threads to control [DrumSequencer] playback and
 * live pattern/fill/break/end transitions.
 */
sealed class LiveDrumCommand {
	data class SelectPatternNumber(val oneBasedNumber: Int) : LiveDrumCommand()
	data class SelectPatternId(val patternId: String) : LiveDrumCommand()
	object NextPattern : LiveDrumCommand()
	object PreviousPattern : LiveDrumCommand()
	data class Fill(val fillId: String? = null) : LiveDrumCommand()
	data class Break(val cutRinging: Boolean? = null) : LiveDrumCommand()
	object End : LiveDrumCommand()
	data class Start(val timeNanos: Long) : LiveDrumCommand()
	data class Resume(val timeNanos: Long) : LiveDrumCommand()
	data class Seek(val timeNanos: Long) : LiveDrumCommand()
	object Pause : LiveDrumCommand()
	object Stop : LiveDrumCommand()
}
