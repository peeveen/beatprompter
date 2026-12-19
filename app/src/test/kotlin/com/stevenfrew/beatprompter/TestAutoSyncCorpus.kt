package com.stevenfrew.beatprompter

import android.util.Size
import com.stevenfrew.beatprompter.audio.tempo.AudioPcmDecoder
import com.stevenfrew.beatprompter.audio.tempo.AutoSyncAnalyzer
import com.stevenfrew.beatprompter.audio.tempo.AutoSyncMatchResult
import com.stevenfrew.beatprompter.audio.tempo.AutoSyncMatcher
import com.stevenfrew.beatprompter.audio.tempo.AutoSyncResult
import com.stevenfrew.beatprompter.audio.tempo.DspAutoSyncMatcher
import com.stevenfrew.beatprompter.audio.tempo.OnsetProfile
import com.stevenfrew.beatprompter.audio.tempo.SpectralFluxOnsetDetector
import com.stevenfrew.beatprompter.audio.tempo.SyncableSong
import com.stevenfrew.beatprompter.audio.tempo.WavPcmDecoder
import com.stevenfrew.beatprompter.autosync.ProcessAutoSyncMatcher
import com.stevenfrew.beatprompter.cache.AudioFile
import com.stevenfrew.beatprompter.cache.Cache
import com.stevenfrew.beatprompter.cache.CachedCloudCollection
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.ImageFile
import com.stevenfrew.beatprompter.cache.SongFile
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.cache.parse.FragmentFileParser
import com.stevenfrew.beatprompter.cache.parse.InvalidBeatPrompterFileException
import com.stevenfrew.beatprompter.cache.parse.MidiAliasFileParser
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import com.stevenfrew.beatprompter.cache.parse.SongParser
import com.stevenfrew.beatprompter.cache.parse.SupportFileResolver
import com.stevenfrew.beatprompter.cache.parse.tag.song.AudioTag
import com.stevenfrew.beatprompter.graphics.DisplaySettings
import com.stevenfrew.beatprompter.graphics.Rect
import com.stevenfrew.beatprompter.mock.MockPreferences
import com.stevenfrew.beatprompter.song.ScrollingMode
import com.stevenfrew.beatprompter.song.Song
import com.stevenfrew.beatprompter.song.event.AudioEvent
import com.stevenfrew.beatprompter.song.event.BeatEvent
import com.stevenfrew.beatprompter.song.event.LineEvent
import com.stevenfrew.beatprompter.song.event.LinkedEvent
import com.stevenfrew.beatprompter.song.load.SongLoadInfo
import com.stevenfrew.beatprompter.util.Utils
import com.stevenfrew.beatprompter.util.normalize
import org.junit.Assume.assumeTrue
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Opt-in batch runner for exercising auto-sync across a local folder of WAV-backed songs (such as
 * a private library of commercial tracks kept outside this git repository).
 *
 * Skipped automatically during normal `./gradlew :app:testDebugUnitTest` runs unless configured:
 * - Add `autoSyncCorpusDir=C:/path/to/songs` to `local.properties` (gitignored) and run this test
 *   directly (e.g. from Android Studio or `--tests com.stevenfrew.beatprompter.TestAutoSyncCorpus`), OR
 * - Pass `-PautoSyncCorpusDir=C:/path/to/songs` on the Gradle command line, OR
 * - Set environment variable `BEATPROMPTER_CORPUS_DIR`.
 *
 * Optional properties (in `local.properties` or `-P`; directories may list multiple paths separated
 * by `;` on Windows / `:` on Unix):
 * - `autoSyncCorpusAudioDir`: separate folder(s) containing `.wav` audio files (also scanned inside
 *   `autoSyncCorpusDir` automatically).
 * - `autoSyncCorpusFragmentsDir`: separate folder(s) containing `{fragment}` files (also scanned
 *   inside `autoSyncCorpusDir` automatically).
 * - `autoSyncCorpusMidiAliasesDir`: separate folder(s) containing `{midi_aliases}` files (also
 *   scanned inside `autoSyncCorpusDir` and `autoSyncCorpusFragmentsDir` automatically).
 * - `autoSyncCorpusFilter`: case-insensitive substring filter on song filenames.
 * - `autoSyncCorpusUser`: value for `[[user]]` / `{userstart:...}`.
 * - `autoSyncCorpusWriteOutput`: `true` to write rewritten `.txt` files into
 *   `app/build/reports/auto-sync-corpus/rewritten/`.
 * - `autoSyncCorpusDumpRequests`: `true` to write `AutoSyncProcessRequest` JSON files into
 *   `app/build/reports/auto-sync-corpus/requests/` for standalone C#/Claude Code debugging.
 * - `autoSyncMatcherCommand`: optional external CLI command (e.g.
 *   `dotnet run --project tools/AutoSyncAgent -- sync`) to run instead of [DspAutoSyncMatcher].
 */
