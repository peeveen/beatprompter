package com.stevenfrew.beatprompter.audio.tempo

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.SourceLine
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.song.BeatsPerMinuteTag
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.reflect.full.findAnnotation

/**
 * Tracks `{bpm}` tag rewrites and song-vs-audio coverage diagnostics while replaying a
 * [BpmRewritePlan] inside [BpmSyncRewriter].
 */
internal class BpmSyncSession {
	private sealed interface LineAction {
		data object RemoveBpm : LineAction
		data class SetBpm(val bpm: Double) : LineAction
	}

	private class AudioSegmentState(
		val audioName: String,
		val metrics: SegmentAudioMetrics?
	) {
		val lastOnsetSeconds: Double = metrics?.onsetTimesSeconds?.lastOrNull() ?: 0.0
		var beatLineCount: Int = 0
		var unsyncedLineCount: Int = 0
		var firstUnsyncedLineNumber: Int? = null
		var lastBeatEndSeconds: Double = 0.0
		var maxOvershootSeconds: Double = 0.0
		var lastBpm: Double = 0.0
		var lastBpb: Int = 4
	}

	var anyAudioSynced: Boolean = false
		private set

	private var currentWrittenBpm: Double? = null
	private var pendingBpmLineNumber: Int? = null
	private var pendingBpmAuthoredValue: Double? = null
	private val lineActions = mutableMapOf<Int, LineAction>()
	private var activeSegment: AudioSegmentState? = null
	private val warnings = mutableListOf<ContentParsingError>()

	fun onAudioTrackStarted(audioName: String, metrics: SegmentAudioMetrics?) {
		finishActiveSegment(checkLeftoverAudio = false)
		activeSegment = AudioSegmentState(audioName, metrics)
	}

	fun onAudioTrackStopped(checkLeftoverAudio: Boolean) {
		finishActiveSegment(checkLeftoverAudio)
		pendingBpmLineNumber = null
		pendingBpmAuthoredValue = null
	}

	fun onNonBeatBpmTag(authoredBpm: Double) {
		pendingBpmLineNumber = null
		pendingBpmAuthoredValue = null
		currentWrittenBpm = authoredBpm
	}

	fun onDirectiveOnlyBpmLine(lineNumber: Int?, authoredBpm: Double) {
		if (lineNumber == null) {
			pendingBpmLineNumber = null
			pendingBpmAuthoredValue = authoredBpm
			return
		}
		if (pendingBpmLineNumber != null && activeSegment != null)
			lineActions[pendingBpmLineNumber!!] = LineAction.RemoveBpm
		pendingBpmLineNumber = lineNumber
		pendingBpmAuthoredValue = authoredBpm
	}

	fun onBeatLine(
		lineNumber: Int?,
		hasInlineBpmTag: Boolean,
		authoredBpm: Double,
		effectiveBpm: Double,
		isSynced: Boolean,
		audioElapsedSeconds: Double,
		audioEndSeconds: Double,
		bpb: Int
	) {
		if (isSynced) {
			anyAudioSynced = true
			val targetBpm = roundBpm(effectiveBpm)
			val needsBpmWrite = currentWrittenBpm == null || abs(targetBpm - currentWrittenBpm!!) >= WRITE_EPSILON
			val pendingLine = pendingBpmLineNumber
			val pendingAuthored = pendingBpmAuthoredValue
			pendingBpmLineNumber = null
			pendingBpmAuthoredValue = null

			if (needsBpmWrite) {
				if (hasInlineBpmTag) {
					if (pendingLine != null)
						lineActions[pendingLine] = LineAction.RemoveBpm
					if (lineNumber != null && abs(targetBpm - authoredBpm) >= WRITE_EPSILON)
						lineActions[lineNumber] = LineAction.SetBpm(targetBpm)
				} else if (pendingLine != null) {
					if (pendingAuthored == null || abs(targetBpm - pendingAuthored) >= WRITE_EPSILON)
						lineActions[pendingLine] = LineAction.SetBpm(targetBpm)
				} else if (lineNumber != null)
					lineActions[lineNumber] = LineAction.SetBpm(targetBpm)
				currentWrittenBpm = targetBpm
			} else {
				if (pendingLine != null)
					lineActions[pendingLine] = LineAction.RemoveBpm
				if (hasInlineBpmTag && lineNumber != null)
					lineActions[lineNumber] = LineAction.RemoveBpm
			}

			activeSegment?.let { seg ->
				seg.beatLineCount++
				seg.lastBpm = targetBpm
				seg.lastBpb = bpb
				seg.lastBeatEndSeconds = max(seg.lastBeatEndSeconds, audioEndSeconds)
				val duration = seg.metrics?.durationSeconds
				if (duration != null && duration > 0.0) {
					val overshoot = audioEndSeconds - duration
					if (overshoot > seg.maxOvershootSeconds)
						seg.maxOvershootSeconds = overshoot
					if (audioElapsedSeconds >= duration) {
						seg.unsyncedLineCount++
						if (seg.firstUnsyncedLineNumber == null && lineNumber != null)
							seg.firstUnsyncedLineNumber = lineNumber
					}
				}
			}
		} else {
			val pendingLine = pendingBpmLineNumber
			pendingBpmLineNumber = null
			pendingBpmAuthoredValue = null
			if (pendingLine != null || hasInlineBpmTag)
				currentWrittenBpm = authoredBpm
			else if (currentWrittenBpm != null && abs(authoredBpm - currentWrittenBpm!!) >= WRITE_EPSILON) {
				if (lineNumber != null)
					lineActions[lineNumber] = LineAction.SetBpm(authoredBpm)
				currentWrittenBpm = authoredBpm
			} else if (currentWrittenBpm == null)
				currentWrittenBpm = authoredBpm
		}
	}

