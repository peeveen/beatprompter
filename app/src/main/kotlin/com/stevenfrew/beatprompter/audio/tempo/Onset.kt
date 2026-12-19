package com.stevenfrew.beatprompter.audio.tempo

/**
 * A detected musical onset in an audio recording.
 *
 * @param timeSeconds Time of the onset from the start of the audio, in seconds.
 * @param strength Relative onset strength in (0, 1].
 */
data class Onset(val timeSeconds: Double, val strength: Double)