class TestAutoSyncCorpus {
	init {
		TestUtils.init()
	}

	private data class EntryReport(
		val relativePath: String,
		val variation: String,
		val status: String,
		val authoredBpm: Double,
		val minBpm: Double?,
		val maxBpm: Double?,
		val bpmChanges: Int,
		val medianPhaseErrMs: Double?,
		val p90PhaseErrMs: Double?,
		val warningCount: Int,
		val details: String
	)

	@Test
	fun runAutoSyncCorpus() {
		val dirPath = System.getProperty("autoSyncCorpusDir")
			?.takeIf { it.isNotBlank() }
			?: System.getenv("BEATPROMPTER_CORPUS_DIR")?.takeIf { it.isNotBlank() }

		assumeTrue(
			"Skipping TestAutoSyncCorpus: set autoSyncCorpusDir (local.properties / -P) or BEATPROMPTER_CORPUS_DIR to run.",
			dirPath != null
		)

		val corpusDir = File(dirPath!!)
		require(corpusDir.isDirectory) { "autoSyncCorpusDir does not exist or is not a directory: ${corpusDir.absolutePath}" }

		val audioDirs = parseDirectories(
			System.getProperty("autoSyncCorpusAudioDir") ?: System.getenv("BEATPROMPTER_CORPUS_AUDIO_DIR")
		)
		val fragmentDirs = parseDirectories(
			System.getProperty("autoSyncCorpusFragmentsDir") ?: System.getenv("BEATPROMPTER_CORPUS_FRAGMENTS_DIR")
		)
		val midiAliasDirs = parseDirectories(
			System.getProperty("autoSyncCorpusMidiAliasesDir") ?: System.getenv("BEATPROMPTER_CORPUS_MIDI_ALIASES_DIR")
		)
		val filenameFilter = System.getProperty("autoSyncCorpusFilter")?.takeIf { it.isNotBlank() }
		val userName = System.getProperty("autoSyncCorpusUser").orEmpty()
		val writeOutput = System.getProperty("autoSyncCorpusWriteOutput")?.equals("true", ignoreCase = true) == true
		val dumpRequests = System.getProperty("autoSyncCorpusDumpRequests")?.equals("true", ignoreCase = true) == true
		val ignoreParseErrors = System.getProperty("autoSyncCorpusIgnoreParseErrors")?.equals("true", ignoreCase = true) == true
		val matcherCommand = System.getProperty("autoSyncMatcherCommand")?.takeIf { it.isNotBlank() }
			?: System.getenv("BEATPROMPTER_AUTO_SYNC_MATCHER_COMMAND")?.takeIf { it.isNotBlank() }
		val autoSyncMatcher: AutoSyncMatcher = if (matcherCommand != null)
			ProcessAutoSyncMatcher(matcherCommand, workingDirectory = resolveRepoRoot())
		else
			DspAutoSyncMatcher.Default

		val previousCloudItems = Cache.cachedCloudItems
		val previousPrefs = BeatPrompter.preferences
		val tempDir = kotlin.io.path.createTempDirectory("auto_sync_corpus_roundtrip").toFile()

		try {
			if (userName.isNotEmpty())
				BeatPrompter.preferences = MockPreferences(userName = userName)

			val wavFiles = mutableMapOf<String, File>()
			val imageFiles = mutableMapOf<String, File>()
			val collection = CachedCloudCollection()
			val defaultAliasesFile = listOf(
				File("src/main/assets/default_midi_aliases.txt"),
				File("app/src/main/assets/default_midi_aliases.txt")
			).firstOrNull { it.isFile }
			if (defaultAliasesFile != null)
				collection.add(
					MidiAliasFileParser(
						toCachedFile(defaultAliasesFile, defaultAliasesFile.parentFile ?: defaultAliasesFile)
					).parse()
				)

			var fragmentCount = 0
			var midiAliasCount = 0
			val songCandidates = mutableListOf<File>()

			// 1. Index WAVs from dedicated audio folder(s) + song folder
			for (dir in (audioDirs + corpusDir).distinctBy { it.canonicalPath })
				for (file in dir.walkTopDown().filter { it.isFile }.sortedBy { it.path })
					if (file.extension.equals("wav", ignoreCase = true))
						wavFiles.putIfAbsent(file.name.normalize(), file)

			// 2. Index fragments, MIDI alias files, and images from dedicated fragment folder(s) + song folder
			val registeredTextPaths = mutableSetOf<String>()
			fun indexSupportTextFile(file: File, rootDir: File): Boolean {
				val canonical = file.canonicalPath
				if (!registeredTextPaths.add(canonical))
					return true
				val cached = toCachedFile(file, rootDir)
				val parsedFragment = try {
					FragmentFileParser(cached).parse()
				} catch (_: InvalidBeatPrompterFileException) {
					null
				}
				if (parsedFragment != null) {
					collection.add(parsedFragment)
					fragmentCount++
					return true
				}
				val parsedMidi = try {
					MidiAliasFileParser(cached).parse()
				} catch (_: InvalidBeatPrompterFileException) {
					null
				}
				if (parsedMidi != null) {
					collection.add(parsedMidi)
					midiAliasCount++
					return true
				}
				return false
			}

			for (dir in (fragmentDirs + midiAliasDirs).distinctBy { it.canonicalPath }) {
				for (file in dir.walkTopDown().filter { it.isFile }.sortedBy { it.path }) {
					val ext = file.extension.lowercase(Locale.ROOT)
					if (ext in IMAGE_EXTENSIONS)
						imageFiles.putIfAbsent(file.name.normalize(), file)
					else if (isCandidateTextFile(file, ext))
						indexSupportTextFile(file, dir)
				}
			}

			for (file in corpusDir.walkTopDown().filter { it.isFile }.sortedBy { it.path }) {
				val ext = file.extension.lowercase(Locale.ROOT)
				if (ext in IMAGE_EXTENSIONS)
					imageFiles.putIfAbsent(file.name.normalize(), file)
				else if (isCandidateTextFile(file, ext) && !indexSupportTextFile(file, corpusDir))
					songCandidates.add(file)
			}
			Cache.cachedCloudItems = collection

			val wavDurationCache = mutableMapOf<File, Long>()
			val onsetProfileCache = mutableMapOf<File, OnsetProfile>()
			val resolver = object : SupportFileResolver {
				override fun getMappedAudioFiles(filename: String): List<AudioFile> {
					val normalized = filename.normalize()
					val wav = wavFiles[normalized]
						?: wavFiles[Utils.makeSafeFilename(normalized).normalize()]
						?: return emptyList()
					val durationNano = wavDurationCache.getOrPut(wav) { readWavDurationNanos(wav) }
					return listOf(AudioFile(toCachedFile(wav, corpusDir), durationNano))
				}

				override fun getMappedImageFiles(filename: String): List<ImageFile> =
					imageFiles[filename.normalize()]?.let { img ->
						listOf(ImageFile(toCachedFile(img, corpusDir), Size(100, 100)))
					} ?: emptyList()
			}

			val displaySettings = DisplaySettings(1, 8.0f, 80.0f, Rect(0, 0, 2000, 1000))
			val reports = mutableListOf<EntryReport>()
			val roundTripFailures = mutableListOf<String>()

			val reportDir = resolveReportDir().apply { mkdirs() }
			val rewrittenDir = File(reportDir, "rewritten").apply {
				if (writeOutput) {
					deleteRecursively()
					mkdirs()
				}
			}
			val requestsDir = File(reportDir, "requests").apply {
				if (dumpRequests) {
					deleteRecursively()
					mkdirs()
				}
			}

			for (file in songCandidates) {
				if (filenameFilter != null && !file.name.contains(filenameFilter, ignoreCase = true))
					continue
				val songInfo = try {
					SongInfoParser(toCachedFile(file, corpusDir)).parse()
				} catch (_: InvalidBeatPrompterFileException) {
					continue
				} catch (e: Exception) {
					reports.add(
						EntryReport(
							relativePath = file.relativeTo(corpusDir).path,
							variation = "-",
							status = "EXCEPTION",
							authoredBpm = 0.0,
							minBpm = null,
							maxBpm = null,
							bpmChanges = 0,
							medianPhaseErrMs = null,
							p90PhaseErrMs = null,
							warningCount = 0,
							details = e.message ?: e.toString()
						)
					)
					continue
				}

				val audioVariations = songInfo.variations.filter { variation ->
					songInfo.getAudioFiles(variation).any { !AudioTag.isNoneFilename(it) }
				}
				if (audioVariations.isEmpty())
					continue

				val relPath = file.relativeTo(corpusDir).path
				for (variation in audioVariations) {
					val authoredBpm = songInfo.getBpm(variation)
					val report = evaluateVariation(
						relPath = relPath,
						songFile = file,
						songInfo = songInfo,
						variation = variation,
						authoredBpm = authoredBpm,
						displaySettings = displaySettings,
						resolver = resolver,
						wavFiles = wavFiles,
						onsetProfileCache = onsetProfileCache,
						tempDir = tempDir,
						rewrittenDir = if (writeOutput) rewrittenDir else null,
						requestsDir = if (dumpRequests) requestsDir else null,
						ignoreParseErrors = ignoreParseErrors,
						autoSyncMatcher = autoSyncMatcher,
						roundTripFailures = roundTripFailures
					)
					reports.add(report)
				}
			}

			writeReports(
				reportDir = reportDir,
				corpusDir = corpusDir,
				audioDirs = audioDirs,
				fragmentDirs = fragmentDirs,
				midiAliasDirs = midiAliasDirs,
				wavCount = wavFiles.size,
				fragmentCount = fragmentCount,
				midiAliasCount = midiAliasCount,
				reports = reports
			)
			assertEquals(
				0,
				roundTripFailures.size,
				"Round-trip verification failed for ${roundTripFailures.size} item(s):\n${roundTripFailures.joinToString("\n")}"
			)
		} finally {
			Cache.cachedCloudItems = previousCloudItems
			BeatPrompter.preferences = previousPrefs
			tempDir.deleteRecursively()
		}
	}

