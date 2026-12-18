package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.audio.tempo.AudioPcmDecoder
import com.stevenfrew.beatprompter.audio.tempo.AutoSyncAnalyzer
import com.stevenfrew.beatprompter.audio.tempo.AutoSyncMatchResult
import com.stevenfrew.beatprompter.audio.tempo.AutoSyncMatcher
import com.stevenfrew.beatprompter.audio.tempo.AutoSyncResult
import com.stevenfrew.beatprompter.audio.tempo.BeatGuidedTempoTracker
import com.stevenfrew.beatprompter.audio.tempo.DspAutoSyncMatcher
import com.stevenfrew.beatprompter.audio.tempo.Onset
import com.stevenfrew.beatprompter.audio.tempo.OnsetProfile
import com.stevenfrew.beatprompter.audio.tempo.PcmChunkConsumer
import com.stevenfrew.beatprompter.audio.tempo.SegmentTempoTracker
import com.stevenfrew.beatprompter.audio.tempo.SpectralFluxOnsetDetector
import com.stevenfrew.beatprompter.audio.tempo.SyncableSong
import com.stevenfrew.beatprompter.audio.tempo.WavPcmDecoder
import com.stevenfrew.beatprompter.cache.AudioFile
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.ImageFile
import com.stevenfrew.beatprompter.cache.SongFile
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import com.stevenfrew.beatprompter.cache.parse.SongParser
import com.stevenfrew.beatprompter.cache.parse.SupportFileResolver
import com.stevenfrew.beatprompter.graphics.DisplaySettings
import com.stevenfrew.beatprompter.graphics.Rect
import com.stevenfrew.beatprompter.song.ScrollingMode
import com.stevenfrew.beatprompter.song.event.BeatEvent
import com.stevenfrew.beatprompter.song.event.LinkedEvent
import com.stevenfrew.beatprompter.song.load.SongLoadInfo
import com.stevenfrew.beatprompter.util.normalize
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Date
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TestAudioTempoTracking {
	init {
		TestUtils.init()
	}

	@Test
	fun testWavPcmDecoderFormats() {
		val tempDir = kotlin.io.path.createTempDirectory("wav_decoder_test").toFile()
		try {
			val sampleRate = 22050
			val mono = FloatArray(1000) { i -> (sin(2.0 * PI * 440.0 * i / sampleRate) * 0.5).toFloat() }

			// 16-bit stereo WAV
			val wav16 = File(tempDir, "stereo16.wav")
			writeWav16Stereo(wav16, sampleRate, mono)
			assertTrue(WavPcmDecoder.isWavFile(wav16))
			val decoded16 = decodeAll(wav16)
			assertEquals(sampleRate, decoded16.first)
			assertEquals(mono.size, decoded16.second.size)
			for (i in mono.indices)
				assertTrue(abs(mono[i] - decoded16.second[i]) < 1e-3f)

			// 32-bit float mono WAV
			val wav32f = File(tempDir, "float32.wav")
			writeWav32Float(wav32f, sampleRate, mono)
			val decoded32f = decodeAll(wav32f)
			assertEquals(sampleRate, decoded32f.first)
			assertEquals(mono.size, decoded32f.second.size)
			for (i in mono.indices)
				assertTrue(abs(mono[i] - decoded32f.second[i]) < 1e-5f)
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun testSpectralFluxDetectsCleanAndDenseMixOnsets() {
		val sampleRate = 22050
		val beatTimes = (0 until 24).map { it * 0.5 } // 120 BPM for 12 s
		val durationSec = 12.5

		// 1. Clean click track
		val cleanSamples = synthesizeBeatTrack(sampleRate, durationSec, beatTimes, densePadLevel = 0.0)
		val cleanProfile = SpectralFluxOnsetDetector.detect(cleanSamples, sampleRate)
		assertTrue(
			cleanProfile.onsets.size >= beatTimes.size - 1,
			"Expected ~${beatTimes.size} onsets, got ${cleanProfile.onsets.size}"
		)
		// Check interior beats land within ±12 ms of their true times
		for (expectedTime in beatTimes.drop(1).dropLast(1)) {
			val nearestError = cleanProfile.onsets.minOf { abs(it.timeSeconds - expectedTime) }
			assertTrue(
				nearestError <= 0.012,
				"Expected onset near ${expectedTime}s within 12ms, nearest was ${nearestError * 1000}ms"
			)
		}

		// 2. Dense compressed full-mix simulation (loud sustained chord pad + percussive hits)
		val denseSamples = synthesizeBeatTrack(sampleRate, durationSec, beatTimes, densePadLevel = 0.55)
		val denseProfile = SpectralFluxOnsetDetector.detect(denseSamples, sampleRate)
		val matchedDenseBeats = beatTimes.drop(1).dropLast(1).count { expected ->
			denseProfile.onsets.any { abs(it.timeSeconds - expected) <= 0.015 }
		}
		assertTrue(
			matchedDenseBeats >= beatTimes.size - 4,
			"Expected spectral flux to detect beats in dense mix; matched $matchedDenseBeats / ${beatTimes.size - 2}"
		)
	}

	@Test
	fun testBeatGuidedTrackerFollowsDriftAndResistsOctaveErrors() {
		// Build a 60-second beat grid that drifts steadily from 118 BPM up to 126 BPM
		val trueBeats = generateDriftingBeats(startBpm = 118.0, endBpm = 126.0, totalBeats = 120)
		val duration = trueBeats.last() + 1.0
		// Include weaker 8th-note hi-hat subdivisions to verify octave immunity (won't jump to ~240 BPM)
		val onsets = buildList {
			for (i in trueBeats.indices) {
				add(Onset(trueBeats[i], 1.0))
				if (i + 1 < trueBeats.size)
					add(Onset(0.5 * (trueBeats[i] + trueBeats[i + 1]), 0.35))
			}
		}.sortedBy { it.timeSeconds }

		val tracker = BeatGuidedTempoTracker(OnsetProfile(onsets, duration))
		var songTimeSec = 0.0
		val authoredBpm = 120.0
		var maxErrorSec = 0.0

		// Walk 15 lines of 8 beats each (120 beats total)
		for (lineIdx in 0 until 15) {
			val effectiveBpm = tracker.effectiveBpmForSpan(songTimeSec, 8, authoredBpm)
			assertTrue(
				effectiveBpm in 110.0..135.0,
				"Line $lineIdx BPM $effectiveBpm escaped reasonable band around $authoredBpm"
			)
			songTimeSec += 8.0 * 60.0 / effectiveBpm
			val targetBeatIdx = (lineIdx + 1) * 8
			if (targetBeatIdx < trueBeats.size) {
				val errorSec = abs(songTimeSec - trueBeats[targetBeatIdx])
				if (errorSec > maxErrorSec)
					maxErrorSec = errorSec
			}
		}

		// Without auto-sync, fixed 120 BPM drifts > 0.8s; with tracking, it stays tightly locked!
		assertTrue(
			maxErrorSec < 0.030,
			"Expected max beat drift < 30ms with tracking, got ${maxErrorSec * 1000}ms"
		)
	}

	@Test
	fun testBeatGuidedTrackerFollowsStrongEighthNoteSubdivisionsWithoutPhaseFlip() {
		// 16 quiet quarter-note intro beats at 67 BPM, then 64 beats drifting 67 -> 64 -> 68 BPM
		// with near-equal-strength eighth-note offbeats that cancel out the 1st harmonic.
		val trueBeats = mutableListOf<Double>()
		var t = 0.0
		repeat(16) {
			trueBeats.add(t)
			t += 60.0 / 67.0
		}
		repeat(32) { i ->
			trueBeats.add(t)
			val bpm = 67.0 - 3.0 * (i.toDouble() / 32.0)
			t += 60.0 / bpm
		}
		repeat(32) { i ->
			trueBeats.add(t)
			val bpm = 64.0 + 4.0 * (i.toDouble() / 32.0)
			t += 60.0 / bpm
		}

		val onsets = buildList {
			for (i in trueBeats.indices) {
				if (i < 16)
					add(Onset(trueBeats[i], 0.35))
				else {
					add(Onset(trueBeats[i], 1.0))
					if (i + 1 < trueBeats.size)
						add(Onset(0.5 * (trueBeats[i] + trueBeats[i + 1]), 0.96))
				}
			}
		}.sortedBy { it.timeSeconds }

		val tracker = BeatGuidedTempoTracker(OnsetProfile(onsets, t + 1.0))
		var songTimeSec = 0.0
		val authoredBpm = 67.0
		var maxErrorSec = 0.0
		var minEmittedBpm = Double.MAX_VALUE
		var maxEmittedBpm = Double.MIN_VALUE

		for (lineIdx in 0 until 20) {
			val effectiveBpm = tracker.effectiveBpmForSpan(songTimeSec, 4, authoredBpm)
			minEmittedBpm = minOf(minEmittedBpm, effectiveBpm)
			maxEmittedBpm = maxOf(maxEmittedBpm, effectiveBpm)
			songTimeSec += 4.0 * 60.0 / effectiveBpm
			val targetBeatIdx = (lineIdx + 1) * 4
			if (targetBeatIdx < trueBeats.size)
				maxErrorSec = maxOf(maxErrorSec, abs(songTimeSec - trueBeats[targetBeatIdx]))
		}

		assertTrue(
			minEmittedBpm < 65.5 && maxEmittedBpm > 67.2,
			"Expected tracker to follow tempo dip and rise, got range $minEmittedBpm..$maxEmittedBpm"
		)
		assertTrue(
			maxErrorSec < 0.045,
			"Expected beat drift < 45ms without flipping to offbeat, got ${maxErrorSec * 1000}ms"
		)
	}

	@Test
	fun testBeatGuidedTrackerCoastsThroughBreakdownAndFollowsIntentionalTempoJump() {
		val onsets = mutableListOf<Onset>()
		var t = 0.0
		// 32 beats at 120 BPM (0..16s), with a 12-beat silent breakdown (beats 12..23)
		for (b in 0 until 32) {
			if (b !in 12..23)
				onsets.add(Onset(t, 1.0))
			t += 60.0 / 120.0
		}
		// Intentional tempo jump to 90 BPM for 24 beats
		val jumpStart = t
		repeat(24) {
			onsets.add(Onset(t, 1.0))
			t += 60.0 / 90.0
		}

		val tracker = BeatGuidedTempoTracker(OnsetProfile(onsets, t + 1.0))
		// Before breakdown
		val bpmBefore = tracker.effectiveBpmForSpan(0.0, 8, 120.0)
		assertEquals(120.0, bpmBefore, 0.5)
		// During silent breakdown (no onsets in window) — must coast at ~120 BPM
		val bpmSilent = tracker.effectiveBpmForSpan(7.0, 8, 120.0)
		assertEquals(120.0, bpmSilent, 1.0)
		// After intentional {bpm:90} change — must lock to 90 BPM
		val bpmAfterJump = tracker.effectiveBpmForSpan(jumpStart, 8, 90.0)
		assertEquals(90.0, bpmAfterJump, 0.5)
	}

	@Test
	fun testBeatGuidedTrackerDoesNotSpamTinyEditsWhenPhaseOffsetExceedsCorrectionLimit() {
		// Steady ~118 BPM beats shifted by 0.45 of a beat (exceeds MAX_PHASE_CORRECTION_FRACTION)
		// with +/- 2ms human jitter so fitted BPM varies slightly (~0.05 BPM) between windows.
		val period = 60.0 / 118.0
		val onsets = (0 until 80).map { i ->
			val jitter = if (i % 2 == 0) 0.002 else -0.002
			Onset(0.45 * period + i * period + jitter, 1.0)
		}
		val tracker = BeatGuidedTempoTracker(OnsetProfile(onsets, 80 * period + 1.0))
		val emitted = mutableListOf<Double>()
		var t = 0.0
		repeat(15) {
			val bpm = tracker.effectiveBpmForSpan(t, 4, 118.0)
			emitted.add(bpm)
			t += 4.0 * 60.0 / bpm
		}
		val distinctCount = emitted.distinct().size
		assertEquals(1, distinctCount, "Expected steady BPM with no spurious micro-edits, got: $emitted")
	}

	@Test
	fun testTempoTrackerDoesNotHalfBeatAliasAcrossStopTimeSlowdown() {
		// Eighth-note subdivided groove (~158 BPM) with a 4-beat stop-time pullback (~150 BPM)
		// that shifts the 8th-note phase by ~180 degrees (~95ms). Including r1 alongside r2 in
		// tempo selection prevents aliasing +1 eighth-note forward onto the off-beats.
		val onsets = mutableListOf<Onset>()
		val trueBeats = mutableListOf<Double>()
		var t = 0.0
		for (b in 0 until 80) {
			trueBeats.add(t)
			val isBreak = b in 28..31
			val bpm = if (isBreak) 150.0 else 158.0
			val period = 60.0 / bpm
			if (!isBreak || b == 28 || b == 31)
				onsets.add(Onset(t, if (b % 4 == 3) 0.35 else 0.20))
			if (!isBreak)
				onsets.add(Onset(t + period * 0.5, 0.15))
			t += period
		}
		trueBeats.add(t)

		val tracker = BeatGuidedTempoTracker(OnsetProfile(onsets, t + 1.0))
		var syncedTime = 0.0
		var maxErrAfterBreak = 0.0
		for (line in 0 until 10) {
			val bpm = tracker.effectiveBpmForSpan(syncedTime, 8, 158.0)
			syncedTime += 8.0 * 60.0 / bpm
			val endBeat = (line + 1) * 8
			if (endBeat >= 32)
				maxErrAfterBreak = maxOf(maxErrAfterBreak, abs(syncedTime - trueBeats[endBeat]))
		}
		assertTrue(
			maxErrAfterBreak < 0.06,
			"Expected <60ms error after stop-time slowdown without half-beat slip, got ${maxErrAfterBreak * 1000}ms"
		)
	}

	@Test
	fun testSongParserAutoSyncBpmFollowsDriftingWav() {
		val tempDir = kotlin.io.path.createTempDirectory("songparser_autosync_test").toFile()
		try {
			val sampleRate = 22050
			// 80 beats drifting from 121 BPM to 127 BPM (authored song says fixed 120 BPM)
			val trueBeats = generateDriftingBeats(startBpm = 121.0, endBpm = 127.0, totalBeats = 81)
			val wavDuration = trueBeats.last() + 1.0
			val wavFile = File(tempDir, "drifting.wav")
			writeWav16Stereo(
				wavFile,
				sampleRate,
				synthesizeBeatTrack(sampleRate, wavDuration, trueBeats, densePadLevel = 0.25)
			)

			val songFile = File(tempDir, "drifting_song.txt").apply {
				writeText(
					buildString {
						appendLine("{t: Drifting Test}")
						appendLine("{bpm: 120}{bpb: 4}{bpl: 2}{count: 0}")
						appendLine("{audio: drifting.wav}")
						for (i in 1..10)
							appendLine("Line $i")
					}
				)
			}

			val resolver = singleAudioResolver(wavFile, wavDuration)

			// 1. Default (autoSyncBpm = false): all beats stay at authored 120.0 BPM
			val [unsyncedSong, unsyncedErrors] = parseWithAudio(songFile, resolver, autoSyncBpm = false)
			assertTrue(unsyncedErrors.isEmpty(), "Unexpected errors: $unsyncedErrors")
			val unsyncedBeats = extractBeatEvents(unsyncedSong)
			assertEquals(80, unsyncedBeats.size)
			assertTrue(unsyncedBeats.all { it.bpm == 120.0 })
			val unsyncedLastBeatSec = unsyncedBeats.last().eventTime / 1e9
			val unsyncedDriftSec = abs(unsyncedLastBeatSec - trueBeats[79])
			assertTrue(unsyncedDriftSec > 1.0, "Expected >1s drift without sync, got ${unsyncedDriftSec}s")

			// 2. With autoSyncBpm = true: tracks the drifting WAV closely
			val [syncedSong, syncedErrors] = parseWithAudio(songFile, resolver, autoSyncBpm = true)
			assertTrue(syncedErrors.isEmpty(), "Unexpected errors: $syncedErrors")
			val syncedBeats = extractBeatEvents(syncedSong)
			assertEquals(80, syncedBeats.size)
			val syncedLastBeatSec = syncedBeats.last().eventTime / 1e9
			val syncedDriftSec = abs(syncedLastBeatSec - trueBeats[79])
			assertTrue(
				syncedDriftSec < 0.045,
				"Expected <45ms drift at beat 79 with autoSyncBpm, got ${syncedDriftSec * 1000}ms"
			)
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun testSongParserAutoSyncBpmWithBeatStartBeatStopAndPause() {
		val tempDir = kotlin.io.path.createTempDirectory("songparser_mixed_autosync_test").toFile()
		try {
			val sampleRate = 22050
			// Part 1 runs at 125 BPM (authored 120), includes a 2.0s pause after 16 beats
			val part1Beats = mutableListOf<Double>()
			for (b in 0 until 16)
				part1Beats.add(b * 60.0 / 125.0)
			val pauseEnd = 16 * 60.0 / 125.0 + 2.0
			for (b in 0 until 16)
				part1Beats.add(pauseEnd + b * 60.0 / 125.0)
			val part1Duration = part1Beats.last() + 1.0
			val part1Wav = File(tempDir, "part1.wav")
			writeWav16Stereo(
				part1Wav,
				sampleRate,
				synthesizeBeatTrack(sampleRate, part1Duration, part1Beats, densePadLevel = 0.0)
			)

			// Part 2 runs at 114 BPM (authored 120)
			val part2Beats = (0 until 24).map { it * 60.0 / 114.0 }
			val part2Duration = part2Beats.last() + 1.0
			val part2Wav = File(tempDir, "part2.wav")
			writeWav16Stereo(
				part2Wav,
				sampleRate,
				synthesizeBeatTrack(sampleRate, part2Duration, part2Beats, densePadLevel = 0.0)
			)

			val songFile = File(tempDir, "mixed_song.txt").apply {
				writeText(
					"""
					{t: Mixed Mode Sync}
					{bpm: 120}{bpb: 4}{bpl: 2}{count: 0}
					Manual intro line
					{beatstart}
					{audio: part1.wav}
					Part 1 line 1<
					Part 1 line 2
					{pause: 2}
					Part 1 after pause line 1
					Part 1 after pause line 2
					{beatstop}
					Manual middle breakdown
					{beatstart}
					{audio: part2.wav}
					Part 2 line 1
					Part 2 line 2
					Part 2 line 3
					""".trimIndent()
				)
			}

			val resolver = multiAudioResolver(
				mapOf(
					"part1.wav" to (part1Wav to part1Duration),
					"part2.wav" to (part2Wav to part2Duration)
				)
			)

			val [song, errors] = parseWithAudio(songFile, resolver, autoSyncBpm = true)
			assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
			val beatEvents = extractBeatEvents(song)

			// Part 1 beats should track ~125 BPM;
			// Part 2 beats (after beatstop + second beatstart) should track ~114 BPM.
			val fastBeats = beatEvents.filter { it.bpm in 123.0..127.5 }
			val slowBeats = beatEvents.filter { it.bpm in 112.0..116.5 }
			assertTrue(
				fastBeats.size >= 24,
				"Expected Part 1 beats (~125 BPM), found ${fastBeats.size}: ${beatEvents.map { it.bpm }.distinct()}"
			)
			assertTrue(
				slowBeats.size >= 16,
				"Expected Part 2 beats (~114 BPM), found ${slowBeats.size}: ${beatEvents.map { it.bpm }.distinct()}"
			)
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun testSyncedSongContentRewritesBpmTagsAndRoundTripsExactly() {
		val tempDir = kotlin.io.path.createTempDirectory("songparser_rewrite_test").toFile()
		try {
			val sampleRate = 22050
			// 80 beats drifting from 121 BPM to 127 BPM
			val trueBeats = generateDriftingBeats(startBpm = 121.0, endBpm = 127.0, totalBeats = 81)
			val wavDuration = trueBeats.last() + 1.0
			val wavFile = File(tempDir, "drift_rewrite.wav")
			writeWav16Stereo(
				wavFile,
				sampleRate,
				synthesizeBeatTrack(sampleRate, wavDuration, trueBeats, densePadLevel = 0.0)
			)

			// Include a stale manual standalone {bpm} and inline {bpm} that should be removed/updated.
			val songFile = File(tempDir, "rewrite_song.txt").apply {
				writeText(
					"""
					{t: Rewrite Test}
					{bpm: 120}{bpb: 4}{bpl: 2}{count: 0}
					{audio: drift_rewrite.wav}
					Line 1
					Line 2<
					Line 3
					{bpm: 118}
					Line 4
					{bpm: 115}Line 5
					Line 6
					Line 7
					Line 8
					Line 9
					Line 10
					""".trimIndent()
				)
			}

			val resolver = singleAudioResolver(wavFile, wavDuration)
			val [unsyncedSong, _] = parseWithAudio(songFile, resolver, autoSyncBpm = false)
			assertEquals(null, unsyncedSong.syncedSongContent)

			val [syncedSong, syncedErrors] = parseWithAudio(songFile, resolver, autoSyncBpm = true)
			assertTrue(syncedErrors.isEmpty(), "Unexpected errors: $syncedErrors")
			val rewritten = syncedSong.syncedSongContent
			assertTrue(!rewritten.isNullOrBlank(), "Expected non-empty syncedSongContent")
			assertTrue(!rewritten.contains("{bpm: 118}"), "Expected stale {bpm: 118} to be removed/replaced:\n$rewritten")
			assertTrue(!rewritten.contains("{bpm: 115}"), "Expected stale {bpm: 115} to be removed/replaced:\n$rewritten")

			// Re-parsing the rewritten song WITHOUT autoSyncBpm must reproduce exact beat timestamps & BPMs!
			val rewrittenFile = File(tempDir, "rewrite_song_out.txt").apply { writeText(rewritten) }
			val [roundTripSong, roundTripErrors] = parseWithAudio(rewrittenFile, resolver, autoSyncBpm = false)
			assertTrue(roundTripErrors.isEmpty(), "Unexpected round-trip errors: $roundTripErrors")

			val syncedBeats = extractBeatEvents(syncedSong)
			val roundTripBeats = extractBeatEvents(roundTripSong)
			assertEquals(syncedBeats.size, roundTripBeats.size)
			for (i in syncedBeats.indices) {
				assertEquals(syncedBeats[i].bpm, roundTripBeats[i].bpm, 1e-6, "BPM mismatch at beat $i")
				assertEquals(syncedBeats[i].eventTime, roundTripBeats[i].eventTime, "Time mismatch at beat $i")
			}
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun testAutoSyncWarnsWhenSongExtendsPastAudioEnd() {
		val tempDir = kotlin.io.path.createTempDirectory("songparser_unsynced_lines_test").toFile()
		try {
			val sampleRate = 22050
			// Audio only has 32 beats (~16s at 120 BPM)
			val trueBeats = (0 until 32).map { it * 60.0 / 120.0 }
			val wavDuration = trueBeats.last() + 0.5
			val wavFile = File(tempDir, "short_track.wav")
			writeWav16Stereo(
				wavFile,
				sampleRate,
				synthesizeBeatTrack(sampleRate, wavDuration, trueBeats, densePadLevel = 0.0)
			)

			// Song has 7 lines x 8 beats = 56 beats (~28s) -> last 3 lines start past audio end
			val songFile = File(tempDir, "too_long_song.txt").apply {
				writeText(
					buildString {
						appendLine("{t: Too Long Song}")
						appendLine("{bpm: 120}{bpb: 4}{bpl: 2}{count: 0}")
						appendLine("{audio: short_track.wav}")
						for (i in 1..7)
							appendLine("Line $i")
					}
				)
			}

			val resolver = singleAudioResolver(wavFile, wavDuration)
			val [_, errors] = parseWithAudio(songFile, resolver, autoSyncBpm = true)
			assertTrue(
				errors.any { it.message.contains("short_track.wav") && it.lineNumber > 0 },
				"Expected unsynced-lines warning referencing short_track.wav, got: $errors"
			)
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun testAutoSyncWarnsWhenAudioHasLeftoverBeats() {
		val tempDir = kotlin.io.path.createTempDirectory("songparser_leftover_beats_test").toFile()
		try {
			val sampleRate = 22050
			// Audio has 80 beats (~40s at 120 BPM)
			val trueBeats = (0 until 80).map { it * 60.0 / 120.0 }
			val wavDuration = trueBeats.last() + 0.5
			val wavFile = File(tempDir, "long_track.wav")
			writeWav16Stereo(
				wavFile,
				sampleRate,
				synthesizeBeatTrack(sampleRate, wavDuration, trueBeats, densePadLevel = 0.0)
			)

			// Song only has 3 lines x 8 beats = 24 beats (~12s) -> ~56 leftover beats in audio
			val songFile = File(tempDir, "too_short_song.txt").apply {
				writeText(
					buildString {
						appendLine("{t: Too Short Song}")
						appendLine("{bpm: 120}{bpb: 4}{bpl: 2}{count: 0}")
						appendLine("{audio: long_track.wav}")
						for (i in 1..3)
							appendLine("Line $i")
					}
				)
			}

			val resolver = singleAudioResolver(wavFile, wavDuration)
			val [_, errors] = parseWithAudio(songFile, resolver, autoSyncBpm = true)
			assertTrue(
				errors.any { it.message.contains("long_track.wav") },
				"Expected leftover-audio-beats warning referencing long_track.wav, got: $errors"
			)
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun testAutoSyncNoLeftoverWarningWhenStoppedByBeatStop() {
		val tempDir = kotlin.io.path.createTempDirectory("songparser_beatstop_test").toFile()
		try {
			val sampleRate = 22050
			val trueBeats = (0 until 80).map { it * 60.0 / 120.0 }
			val wavDuration = trueBeats.last() + 0.5
			val wavFile = File(tempDir, "long_track.wav")
			writeWav16Stereo(
				wavFile,
				sampleRate,
				synthesizeBeatTrack(sampleRate, wavDuration, trueBeats, densePadLevel = 0.0)
			)

			val songFile = File(tempDir, "beatstop_song.txt").apply {
				writeText(
					"""
					{t: Intentional BeatStop}
					{bpm: 120}{bpb: 4}{bpl: 2}{count: 0}
					Manual intro line
					{beatstart}
					{audio: long_track.wav}
					Line 1
					Line 2
					{beatstop}
					Manual outro line
					""".trimIndent()
				)
			}

			val resolver = singleAudioResolver(wavFile, wavDuration)
			val [_, errors] = parseWithAudio(songFile, resolver, autoSyncBpm = true)
			assertTrue(errors.isEmpty(), "Expected no leftover warning after intentional {beatstop}, got: $errors")
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun testDemoSongFilesRewriteAndRoundTrip() {
		val demoDir = listOf(File("demo_files"), File("../demo_files")).firstOrNull { it.isDirectory }
			?: return
		val wavFiles = demoDir.listFiles { f -> f.extension.equals("wav", ignoreCase = true) }
			?.associateBy { it.name.normalize() }
			?: emptyMap()
		if (wavFiles.isEmpty())
			return

		val tempDir = kotlin.io.path.createTempDirectory("demo_song_roundtrip_test").toFile()
		try {
			val songFiles = demoDir.listFiles { f -> f.extension.equals("txt", ignoreCase = true) }
				?.sortedBy { it.name }
				?: emptyList()
			assertTrue(songFiles.isNotEmpty(), "Expected demo song .txt files in ${demoDir.path}")

			val resolver = object : SupportFileResolver {
				override fun getMappedAudioFiles(filename: String): List<AudioFile> =
					wavFiles[filename]?.let { wav ->
						val durSec = SpectralFluxOnsetDetector.detect(wav, WavPcmDecoder).durationSeconds
						listOf(
							AudioFile(
								CachedFile(wav, wav.path, wav.name, Date(wav.lastModified()), "dh", emptyList()),
								(durSec * 1_000_000_000.0).toLong()
							)
						)
					} ?: emptyList()

				override fun getMappedImageFiles(filename: String): List<ImageFile> = emptyList()
			}

			for (songFile in songFiles) {
				val [syncedSong, syncedErrors] = parseWithAudio(songFile, resolver, autoSyncBpm = true)
				val rewritten = syncedSong.syncedSongContent
				assertTrue(!rewritten.isNullOrBlank(), "Expected syncedSongContent for ${songFile.name}")

				if (songFile.name == "It'sDifferentForGirls.txt")
					assertTrue(
						syncedErrors.any { it.lineNumber > 0 && it.message.contains("It'sDifferentForGirls_Drums.wav") },
						"Expected unsynced-lines warning for ${songFile.name}, got: $syncedErrors"
					)
				else
					assertTrue(syncedErrors.isEmpty(), "Unexpected errors for ${songFile.name}: $syncedErrors")

				val rewrittenFile = File(tempDir, "rewritten_${songFile.name}").apply { writeText(rewritten) }
				val [roundTripSong, roundTripErrors] = parseWithAudio(rewrittenFile, resolver, autoSyncBpm = false)
				assertTrue(roundTripErrors.isEmpty(), "Unexpected round-trip errors for ${songFile.name}: $roundTripErrors")

				val syncedBeats = extractBeatEvents(syncedSong)
				val roundTripBeats = extractBeatEvents(roundTripSong)
				assertEquals(syncedBeats.size, roundTripBeats.size, "Beat count mismatch for ${songFile.name}")
				for (i in syncedBeats.indices) {
					assertEquals(syncedBeats[i].bpm, roundTripBeats[i].bpm, 1e-6, "${songFile.name} BPM mismatch at beat $i")
					assertEquals(syncedBeats[i].eventTime, roundTripBeats[i].eventTime, "${songFile.name} time mismatch at beat $i")
				}
			}
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun testAutoSyncAnalyzerAbortsOnSongAndFragmentParseErrors() {
		val tempDir = kotlin.io.path.createTempDirectory("auto_sync_analyzer_err_test").toFile()
		try {
			val displaySettings = DisplaySettings(1, 8.0f, 80.0f, Rect(0, 0, 2000, 1000))
			var decoderCalled = false
			val trackingDecoder = object : AudioPcmDecoder {
				override fun decode(
					file: File,
					isCancelled: () -> Boolean,
					onFormat: (sampleRate: Int) -> Unit,
					consumer: PcmChunkConsumer
				) {
					decoderCalled = true
					WavPcmDecoder.decode(file, isCancelled, onFormat, consumer)
				}
			}

			val badSongFile = File(tempDir, "bad_song.txt").apply {
				writeText(
					"""
					{t:Bad Song}
					{bpm:notanumber}{bpb:4}{bpl:1}
					{audio:track.wav}
					{time:track}
					Line one,,,,
					""".trimIndent()
				)
			}
			val badSongInfo = SongInfoParser(
				CachedFile(badSongFile, badSongFile.path, badSongFile.name, Date(), "h1", listOf(tempDir.path))
			).parse()
			val badResult = AutoSyncAnalyzer.analyze(
				songInfo = badSongInfo,
				variation = badSongInfo.variations.first(),
				displaySettings = displaySettings,
				supportFileResolver = multiAudioResolver(emptyMap()),
				audioPcmDecoder = trackingDecoder
			)
			assertIs<AutoSyncResult.ParseErrors>(badResult)
			assertTrue(badResult.errors.isNotEmpty())
			assertTrue(!decoderCalled, "Decoder should not run when SongInfo already has errors")

			val badFragment = File(tempDir, "bad_frag.txt").apply {
				writeText("{bpm:invalid}\nFrag line,,,,")
			}
			val songWithBadFragment = File(tempDir, "with_bad_frag.txt").apply {
				writeText(
					"""
					{t:Good Header Bad Fragment}
					{bpm:120}{bpb:4}{bpl:1}
					{audio:track.wav}
					{time:track}
					Line one,,,,
					{include:${badFragment.name}}
					""".trimIndent()
				)
			}
			val fragSongInfo = SongInfoParser(
				CachedFile(
					songWithBadFragment,
					songWithBadFragment.path,
					songWithBadFragment.name,
					Date(),
					"h2",
					listOf(tempDir.path)
				)
			).parse()
			val fragResult = AutoSyncAnalyzer.analyze(
				songInfo = fragSongInfo,
				variation = fragSongInfo.variations.first(),
				displaySettings = displaySettings,
				supportFileResolver = multiAudioResolver(emptyMap()),
				audioPcmDecoder = trackingDecoder
			)
			assertIs<AutoSyncResult.ParseErrors>(fragResult)
			assertTrue(fragResult.errors.isNotEmpty())
			assertTrue(!decoderCalled, "Decoder should not run when included fragment has parse errors")
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun testAutoSyncAnalyzerExcusesNonTimingErrorsAndBlocksPairedTagImbalance() {
		val tempDir = kotlin.io.path.createTempDirectory("auto_sync_analyzer_nontiming_test").toFile()
		try {
			val displaySettings = DisplaySettings(1, 8.0f, 80.0f, Rect(0, 0, 2000, 1000))
			val sampleRate = 22050
			val beatTimes = generateDriftingBeats(120.0, 126.0, 48)
			val durationSec = beatTimes.last() + 0.5
			val wav = File(tempDir, "track.wav")
			writeWav16Stereo(wav, sampleRate, synthesizeBeatTrack(sampleRate, durationSec, beatTimes, 0.25))
			val resolver = singleAudioResolver(wav, durationSec)

			// 1. Unknown MIDI directive + missing image + bad metadata/MIDI trigger/duplicate non-timing tags:
			//    must NOT block auto-sync, must still report warnings, and missing image must occupy a line.
			val nonTimingSong = File(tempDir, "non_timing_warnings.txt").apply {
				writeText(
					"""
					{t:Non Timing Warnings}
					{a:Artist One}
					{a:Artist Two}
					{icon:}
					{midi_song_select_trigger:1,2}
					{year:notayear}
					{bpm:120}{bpb:4}{bpl:1}{count:0}
					{audio:track.wav}
					{MyMissingMidiPreset}
					Line 1,,,,
					{image:does_not_exist.png}
					Line 3,,,,
					Line 4,,,,
					Line 5,,,,
					Line 6,,,,
					Line 7,,,,
					Line 8,,,,
					Line 9,,,,
					Line 10,,,,
					Line 11,,,,
					Line 12,,,,
					""".trimIndent()
				)
			}
			val nonTimingInfo = SongInfoParser(
				CachedFile(nonTimingSong, nonTimingSong.path, nonTimingSong.name, Date(), "h1", listOf(tempDir.path))
			).parse()
			val okResult = AutoSyncAnalyzer.analyze(
				songInfo = nonTimingInfo,
				variation = nonTimingInfo.variations.first(),
				displaySettings = displaySettings,
				supportFileResolver = resolver,
				audioPcmDecoder = WavPcmDecoder
			)
			assertIs<AutoSyncResult.Success>(okResult)
			assertTrue(
				okResult.warnings.size >= 6,
				"Expected excused duplicate artist, blank icon, bad trigger, bad year, unknown MIDI, and missing image warnings, got: ${okResult.warnings}"
			)
			val rewritten = File(tempDir, "non_timing_rewritten.txt").apply { writeText(okResult.syncedSongContent) }
			val [reparsedSong, _] = parseWithAudio(rewritten, resolver, autoSyncBpm = false)
			// 12 lines (including the missing-image line) * 4 beats = 48 beats
			assertEquals(48, extractBeatEvents(reparsedSong).size)

			// 2. Unmatched paired tag ({eoc} without {soc}): must STILL block auto-sync.
			var decoderCalled = false
			val trackingDecoder = object : AudioPcmDecoder {
				override fun decode(
					file: File,
					isCancelled: () -> Boolean,
					onFormat: (sampleRate: Int) -> Unit,
					consumer: PcmChunkConsumer
				) {
					decoderCalled = true
					WavPcmDecoder.decode(file, isCancelled, onFormat, consumer)
				}
			}
			val unpairedSong = File(tempDir, "unpaired.txt").apply {
				writeText(
					"""
					{t:Unpaired Chorus}
					{bpm:120}{bpb:4}{bpl:1}{count:0}
					{audio:track.wav}
					Line 1,,,,
					{eoc}
					Line 2,,,,
					""".trimIndent()
				)
			}
			val unpairedInfo = SongInfoParser(
				CachedFile(unpairedSong, unpairedSong.path, unpairedSong.name, Date(), "h2", listOf(tempDir.path))
			).parse()
			val blockedResult = AutoSyncAnalyzer.analyze(
				songInfo = unpairedInfo,
				variation = unpairedInfo.variations.first(),
				displaySettings = displaySettings,
				supportFileResolver = resolver,
				audioPcmDecoder = trackingDecoder
			)
			assertIs<AutoSyncResult.ParseErrors>(blockedResult)
			assertTrue(!decoderCalled, "Decoder should not run when paired tags are imbalanced")
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun testAutoSyncAnalyzerMultiVariationAndNoAudio() {
		val tempDir = kotlin.io.path.createTempDirectory("auto_sync_analyzer_var_test").toFile()
		try {
			val sampleRate = 22050
			val beatTimes = generateDriftingBeats(120.0, 128.0, 64)
			val durationSec = beatTimes.last() + 0.5
			val fullWav = File(tempDir, "band.wav")
			writeWav16Stereo(fullWav, sampleRate, synthesizeBeatTrack(sampleRate, durationSec, beatTimes, 0.25))

			val shortBeatTimes = generateDriftingBeats(120.0, 120.0, 20)
			val shortDurationSec = shortBeatTimes.last() + 0.5
			val shortWav = File(tempDir, "band_short.wav")
			writeWav16Stereo(shortWav, sampleRate, synthesizeBeatTrack(sampleRate, shortDurationSec, shortBeatTimes, 0.25))

			val lines = (1..16).joinToString("\n") { "Line $it,,,," }
			val songFile = File(tempDir, "multi_var.txt").apply {
				writeText(
					"""
					{t:Multi Var Song}
					{variations:Acoustic,FullBand,ShortBand}
					{bpm:120}{bpb:4}{bpl:1}{count:0}
					{varstart:Acoustic}
					{audio:none}
					{varend}
					{varstart:FullBand}
					{audio:band.wav}
					{varend}
					{varstart:ShortBand}
					{audio:band_short.wav}
					{varend}
					{time:track}
					$lines
					""".trimIndent()
				)
			}
			val songInfo = SongInfoParser(
				CachedFile(songFile, songFile.path, songFile.name, Date(), "h3", listOf(tempDir.path))
			).parse()
			val displaySettings = DisplaySettings(1, 8.0f, 80.0f, Rect(0, 0, 2000, 1000))
			val resolver = multiAudioResolver(
				mapOf(
					fullWav.name to (fullWav to durationSec),
					shortWav.name to (shortWav to shortDurationSec)
				)
			)

			val acousticResult = AutoSyncAnalyzer.analyze(
				songInfo = songInfo,
				variation = "Acoustic",
				displaySettings = displaySettings,
				supportFileResolver = resolver,
				audioPcmDecoder = WavPcmDecoder
			)
			assertIs<AutoSyncResult.NoAudioSynced>(acousticResult)
			assertEquals("Acoustic", acousticResult.variation)

			val fullBandResult = AutoSyncAnalyzer.analyze(
				songInfo = songInfo,
				variation = "FullBand",
				displaySettings = displaySettings,
				supportFileResolver = resolver,
				audioPcmDecoder = WavPcmDecoder
			)
			assertIs<AutoSyncResult.Success>(fullBandResult)
			assertEquals("FullBand", fullBandResult.variation)
			assertTrue(fullBandResult.warnings.isEmpty(), "Expected no warnings, got: ${fullBandResult.warnings}")
			assertTrue(fullBandResult.syncedSongContent.contains("{bpm:"))

			val shortBandResult = AutoSyncAnalyzer.analyze(
				songInfo = songInfo,
				variation = "ShortBand",
				displaySettings = displaySettings,
				supportFileResolver = resolver,
				audioPcmDecoder = WavPcmDecoder
			)
			assertIs<AutoSyncResult.Success>(shortBandResult)
			assertEquals("ShortBand", shortBandResult.variation)
			assertTrue(shortBandResult.warnings.isNotEmpty(), "Expected coverage warnings for short audio track")
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun testAutoSyncTagPerVariationOncePerFileAndXmlCache() {
		val tempDir = kotlin.io.path.createTempDirectory("auto_sync_tag_test").toFile()
		try {
			val multiVarFile = File(tempDir, "multi_var_autosync.txt").apply {
				writeText(
					"""
					{t:Auto Sync Variations}
					{variations:DrumTrack,Guitaraoke,Acoustic}
					{bpm:120}{bpb:4}{bpl:1}{count:0}
					{audio:drums.wav}{audio:guitar.wav}{audio:none}
					{varstart:DrumTrack}
					{auto_sync}
					{varend}
					{varstart:Guitaraoke}
					{autosync}
					{varend}
					Line 1,,,,
					""".trimIndent()
				)
			}
			val cachedMulti = CachedFile(multiVarFile, multiVarFile.path, multiVarFile.name, Date(), "h1", listOf(tempDir.path))
			val multiInfo = SongInfoParser(cachedMulti).parse()
			assertTrue(multiInfo.errors.isEmpty(), "Expected no parse errors, got: ${multiInfo.errors}")
			assertTrue(multiInfo.isAutoSync("DrumTrack"))
			assertTrue(multiInfo.isAutoSync("Guitaraoke"))
			assertFalse(multiInfo.isAutoSync("Acoustic"))

			// Verify XML cache round-trip preserves per-variation autoSync flag and non-blocking errors.
			val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
			val songElement = doc.createElement("song")
			multiInfo.writeToXML(doc, songElement)
			val reloaded = SongFile.readSongInfoFromAttributes(songElement, cachedMulti)
			assertNotNull(reloaded)
			assertTrue(reloaded.isAutoSync("DrumTrack"))
			assertTrue(reloaded.isAutoSync("Guitaraoke"))
			assertFalse(reloaded.isAutoSync("Acoustic"))

			// SongParser must ignore {auto_sync}/{autosync} cleanly (not report unknown MIDI directive).
			val displaySettings = DisplaySettings(0, 20f, 40f, Rect(0, 0, 1080, 1920))
			val emptyResolver = object : SupportFileResolver {
				override fun getMappedAudioFiles(filename: String): List<AudioFile> = emptyList()
				override fun getMappedImageFiles(filename: String): List<ImageFile> = emptyList()
			}
			val parser = SongParser(
				SongLoadInfo(multiInfo, "DrumTrack", ScrollingMode.Beat, displaySettings, displaySettings, noAudio = true, autoSyncBpm = false),
				emptyResolver
			)
			parser.parse().recycleGraphics()
			assertTrue(parser.errors.isEmpty(), "Expected SongParser to ignore {auto_sync}, got: ${parser.errors}")

			// Duplicate {auto_sync} outside conditional sections must fail @OncePerFile and block auto-sync.
			val dupFile = File(tempDir, "dup_autosync.txt").apply {
				writeText(
					"""
					{t:Duplicate Auto Sync}
					{bpm:120}{bpb:4}{bpl:1}{count:0}
					{auto_sync}
					{autosync}
					Line 1,,,,
					""".trimIndent()
				)
			}
			val dupInfo = SongInfoParser(
				CachedFile(dupFile, dupFile.path, dupFile.name, Date(), "h2", listOf(tempDir.path))
			).parse()
			assertTrue(dupInfo.errors.any { it.blocksAutoSync }, "Duplicate {auto_sync} should produce a blocking error")
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun testAutoSyncPreservesLeadingBarMarkerCommasAndTracksManualSectionBpm() {
		val tempDir = kotlin.io.path.createTempDirectory("auto_sync_leading_commas_test").toFile()
		try {
			val sampleRate = 22050
			val part1Beats = generateDriftingBeats(120.0, 127.0, 48)
			val part1Dur = part1Beats.last() + 0.5
			val part1Wav = File(tempDir, "part1.wav")
			writeWav16Stereo(part1Wav, sampleRate, synthesizeBeatTrack(sampleRate, part1Dur, part1Beats, 0.2))

			val part2Beats = generateDriftingBeats(110.0, 115.0, 40)
			val part2Dur = part2Beats.last() + 0.5
			val part2Wav = File(tempDir, "part2.wav")
			writeWav16Stereo(part2Wav, sampleRate, synthesizeBeatTrack(sampleRate, part2Dur, part2Beats, 0.2))

			val songFile = File(tempDir, "commas_and_beatstop.txt").apply {
				writeText(
					"""
					{t:Commas And BeatStop}
					{bpm:120}{bpb:4}{bpl:2}{count:0}
					Manual intro line
					{beatstart}
					{audio:part1.wav}
					,[G]One bar line
					,,,[C]Three bar line
					[D]Two bar line
					,,,,[Em]Four bar line
					[G]Final two bars
					{beatstop}
					Manual bridge line 1
					{bpm:110}Manual bridge line 2
					{beatstart}
					{audio:part2.wav}
					,,,[A]Three bars part 2
					[B]Two bars part 2
					,,,[E]Three bars part 2
					[A]Final two bars part 2
					{beatstop}
					Manual outro line
					""".trimIndent()
				)
			}

			val resolver = multiAudioResolver(
				mapOf(
					part1Wav.name to (part1Wav to part1Dur),
					part2Wav.name to (part2Wav to part2Dur)
				)
			)
			val [syncedSong, syncedErrors] = parseWithAudio(songFile, resolver, autoSyncBpm = true)
			assertTrue(syncedErrors.isEmpty(), "Unexpected sync warnings: $syncedErrors")
			val rewritten = syncedSong.syncedSongContent
			assertTrue(!rewritten.isNullOrBlank())

			// Ensure no `{bpm:...}` was inserted BEFORE leading `,` bar markers
			val badCommaLine = rewritten.lines().firstOrNull { Regex("""^\s*\{bpm:[^}]+\},""").containsMatchIn(it) }
			assertEquals(null, badCommaLine, "Inserted {bpm} before leading comma bar marker: $badCommaLine")

			// Round-trip verify: all Beat-mode beats match identically
			val rewrittenFile = File(tempDir, "rewritten.txt").apply { writeText(rewritten) }
			val [roundTripSong, roundTripErrors] = parseWithAudio(rewrittenFile, resolver, autoSyncBpm = false)
			assertTrue(roundTripErrors.isEmpty(), "Unexpected round-trip errors: $roundTripErrors")

			val syncedBeatMode = extractBeatModeBeats(syncedSong)
			val rtBeatMode = extractBeatModeBeats(roundTripSong)
			assertEquals(syncedBeatMode.size, rtBeatMode.size)
			for (i in syncedBeatMode.indices)
				assertEquals(syncedBeatMode[i].bpm, rtBeatMode[i].bpm, 1e-6, "BPM mismatch at beat $i")
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun testPluggableAutoSyncMatcherAndSyncableSongExtraction() {
		val tempDir = kotlin.io.path.createTempDirectory("pluggable_autosync_matcher_test").toFile()
		try {
			val sampleRate = 22050
			val beats = generateDriftingBeats(120.0, 120.0, 24)
			val durationSec = beats.last() + 0.5
			val wavFile = File(tempDir, "backing.wav")
			writeWav16Stereo(wavFile, sampleRate, synthesizeBeatTrack(sampleRate, durationSec, beats, 0.1))

			val songFile = File(tempDir, "pluggable_song.txt").apply {
				writeText(
					"""
					{t:Pluggable Test}
					{a:Test Artist}
					{bpm:120}{bpb:4}{bpl:2}{count:0}
					{audio:backing.wav}
					{c:Verse 1}
					,[G]First lyric [C]line
					{pause:1.5}
					{soc}
					[D]Chorus lyric line
					{eoc}
					""".trimIndent()
				)
			}
			val cachedFile = CachedFile(songFile, songFile.path, songFile.name, Date(), "hp", listOf(tempDir.path))
			val songInfo = SongInfoParser(cachedFile).parse()
			val displaySettings = DisplaySettings(1, 8.0f, 80.0f, Rect(0, 0, 2000, 1000))
			val resolver = singleAudioResolver(wavFile, durationSec)

			// 1. Verify SyncableSong extraction captures rich metadata and pause timing without graphics.
			val syncable = AutoSyncAnalyzer.extractSyncableSong(
				songInfo = songInfo,
				variation = songInfo.variations.first(),
				displaySettings = displaySettings,
				supportFileResolver = resolver
			)
			assertEquals("Pluggable Test", syncable.title)
			assertEquals("Test Artist", syncable.artist)
			assertEquals(1, syncable.segments.size)
			val seg = syncable.segments.single()
			assertEquals(wavFile.canonicalPath, seg.audioFile.canonicalPath)
			assertEquals(2, seg.lines.size)
			assertEquals(12, seg.totalBeats) // 1 bar (4 beats) + 2 bars (8 beats)
			assertEquals("First lyric line", seg.lines[0].lyricText)
			assertEquals(listOf("G", "C"), seg.lines[0].chords)
			assertEquals(listOf("Verse 1"), seg.lines[0].comments)
			assertFalse(seg.lines[0].inChorus)
			assertEquals(4, seg.lines[0].beatCount)
			assertEquals(0.0, seg.lines[0].precedingFixedSeconds, 1e-6)
			assertEquals("Chorus lyric line", seg.lines[1].lyricText)
			assertEquals(listOf("D"), seg.lines[1].chords)
			assertTrue(seg.lines[1].inChorus)
			assertEquals(8, seg.lines[1].beatCount)
			assertEquals(1.5, seg.lines[1].precedingFixedSeconds, 1e-6)

			val timings = seg.computeLineTimings { if (it.id == 0) 120.0 else 125.0 }
			assertEquals(0.0, timings[0].startSeconds, 1e-6)
			assertEquals(2.0, timings[0].endSeconds, 1e-6)
			assertEquals(3.5, timings[1].startSeconds, 1e-6)
			assertEquals(3.5 + 8 * (60.0 / 125.0), timings[1].endSeconds, 1e-4)

			// 2. Custom AutoSyncMatcher returning ONLY bpmByLineId works for both AutoSyncAnalyzer and SongParser.
			val customMatcher = object : AutoSyncMatcher {
				override fun match(
					song: SyncableSong,
					audioPcmDecoder: AudioPcmDecoder,
					isCancelled: () -> Boolean
				): AutoSyncMatchResult = AutoSyncMatchResult(
					bpmByLineId = mapOf(
						song.segments[0].lines[0].id to 121.5,
						song.segments[0].lines[1].id to 126.25
					)
				)
			}
			val analyzed = AutoSyncAnalyzer.analyze(
				songInfo = songInfo,
				variation = songInfo.variations.first(),
				displaySettings = displaySettings,
				supportFileResolver = resolver,
				audioPcmDecoder = WavPcmDecoder,
				autoSyncMatcher = customMatcher
			)
			assertIs<AutoSyncResult.Success>(analyzed)
			assertTrue(analyzed.syncedSongContent.contains("{bpm:121.5}"))
			assertTrue(analyzed.syncedSongContent.contains("{bpm:126.25}"))

			val liveParser = SongParser(
				SongLoadInfo(
					songInfo,
					songInfo.variations.first(),
					ScrollingMode.Beat,
					displaySettings,
					displaySettings,
					autoSyncBpm = true
				),
				resolver,
				audioPcmDecoder = WavPcmDecoder,
				autoSyncMatcher = customMatcher
			)
			val liveSong = liveParser.parse()
			val liveBeats = extractBeatEvents(liveSong)
			assertEquals(12, liveBeats.size)
			for (i in 0 until 4)
				assertEquals(121.5, liveBeats[i].bpm, 1e-6)
			for (i in 4 until 12)
				assertEquals(126.25, liveBeats[i].bpm, 1e-6)
			assertEquals(analyzed.syncedSongContent, liveSong.syncedSongContent)
			liveSong.recycleGraphics()

			// 3. Custom SegmentTempoTracker plugged into DspAutoSyncMatcher.
			val fixedTrackerMatcher = DspAutoSyncMatcher {
				SegmentTempoTracker { _, _, _ -> 123.0 }
			}
			val dspResult = AutoSyncAnalyzer.analyze(
				songInfo = songInfo,
				variation = songInfo.variations.first(),
				displaySettings = displaySettings,
				supportFileResolver = resolver,
				audioPcmDecoder = WavPcmDecoder,
				autoSyncMatcher = fixedTrackerMatcher
			)
			assertIs<AutoSyncResult.Success>(dspResult)
			assertTrue(dspResult.syncedSongContent.contains("{bpm:123}"))
		} finally {
			tempDir.deleteRecursively()
		}
	}

	private fun extractBeatModeBeats(song: com.stevenfrew.beatprompter.song.Song): List<BeatEvent> {
		val events = mutableListOf<BeatEvent>()
		var mode = ScrollingMode.Beat
		var node: LinkedEvent? = song.currentEvent
		while (node != null) {
			when (val event = node.event) {
				is com.stevenfrew.beatprompter.song.event.LineEvent -> mode = event.line.scrollMode
				is BeatEvent -> if (mode === ScrollingMode.Beat) events.add(event)
			}
			node = node.nextEvent
		}
		return events
	}

	private fun parseWithAudio(
		songFile: File,
		resolver: SupportFileResolver,
		autoSyncBpm: Boolean
	): Pair<com.stevenfrew.beatprompter.song.Song, List<com.stevenfrew.beatprompter.cache.parse.ContentParsingError>> {
		val cachedFile = CachedFile(songFile, songFile.path, songFile.name, Date(), "h1", listOf(songFile.parent ?: ""))
		val songInfo = SongInfoParser(cachedFile).parse()
		val displaySettings = DisplaySettings(1, 8.0f, 80.0f, Rect(0, 0, 2000, 1000))
		val loadInfo = SongLoadInfo(
			songInfo,
			songInfo.variations.first(),
			ScrollingMode.Beat,
			displaySettings,
			displaySettings,
			autoSyncBpm = autoSyncBpm
		)
		val parser = SongParser(loadInfo, resolver, audioPcmDecoder = WavPcmDecoder)
		return parser.parse() to parser.errors
	}

	private fun extractBeatEvents(song: com.stevenfrew.beatprompter.song.Song): List<BeatEvent> {
		val events = mutableListOf<BeatEvent>()
		var node: LinkedEvent? = song.currentEvent
		while (node != null) {
			(node.event as? BeatEvent)?.let(events::add)
			node = node.nextEvent
		}
		return events
	}

	private fun singleAudioResolver(file: File, durationSec: Double): SupportFileResolver =
		multiAudioResolver(mapOf(file.name to (file to durationSec)))

	private fun multiAudioResolver(files: Map<String, Pair<File, Double>>): SupportFileResolver =
		object : SupportFileResolver {
			override fun getMappedAudioFiles(filename: String): List<AudioFile> =
				files.entries.firstOrNull { it.key.equals(filename, ignoreCase = true) }?.value?.let { entry ->
					listOf(
						AudioFile(
							CachedFile(entry.first, entry.first.path, entry.first.name, Date(), "ah", emptyList()),
							(entry.second * 1_000_000_000.0).toLong()
						)
					)
				} ?: emptyList()

			override fun getMappedImageFiles(filename: String): List<ImageFile> = emptyList()
		}

	private fun generateDriftingBeats(startBpm: Double, endBpm: Double, totalBeats: Int): List<Double> {
		val beats = ArrayList<Double>(totalBeats)
		var t = 0.0
		for (i in 0 until totalBeats) {
			beats.add(t)
			val progress = i.toDouble() / (totalBeats - 1).coerceAtLeast(1)
			val bpm = startBpm + (endBpm - startBpm) * progress
			t += 60.0 / bpm
		}
		return beats
	}

	private fun synthesizeBeatTrack(
		sampleRate: Int,
		durationSeconds: Double,
		beatTimes: List<Double>,
		densePadLevel: Double
	): FloatArray {
		val totalSamples = (durationSeconds * sampleRate).toInt()
		val samples = FloatArray(totalSamples)

		if (densePadLevel > 0.0) {
			// Continuous dense synth chord pad (A2 + E3 + A3 + C#4)
			val freqs = doubleArrayOf(110.0, 164.81, 220.0, 277.18)
			val scale = densePadLevel / freqs.size
			for (i in 0 until totalSamples) {
				val t = i.toDouble() / sampleRate
				var v = 0.0
				for (f in freqs)
					v += sin(2.0 * PI * f * t)
				samples[i] = (v * scale).toFloat()
			}
		}

		// Percussive broadband drum transients (punchy kick + crisp hi-freq attack)
		val hitLen = (0.040 * sampleRate).toInt()
		for (beatTime in beatTimes) {
			val startSample = (beatTime * sampleRate).toInt()
			for (j in 0 until hitLen) {
				val idx = startSample + j
				if (idx !in 0 until totalSamples)
					break
				val dt = j.toDouble() / sampleRate
				val env = exp(-dt / 0.008)
				val kick = sin(2.0 * PI * (120.0 - 60.0 * (dt / 0.040)) * dt)
				val snap = sin(2.0 * PI * 1800.0 * dt) * 0.5 + sin(2.0 * PI * 3200.0 * dt) * 0.35
				val hit = (0.45 * kick + 0.35 * snap) * env
				samples[idx] = (samples[idx] + hit).toFloat().coerceIn(-1f, 1f)
			}
		}
		return samples
	}

	private fun decodeAll(file: File): Pair<Int, FloatArray> {
		var sr = 0
		val chunks = mutableListOf<FloatArray>()
		WavPcmDecoder.decode(
			file = file,
			onFormat = { sr = it },
			consumer = { buf, count -> chunks.add(buf.copyOf(count)) }
		)
		val total = chunks.sumOf { it.size }
		val out = FloatArray(total)
		var pos = 0
		for (c in chunks) {
			c.copyInto(out, pos)
			pos += c.size
		}
		return sr to out
	}

	private fun writeWav16Stereo(file: File, sampleRate: Int, mono: FloatArray) {
		val dataBytes = mono.size * 4
		val buf = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
		buf.put("RIFF".toByteArray(Charsets.US_ASCII))
		buf.putInt(36 + dataBytes)
		buf.put("WAVE".toByteArray(Charsets.US_ASCII))
		buf.put("fmt ".toByteArray(Charsets.US_ASCII))
		buf.putInt(16)
		buf.putShort(1) // PCM
		buf.putShort(2) // stereo
		buf.putInt(sampleRate)
		buf.putInt(sampleRate * 4)
		buf.putShort(4)
		buf.putShort(16)
		buf.put("data".toByteArray(Charsets.US_ASCII))
		buf.putInt(dataBytes)
		for (s in mono) {
			val v = (s.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
			buf.putShort(v)
			buf.putShort(v)
		}
		FileOutputStream(file).use { it.write(buf.array()) }
	}

	private fun writeWav32Float(file: File, sampleRate: Int, mono: FloatArray) {
		val dataBytes = mono.size * 4
		val buf = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
		buf.put("RIFF".toByteArray(Charsets.US_ASCII))
		buf.putInt(36 + dataBytes)
		buf.put("WAVE".toByteArray(Charsets.US_ASCII))
		buf.put("fmt ".toByteArray(Charsets.US_ASCII))
		buf.putInt(16)
		buf.putShort(3) // IEEE float
		buf.putShort(1) // mono
		buf.putInt(sampleRate)
		buf.putInt(sampleRate * 4)
		buf.putShort(4)
		buf.putShort(32)
		buf.put("data".toByteArray(Charsets.US_ASCII))
		buf.putInt(dataBytes)
		for (s in mono)
			buf.putFloat(s)
		FileOutputStream(file).use { it.write(buf.array()) }
	}
}
