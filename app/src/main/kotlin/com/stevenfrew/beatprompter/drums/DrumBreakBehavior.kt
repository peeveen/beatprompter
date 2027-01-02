package com.stevenfrew.beatprompter.drums

/**
 * Controls how ringing drum voices behave when a drum break is triggered:
 * [Ring] lets active samples decay naturally; [Cut] quickly fades out all ringing voices.
 */
enum class DrumBreakBehavior {
	Ring, Cut
}