	private fun evaluateVariation(
		relPath: String,
		songFile: File,
		songInfo: SongFile,
		variation: String,
		authoredBpm: Double,
		displaySettings: DisplaySettings,
		resolver: SupportFileResolver,
		wavFiles: Map<String, File>,
		onsetProfileCache: MutableMap<File, OnsetProfile>,
		tempDir: File,
		rewrittenDir: File?,
		requestsDir: File?,
		ignoreParseErrors: Boolean,
		autoSyncMatcher: AutoSyncMatcher,
		roundTripFailures: MutableList<String>
	): EntryReport = try {
		val safeBase = "${songFile.nameWithoutExtension}_$variation".replace(Regex("[^A-Za-z0-9._-]"), "_")
		var cachedMatchResult: AutoSyncMatchResult? = null
		val variationMatcher = object : AutoSyncMatcher {
			override fun match(
				song: SyncableSong,
				audioPcmDecoder: AudioPcmDecoder,
				isCancelled: () -> Boolean
			): AutoSyncMatchResult {
				cachedMatchResult?.let { return it }
				if (requestsDir != null) {
					val [req, _] = ProcessAutoSyncMatcher.buildRequest(song, audioPcmDecoder, isCancelled)
					File(requestsDir, "$safeBase.sync-request.json").writeText(ProcessAutoSyncMatcher.toPrettyJson(req))
				}
				return autoSyncMatcher.match(song, audioPcmDecoder, isCancelled).also {
					cachedMatchResult = it
				}
			}
		}

		val result = if (ignoreParseErrors) {
			val parser = SongParser(
				SongLoadInfo(
					songInfo,
					variation,
					ScrollingMode.Beat,
					displaySettings,
					displaySettings,
					autoSyncBpm = true
				),
				resolver,
				audioPcmDecoder = WavPcmDecoder,
				autoSyncMatcher = variationMatcher
			)
			val song = parser.parse()
			val content = try {
				song.syncedSongContent
			} finally {
				song.recycleGraphics()
			}
			if (content != null)
				AutoSyncResult.Success(variation, content, parser.errors.distinct())
			else
				AutoSyncResult.NoAudioSynced(variation)
		} else {
			AutoSyncAnalyzer.analyze(
				songInfo = songInfo,
				variation = variation,
				displaySettings = displaySettings,
				supportFileResolver = resolver,
				audioPcmDecoder = WavPcmDecoder,
				autoSyncMatcher = variationMatcher
			)
		}
		when (result) {
			is AutoSyncResult.ParseErrors -> EntryReport(
				relativePath = relPath,
				variation = variation,
				status = "PARSE_ERRORS",
				authoredBpm = authoredBpm,
				minBpm = null,
				maxBpm = null,
				bpmChanges = 0,
				medianPhaseErrMs = null,
				p90PhaseErrMs = null,
				warningCount = result.errors.size,
				details = result.errors.joinToString(" | ")
			)

			is AutoSyncResult.NoAudioSynced -> EntryReport(
				relativePath = relPath,
				variation = variation,
				status = "NO_AUDIO_SYNCED",
				authoredBpm = authoredBpm,
				minBpm = null,
				maxBpm = null,
				bpmChanges = 0,
				medianPhaseErrMs = null,
				p90PhaseErrMs = null,
				warningCount = 0,
				details = ""
			)

			is AutoSyncResult.Success -> {
				val syncedSong = parseAutoSyncedSong(songInfo, variation, displaySettings, resolver, variationMatcher)
				val syncedBeats = extractBeatModeBeats(syncedSong)
				val audioStarts = extractAudioStarts(syncedSong)
				syncedSong.recycleGraphics()

				val rewrittenFile = File(tempDir, "$safeBase.txt").apply { writeText(result.syncedSongContent) }
				val rewrittenInfo = SongInfoParser(toCachedFile(rewrittenFile, tempDir)).parse()
				val roundTripParser = SongParser(
					SongLoadInfo(
						rewrittenInfo,
						variation,
						ScrollingMode.Beat,
						displaySettings,
						displaySettings,
						autoSyncBpm = false
					),
					resolver,
					audioPcmDecoder = WavPcmDecoder
				)
				val roundTripSong = roundTripParser.parse()
				val roundTripBeats = extractBeatModeBeats(roundTripSong)
				roundTripSong.recycleGraphics()

				val rtMismatch = findRoundTripMismatch(
					syncedBeats,
					roundTripBeats,
					if (ignoreParseErrors) emptyList() else roundTripParser.errors
				)
				if (rtMismatch != null)
					roundTripFailures.add("$relPath [$variation]: $rtMismatch")

				if (rewrittenDir != null)
					File(rewrittenDir, "$safeBase.txt").writeText(result.syncedSongContent)

				val bpms = syncedBeats.map { it.bpm }.filter { it > 0.0 }
				val bpmChanges = countBpmChanges(bpms)
				val [medianErrMs, p90ErrMs] = computePhaseErrorsMs(
					syncedBeats,
					audioStarts,
					wavFiles,
					onsetProfileCache
				)

				val status = when {
					rtMismatch != null -> "ROUND_TRIP_FAIL"
					result.warnings.isNotEmpty() -> "WARNINGS"
					else -> "OK"
				}
				val details = buildList {
					if (rtMismatch != null)
						add("ROUND_TRIP: $rtMismatch")
					result.warnings.forEach { add(formatErrorForReport(it.toString())) }
				}.joinToString(" | ")

				EntryReport(
					relativePath = relPath,
					variation = variation,
					status = status,
					authoredBpm = authoredBpm,
					minBpm = bpms.minOrNull(),
					maxBpm = bpms.maxOrNull(),
					bpmChanges = bpmChanges,
					medianPhaseErrMs = medianErrMs,
					p90PhaseErrMs = p90ErrMs,
					warningCount = result.warnings.size,
					details = details
				)
			}
		}
	} catch (e: Exception) {
		roundTripFailures.add("$relPath [$variation]: ${e.message ?: e}")
		EntryReport(
			relativePath = relPath,
			variation = variation,
			status = "EXCEPTION",
			authoredBpm = authoredBpm,
			minBpm = null,
			maxBpm = null,
			bpmChanges = 0,
			medianPhaseErrMs = null,
			p90PhaseErrMs = null,
			warningCount = 0,
			details = e.message ?: e.toString()
		)
	}

