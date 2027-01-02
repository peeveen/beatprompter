package com.stevenfrew.beatprompter.drums

import com.stevenfrew.beatprompter.song.event.DrumEvent
import java.io.File

/**
 * Fully resolved drum machine configuration attached to a parsed [com.stevenfrew.beatprompter.song.Song],
 * bundling the [program], [kit], decoded-ready [sampleFiles], scripted [drumEvents], and [beatTimeline].
 */
data class DrumTrackConfig(
	val program: DrumProgram,
	val kit: DrumKit,
	val sampleFiles: Map<String, File>,
	val fillBehavior: DrumFillBehavior,
	val breakBehavior: DrumBreakBehavior,
	val drumEvents: List<DrumEvent>,
	val beatTimeline: List<DrumBeatPoint>,
	val fallbackBpm: Double
)