	fun finishSong(): List<ContentParsingError> {
		finishActiveSegment(checkLeftoverAudio = true)
		return warnings.toList()
	}

	fun buildRewrittenSongContent(originalLines: List<SourceLine>, lineSeparator: String = "\n"): String? {
		if (!anyAudioSynced)
			return null
		val output = ArrayList<String>(originalLines.size)
		for (sourceLine in originalLines) {
			when (val action = lineActions[sourceLine.lineNumber]) {
				null -> output.add(sourceLine.text)
				is LineAction.RemoveBpm -> removeBpmTags(sourceLine.text)?.let(output::add)
				is LineAction.SetBpm -> output.add(applyBpmTag(sourceLine.text, formatBpm(action.bpm)))
			}
		}
		return output.joinToString(lineSeparator)
	}

	private fun finishActiveSegment(checkLeftoverAudio: Boolean) {
		val seg = activeSegment ?: return
		activeSegment = null
		val metrics = seg.metrics ?: return
		if (seg.beatLineCount == 0 || seg.lastBpm <= 0.0)
			return

		val beatSeconds = 60.0 / seg.lastBpm
		val barSeconds = beatSeconds * max(1, seg.lastBpb)

		// 1. Check if song lines extended past the end of the audio track.
		if (seg.unsyncedLineCount > 0)
			warnings.add(
				ContentParsingError(
					seg.firstUnsyncedLineNumber ?: -1,
					R.string.auto_sync_unsynced_lines,
					seg.unsyncedLineCount,
					seg.audioName
				)
			)
		else if (seg.maxOvershootSeconds > barSeconds) {
			val overshootBeats = (seg.maxOvershootSeconds / beatSeconds).roundToInt()
			warnings.add(
				ContentParsingError(
					-1,
					R.string.auto_sync_song_longer_than_audio,
					overshootBeats,
					seg.audioName
				)
			)
		}

		// 2. Check if the audio track still has significant beat/onset content after the song ends.
		if (checkLeftoverAudio && metrics.onsetTimesSeconds.isNotEmpty()) {
			val leftoverSeconds = seg.lastOnsetSeconds - seg.lastBeatEndSeconds
			if (leftoverSeconds > max(2.0 * barSeconds, MIN_LEFTOVER_SECONDS)) {
				val remainingOnsets = metrics.onsetTimesSeconds.count {
					it > seg.lastBeatEndSeconds + 0.5 * beatSeconds
				}
				if (remainingOnsets >= MIN_LEFTOVER_ONSETS) {
					val leftoverBeats = (leftoverSeconds / beatSeconds).roundToInt()
					warnings.add(
						ContentParsingError(
							-1,
							R.string.auto_sync_leftover_audio_beats,
							leftoverBeats,
							seg.audioName
						)
					)
				}
			}
		}
	}

	companion object {
		private const val WRITE_EPSILON = 0.005
		private const val MIN_LEFTOVER_ONSETS = 4
		private const val MIN_LEFTOVER_SECONDS = 4.0
		private val DIRECTIVE_WITH_VALUE_REGEX = Regex("\\{\\s*([^{}:\\s]+)\\s*:[^{}]*\\}")
		private val BPM_TAG_NAMES: Set<String> =
			BeatsPerMinuteTag::class.findAnnotation<TagName>()?.names?.map { it.lowercase() }?.toSet()
				?: setOf("bpm", "beatsperminute", "beats_per_minute", "metronome")

		internal fun roundBpm(bpm: Double): Double = round(bpm * 100.0) / 100.0

		internal fun formatBpm(bpm: Double): String =
			String.format(Locale.ROOT, "%.2f", roundBpm(bpm)).trimEnd('0').trimEnd('.')

		internal fun removeBpmTags(rawLine: String): String? {
			var removedAny = false
			val cleaned = DIRECTIVE_WITH_VALUE_REGEX.replace(rawLine) { match ->
				if (match.groupValues[1].lowercase() in BPM_TAG_NAMES) {
					removedAny = true
					""
				} else
					match.value
			}
			return if (removedAny && rawLine.isNotBlank() && cleaned.isBlank()) null else cleaned
		}

		internal fun applyBpmTag(rawLine: String, formattedBpm: String): String {
			var replaced = false
			val updated = DIRECTIVE_WITH_VALUE_REGEX.replace(rawLine) { match ->
				if (match.groupValues[1].lowercase() in BPM_TAG_NAMES) {
					if (!replaced) {
						replaced = true
						"{bpm:$formattedBpm}"
					} else
						""
				} else
					match.value
			}
			if (replaced)
				return updated
			// Preserve leading whitespace and shorthand bar-marker commas (ShorthandFinder
			// requires `,` bar markers to appear at the very start of the line).
			var insertAt = 0
			while (insertAt < rawLine.length && (rawLine[insertAt] == ' ' || rawLine[insertAt] == '\t'))
				insertAt++
			while (insertAt < rawLine.length && rawLine[insertAt] == ',')
				insertAt++
			return "${rawLine.substring(0, insertAt)}{bpm:$formattedBpm}${rawLine.substring(insertAt)}"
		}
	}
}