	private fun resolveRepoRoot(): File =
		File(".").canonicalFile.let { cwd -> if (cwd.name == "app") cwd.parentFile else cwd }

	private fun parseAutoSyncedSong(
		songInfo: SongFile,
		variation: String,
		displaySettings: DisplaySettings,
		resolver: SupportFileResolver,
		autoSyncMatcher: AutoSyncMatcher
	): Song = SongParser(
		SongLoadInfo(
			songInfo,
			variation,
			ScrollingMode.Beat,
			displaySettings,
			displaySettings,
			autoSyncBpm = true
		),
		resolver,
		audioPcmDecoder = WavPcmDecoder,
		autoSyncMatcher = autoSyncMatcher
	).parse()

	private fun extractBeatModeBeats(song: Song): List<BeatEvent> {
		val events = mutableListOf<BeatEvent>()
		var currentMode = ScrollingMode.Beat
		var node: LinkedEvent? = song.currentEvent
		while (node != null) {
			when (val event = node.event) {
				is LineEvent -> currentMode = event.line.scrollMode
				is BeatEvent -> if (currentMode === ScrollingMode.Beat) events.add(event)
			}
			node = node.nextEvent
		}
		return events
	}

	private fun extractAudioStarts(song: Song): List<Pair<Long, File>> {
		val starts = mutableListOf<Pair<Long, File>>()
		var node: LinkedEvent? = song.currentEvent
		while (node != null) {
			val event = node.event
			if (event is AudioEvent)
				starts.add(event.eventTime to event.audioFile.file)
			node = node.nextEvent
		}
		return starts
	}

