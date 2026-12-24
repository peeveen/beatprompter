package com.stevenfrew.beatprompter.song

import com.stevenfrew.beatprompter.cache.parse.tag.song.AudioTag
import com.stevenfrew.beatprompter.util.Utils

data class VariationSongInfo(
	val bpm: Double = 0.0,
	val duration: Long = 0L,
	val key: String? = null,
	val capo: Int = 0,
	val transposes: List<String> = emptyList(),
	val audioFiles: List<String> = emptyList(),
	val isMixedMode: Boolean = false,
	val firstChord: String? = null,
	val totalPauseDuration: Long = 0L,
	val bars: Int = 0,
	val autoSync: Boolean = false,
	val sendMidiClock: Boolean? = null,
	val tags: Set<String> = emptySet(),
) {
	val hasAudio: Boolean
		get() = audioFiles.any { !AudioTag.isNoneFilename(it) }
	val isBeatScrollable: Boolean
		get() = bpm > 0.0
	val isSmoothScrollable: Boolean
		get() =
			if (duration == Utils.milliToNano(Utils.TRACK_AUDIO_LENGTH_VALUE))
				hasAudio
			else
				duration != 0L
}
