package com.stevenfrew.beatprompter.audio.tempo

import com.stevenfrew.beatprompter.cache.SourceLine
import java.io.File
import kotlin.math.max

/**
 * Incrementally records audio segments, beat lines, pauses, and `{bpm}` rewrite context while
 * [com.stevenfrew.beatprompter.cache.parse.SongParser] walks a song variation.
 */
internal class SyncTimelineBuilder {
	private class SegmentBuilder(
		val segmentIndex: Int,
		val audioFile: File,
		val audioName: String,
		val audioDurationSeconds: Double?
	) {
		val lines = mutableListOf<SyncBeatLine>()
		var pendingFixedNanos: Long = 0L
		var lastLineRolloverCount: Int = 0
	}

	private val segments = mutableListOf<SegmentBuilder>()
	private val rewriteEvents = mutableListOf<BpmRewriteEvent>()
	private val pendingComments = mutableListOf<String>()
	private var activeSegment: SegmentBuilder? = null
	private var nextLineId: Int = 0

	fun addComment(comment: String) {
		if (comment.isNotBlank())
			pendingComments.add(comment)
	}

	fun onAudioTrackStarted(audioFile: File, audioName: String, audioDurationSeconds: Double?) {
		val seg = SegmentBuilder(segments.size, audioFile, audioName, audioDurationSeconds)
		segments.add(seg)
		activeSegment = seg
		rewriteEvents.add(BpmRewriteEvent.AudioTrackStarted(seg.segmentIndex, audioName))
	}

	fun onAudioTrackStopped(checkLeftoverAudio: Boolean) {
		activeSegment = null
		rewriteEvents.add(BpmRewriteEvent.AudioTrackStopped(checkLeftoverAudio))
	}

	fun onNonBeatBpmTag(authoredBpm: Double) {
		rewriteEvents.add(BpmRewriteEvent.NonBeatBpmTag(authoredBpm))
	}

	fun onDirectiveOnlyBpmLine(lineNumber: Int?, authoredBpm: Double) {
		rewriteEvents.add(BpmRewriteEvent.DirectiveOnlyBpmLine(lineNumber, authoredBpm))
	}

	fun onRolloverBeatsCleared() {
		val seg = activeSegment ?: return
		if (seg.lastLineRolloverCount > 0 && seg.lines.isNotEmpty()) {
			val lastIdx = seg.lines.lastIndex
			val last = seg.lines[lastIdx]
			seg.lines[lastIdx] = last.copy(
				clockAdvanceBeats = max(0, last.clockAdvanceBeats - seg.lastLineRolloverCount)
			)
			seg.lastLineRolloverCount = 0
		}
	}

	fun onPause(durationNanos: Long) {
		activeSegment?.let { it.pendingFixedNanos += durationNanos }
	}

	fun onBeatLine(
		sourceLineNumber: Int?,
		lyricText: String,
		chords: List<String>,
		inChorus: Boolean,
		hasInlineBpmTag: Boolean,
		authoredBpm: Double,
		bpb: Int,
		rolloverUsed: Int,
		rolloverDurationNanos: Long,
		newBeatCount: Int,
		newRolloverBeats: Int,
		recordForSync: Boolean
	): Int? {
		val seg = activeSegment
		if (seg != null) {
			if (seg.lines.isEmpty() && rolloverDurationNanos > 0L)
				seg.pendingFixedNanos += rolloverDurationNanos
			else if (seg.lines.isNotEmpty() && rolloverUsed > 0)
				seg.lastLineRolloverCount = max(0, seg.lastLineRolloverCount - rolloverUsed)
		}

		if (!recordForSync)
			return null

		if (seg != null && newBeatCount > 0) {
			val id = nextLineId++
			val fixedNanos = seg.pendingFixedNanos
			seg.pendingFixedNanos = 0L
			val comments = if (pendingComments.isEmpty()) emptyList() else pendingComments.toList()
			pendingComments.clear()

			seg.lines.add(
				SyncBeatLine(
					id = id,
					sourceLineNumber = sourceLineNumber,
					lyricText = lyricText,
					chords = chords,
					comments = comments,
					inChorus = inChorus,
					beatCount = newBeatCount,
					clockAdvanceBeats = newBeatCount,
					bpb = bpb,
					authoredBpm = authoredBpm,
					hasInlineBpmTag = hasInlineBpmTag,
					precedingFixedNanos = fixedNanos
				)
			)
			seg.lastLineRolloverCount = newRolloverBeats
			rewriteEvents.add(
				BpmRewriteEvent.BeatLine(
					lineId = id,
					segmentIndex = seg.segmentIndex,
					lineNumber = sourceLineNumber,
					hasInlineBpmTag = hasInlineBpmTag,
					authoredBpm = authoredBpm,
					bpb = bpb
				)
			)
			return id
		}

		pendingComments.clear()
		if (seg == null)
			rewriteEvents.add(
				BpmRewriteEvent.BeatLine(
					lineId = null,
					segmentIndex = null,
					lineNumber = sourceLineNumber,
					hasInlineBpmTag = hasInlineBpmTag,
					authoredBpm = authoredBpm,
					bpb = bpb
				)
			)
		return null
	}

	fun build(
		title: String,
		artist: String,
		variation: String,
		originalLines: List<SourceLine>
	): SyncableSong = SyncableSong(
		title = title,
		artist = artist,
		variation = variation,
		originalLines = originalLines,
		segments = segments.map {
			SyncAudioSegment(
				segmentIndex = it.segmentIndex,
				audioFile = it.audioFile,
				audioName = it.audioName,
				audioDurationSeconds = it.audioDurationSeconds,
				lines = it.lines.toList()
			)
		},
		rewritePlan = BpmRewritePlan(rewriteEvents.toList())
	)
}