	private fun findRoundTripMismatch(
		syncedBeats: List<BeatEvent>,
		roundTripBeats: List<BeatEvent>,
		roundTripErrors: List<ContentParsingError>
	): String? {
		val blockingErrors = roundTripErrors.filter { it.blocksAutoSync }
		if (blockingErrors.isNotEmpty())
			return "round-trip parse errors: $blockingErrors"
		if (syncedBeats.size != roundTripBeats.size)
			return "beat count ${syncedBeats.size} != ${roundTripBeats.size}"
		for (i in syncedBeats.indices) {
			if (abs(syncedBeats[i].bpm - roundTripBeats[i].bpm) > 1e-6)
				return "beat $i BPM ${syncedBeats[i].bpm} != ${roundTripBeats[i].bpm}"
			// Compare beat-to-beat delta within contiguous beat sections (absolute time may shift
			// across intermediate manual {beatstop} sections whose unused BeatEvents carry prior BPM).
			if (i > 0) {
				val syncedDelta = syncedBeats[i].eventTime - syncedBeats[i - 1].eventTime
				val rtDelta = roundTripBeats[i].eventTime - roundTripBeats[i - 1].eventTime
				val expectedBeatNano = Utils.nanosecondsPerBeat(syncedBeats[i - 1].bpm)
				if (abs(syncedDelta - expectedBeatNano) <= 2_000_000L && syncedDelta != rtDelta)
					return "beat $i delta $syncedDelta != $rtDelta"
			}
		}
		return null
	}

