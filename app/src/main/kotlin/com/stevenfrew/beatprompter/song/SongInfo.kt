package com.stevenfrew.beatprompter.song

import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.cache.parse.TextContentProvider
import com.stevenfrew.beatprompter.midi.MidiTrigger
import com.stevenfrew.beatprompter.midi.SongTrigger
import java.util.Date

interface SongInfo {
	val id: String
	val title: String
	val artist: String
	val normalizedTitle: String
	val normalizedArtist: String
	val sortableTitle: String
	val sortableArtist: String
	val icon: String?
	val rating: Int
	val year: Int?
	val votes: Int
	val defaultVariation: String
	val lastModified: Date
	val variationSongInfo: Map<String, VariationSongInfo>
	val variations: List<String>
		get() = variationSongInfo.keys.toList()
	val lines: Int
	val programChangeTrigger: MidiTrigger
	val songSelectTrigger: MidiTrigger
	val chords: List<String>
	val errors: List<ContentParsingError>
	val songContentProvider: TextContentProvider
	val tags: Set<String>
		get() = variationSongInfo.values.flatMapTo(mutableSetOf()) { it.tags }
	val bpm: Double
		get() = getBpm(defaultVariation)
	val capo: Int
		get() = getCapo(defaultVariation)
	val keySignature: String?
		get() = getKeySignature(defaultVariation)
	val isBeatScrollable: Boolean
		get() = variationSongInfo.values.any { it.isBeatScrollable }
	val isSmoothScrollable: Boolean
		get() = variationSongInfo.values.any { it.isSmoothScrollable }
	val hasAudio: Boolean
		get() = variationSongInfo.values.any { it.hasAudio }
	fun matchesTrigger(trigger: SongTrigger): Boolean
	fun getVariationInfo(variation: String): VariationSongInfo? = variationSongInfo[variation]
	fun getBpm(variation: String): Double = getVariationInfo(variation)?.bpm ?: 0.0
	fun isBeatScrollable(variation: String): Boolean = getVariationInfo(variation)?.isBeatScrollable == true
	fun getDuration(variation: String): Long = getVariationInfo(variation)?.duration ?: 0L
	fun getKey(variation: String): String? = getVariationInfo(variation)?.key
	fun getCapo(variation: String): Int = getVariationInfo(variation)?.capo ?: 0
	fun getTransposes(variation: String): List<String> = getVariationInfo(variation)?.transposes ?: emptyList()
	fun getAudioFiles(variation: String): List<String> = getVariationInfo(variation)?.audioFiles ?: emptyList()
	fun isMixedMode(variation: String): Boolean = getVariationInfo(variation)?.isMixedMode == true
	fun getFirstChord(variation: String): String? = getVariationInfo(variation)?.firstChord
	fun getTotalPauseDuration(variation: String): Long = getVariationInfo(variation)?.totalPauseDuration ?: 0L
	fun getBars(variation: String): Int = getVariationInfo(variation)?.bars ?: 0
	fun getBaseKeySignature(variation: String): String? = null
	fun getKeySignature(variation: String): String? = null
	fun isSmoothScrollable(variation: String): Boolean = getVariationInfo(variation)?.isSmoothScrollable == true
	fun hasAudio(variation: String): Boolean = getVariationInfo(variation)?.hasAudio == true
	fun isAutoSync(variation: String): Boolean = getVariationInfo(variation)?.autoSync == true
	fun getSendMidiClock(variation: String): Boolean? = getVariationInfo(variation)?.sendMidiClock
	fun getTags(variation: String): Set<String> = getVariationInfo(variation)?.tags ?: emptySet()
}
