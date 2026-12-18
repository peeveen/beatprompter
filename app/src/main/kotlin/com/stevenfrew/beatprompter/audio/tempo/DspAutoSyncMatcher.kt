package com.stevenfrew.beatprompter.audio.tempo

import com.stevenfrew.beatprompter.Logger
import com.stevenfrew.beatprompter.song.load.SongLoadCancelledException
import com.stevenfrew.beatprompter.util.Utils

/**
 * Default on-device DSP [AutoSyncMatcher] backed by [SpectralFluxOnsetDetector] and a
 * [SegmentTempoTracker] (by default [BeatGuidedTempoTracker]).
 */
open class DspAutoSyncMatcher(
	private val trackerFactory: (OnsetProfile) -> SegmentTempoTracker = ::BeatGuidedTempoTracker
) : AutoSyncMatcher {
	override fun match(
		song: SyncableSong,
		audioPcmDecoder: AudioPcmDecoder,
		isCancelled: () -> Boolean
	): AutoSyncMatchResult {
		val bpmByLineId = mutableMapOf<Int, Double>()
		val syncedSegments = mutableSetOf<Int>()
		val segmentMetrics = mutableMapOf<Int, SegmentAudioMetrics>()

		for (segment in song.segments) {
			if (isCancelled())
				throw SongLoadCancelledException()
			val profile = try {
				SpectralFluxOnsetDetector.detect(
					file = segment.audioFile,
					decoder = audioPcmDecoder,
					isCancelled = isCancelled
				)
			} catch (e: SongLoadCancelledException) {
				throw e
			} catch (e: Exception) {
				Logger.logLoader({ "Audio tempo analysis skipped for '${segment.audioName}': ${e.message}" })
				continue
			}
			if (isCancelled())
				throw SongLoadCancelledException()
			if (profile.onsets.isEmpty())
				continue

			syncedSegments.add(segment.segmentIndex)
			segmentMetrics[segment.segmentIndex] = SegmentAudioMetrics(
				durationSeconds = profile.durationSeconds,
				onsetTimesSeconds = profile.onsets.map { it.timeSeconds }
			)

			val tracker = trackerFactory(profile)
			var elapsedNanos = 0L
			for (line in segment.lines) {
				elapsedNanos += line.precedingFixedNanos
				val audioElapsedSeconds = elapsedNanos / 1_000_000_000.0
				val effectiveBpm = tracker.effectiveBpmForSpan(
					audioElapsedSeconds,
					line.beatCount,
					line.authoredBpm
				)
				bpmByLineId[line.id] = effectiveBpm
				elapsedNanos += line.clockAdvanceBeats * Utils.nanosecondsPerBeat(effectiveBpm)
			}
		}

		return AutoSyncMatchResult(
			bpmByLineId = bpmByLineId,
			syncedSegmentIndices = syncedSegments,
			segmentAudioMetrics = segmentMetrics
		)
	}

	companion object {
		val Default = DspAutoSyncMatcher()
	}
}