	private fun countBpmChanges(bpms: List<Double>): Int {
		var changes = 0
		var last: Double? = null
		for (bpm in bpms) {
			if (last != null && abs(bpm - last) >= 0.005)
				changes++
			last = bpm
		}
		return changes
	}

	private fun computePhaseErrorsMs(
		beats: List<BeatEvent>,
		audioStarts: List<Pair<Long, File>>,
		@Suppress("UNUSED_PARAMETER") wavFiles: Map<String, File>,
		onsetProfileCache: MutableMap<File, OnsetProfile>
	): Pair<Double?, Double?> {
		if (audioStarts.isEmpty() || beats.isEmpty())
			return null to null
		val sortedStarts = audioStarts.sortedBy { it.first }
		val errorsMs = mutableListOf<Double>()
		var audioIdx = 0
		for (beat in beats) {
			while (audioIdx + 1 < sortedStarts.size && sortedStarts[audioIdx + 1].first <= beat.eventTime)
				audioIdx++
			val [audioStartNano, wav] = sortedStarts[audioIdx]
			if (beat.eventTime < audioStartNano)
				continue
			val profile = onsetProfileCache.getOrPut(wav) { SpectralFluxOnsetDetector.detect(wav, WavPcmDecoder) }
			if (profile.onsets.isEmpty())
				continue
			val elapsedSec = (beat.eventTime - audioStartNano) / 1_000_000_000.0
			if (elapsedSec < 0.0 || elapsedSec > profile.durationSeconds)
				continue
			errorsMs.add(nearestOnsetDistanceSeconds(profile.onsets, elapsedSec) * 1000.0)
		}
		if (errorsMs.isEmpty())
			return null to null
		errorsMs.sort()
		val median = errorsMs[errorsMs.size / 2]
		val p90 = errorsMs[((errorsMs.size - 1) * 0.9).toInt()]
		return median to p90
	}

	private fun nearestOnsetDistanceSeconds(
		onsets: List<com.stevenfrew.beatprompter.audio.tempo.Onset>,
		t: Double
	): Double {
		var low = 0
		var high = onsets.size
		while (low < high) {
			val mid = (low + high) ushr 1
			if (onsets[mid].timeSeconds < t) low = mid + 1 else high = mid
		}
		var best = Double.MAX_VALUE
		if (low < onsets.size)
			best = minOf(best, abs(onsets[low].timeSeconds - t))
		if (low > 0)
			best = minOf(best, abs(onsets[low - 1].timeSeconds - t))
		return best
	}

	private fun writeReports(
		reportDir: File,
		corpusDir: File,
		audioDirs: List<File>,
		fragmentDirs: List<File>,
		midiAliasDirs: List<File>,
		wavCount: Int,
		fragmentCount: Int,
		midiAliasCount: Int,
		reports: List<EntryReport>
	) {
		val tsvFile = File(reportDir, "report.tsv")
		tsvFile.writeText(
			buildString {
				appendLine("song\tvariation\tstatus\tauthoredBpm\tminBpm\tmaxBpm\tbpmChanges\tmedianErrMs\tp90ErrMs\twarnings\tdetails")
				for (r in reports) {
					appendLine(
						listOf(
							r.relativePath,
							r.variation,
							r.status,
							formatOpt(r.authoredBpm),
							formatOpt(r.minBpm),
							formatOpt(r.maxBpm),
							r.bpmChanges.toString(),
							formatOpt(r.medianPhaseErrMs),
							formatOpt(r.p90PhaseErrMs),
							r.warningCount.toString(),
							r.details.replace('\t', ' ').replace('\n', ' ')
						).joinToString("\t")
					)
				}
			}
		)

		val counts = reports.groupingBy { it.status }.eachCount()
		val summary = buildString {
			appendLine("Auto-Sync Corpus Report")
			appendLine("Songs dir: ${corpusDir.absolutePath}")
			if (audioDirs.isNotEmpty())
				appendLine("Audio dir(s): ${audioDirs.joinToString("; ") { it.absolutePath }}")
			if (fragmentDirs.isNotEmpty())
				appendLine("Fragments dir(s): ${fragmentDirs.joinToString("; ") { it.absolutePath }}")
			if (midiAliasDirs.isNotEmpty())
				appendLine("MIDI aliases dir(s): ${midiAliasDirs.joinToString("; ") { it.absolutePath }}")
			appendLine("Indexed: $wavCount WAV(s), $fragmentCount fragment(s), $midiAliasCount MIDI alias file(s)")
			appendLine("Evaluated: ${reports.size} song variation(s)")
			for ((status, count) in counts.entries.sortedBy { it.key })
				appendLine("  $status: $count")
			appendLine()
			appendLine(
				String.format(
					Locale.ROOT,
					"%-42s %-14s %-15s %8s %15s %5s %8s %8s",
					"Song", "Variation", "Status", "AuthBPM", "SyncedRange", "Edits", "MedMs", "P90Ms"
				)
			)
			appendLine("-".repeat(122))
			for (r in reports) {
				val range = if (r.minBpm != null && r.maxBpm != null)
					String.format(Locale.ROOT, "%.2f-%.2f", r.minBpm, r.maxBpm)
				else
					"-"
				appendLine(
					String.format(
						Locale.ROOT,
						"%-42s %-14s %-15s %8s %15s %5d %8s %8s",
						r.relativePath.take(42),
						r.variation.take(14),
						r.status,
						formatOpt(r.authoredBpm),
						range,
						r.bpmChanges,
						formatOpt(r.medianPhaseErrMs),
						formatOpt(r.p90PhaseErrMs)
					)
				)
			}
			val nonOk = reports.filter { it.details.isNotBlank() }
			if (nonOk.isNotEmpty()) {
				appendLine()
				appendLine("Warnings / Errors:")
				for (r in nonOk)
					appendLine("  ${r.relativePath} [${r.variation}] (${r.status}): ${r.details}")
			}
		}

		val txtFile = File(reportDir, "report.txt")
		txtFile.writeText(summary)
		println(summary)
		println("Full reports written to:\n  ${txtFile.absolutePath}\n  ${tsvFile.absolutePath}")
	}

	private fun formatErrorForReport(raw: String): String = raw
		.replace(R.string.auto_sync_unsynced_lines.toString(), "unsynced_lines")
		.replace(R.string.auto_sync_song_longer_than_audio.toString(), "song_longer_than_audio")
		.replace(R.string.auto_sync_leftover_audio_beats.toString(), "leftover_audio_beats")

	private fun formatOpt(value: Double?): String =
		if (value == null || value == 0.0) "-" else String.format(Locale.ROOT, "%.2f", value)

	private fun resolveReportDir(): File {
		val appBuild = File("build")
		return if (appBuild.isDirectory)
			File(appBuild, "reports/auto-sync-corpus")
		else
			File("app/build/reports/auto-sync-corpus")
	}

	private fun toCachedFile(file: File, rootDir: File): CachedFile {
		val relParent = file.parentFile?.relativeToOrNull(rootDir)?.path
		val parents = if (relParent.isNullOrEmpty()) emptyList() else relParent.split(File.separatorChar)
		return CachedFile(file, file.absolutePath, file.name, Date(file.lastModified()), "corpus", parents)
	}

	private fun readWavDurationNanos(file: File): Long = RandomAccessFile(file, "r").use { raf ->
		val header = ByteArray(12)
		if (raf.read(header) < 12)
			return 0L
		var byteRate = 0L
		var dataSize = 0L
		val chunkHeader = ByteArray(8)
		while (raf.filePointer + 8 <= raf.length()) {
			if (raf.read(chunkHeader) < 8)
				break
			val id = String(chunkHeader, 0, 4, Charsets.US_ASCII)
			val size = ByteBuffer.wrap(chunkHeader, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
			when (id) {
				"fmt " -> {
					val fmt = ByteArray(minOf(size, 16L).toInt())
					raf.readFully(fmt)
					if (fmt.size >= 12)
						byteRate = ByteBuffer.wrap(fmt, 8, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
					if (size > fmt.size)
						raf.seek(raf.filePointer + (size - fmt.size))
				}
				"data" -> {
					dataSize = size
					break
				}
				else -> raf.seek(raf.filePointer + size)
			}
			if (size % 2L == 1L && raf.filePointer < raf.length())
				raf.seek(raf.filePointer + 1)
		}
		if (byteRate > 0L && dataSize > 0L)
			((dataSize.toDouble() / byteRate.toDouble()) * 1_000_000_000.0).toLong()
		else
			0L
	}

	private fun parseDirectories(raw: String?): List<File> =
		raw?.split(File.pathSeparatorChar)
			?.map { it.trim() }
			?.filter { it.isNotEmpty() }
			?.map { path ->
				File(path).also { dir ->
					require(dir.isDirectory) { "Corpus directory does not exist or is not a directory: ${dir.absolutePath}" }
				}
			}
			?: emptyList()

	private fun isCandidateTextFile(file: File, lowerExtension: String): Boolean =
		lowerExtension !in BINARY_EXTENSIONS && file.length() in 1..MAX_TEXT_FILE_BYTES

	companion object {
		private const val MAX_TEXT_FILE_BYTES = 2L * 1024L * 1024L
		private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
		private val BINARY_EXTENSIONS = IMAGE_EXTENSIONS + setOf(
			"wav", "mp3", "m4a", "aac", "ogg", "flac", "wma", "aif", "aiff", "opus",
			"pdf", "zip", "7z", "rar", "gz", "tar", "apk", "jar", "exe", "dll",
			"doc", "docx", "xls", "xlsx", "mp4", "mov", "avi", "mkv", "mid", "midi"
		)
	}
}
