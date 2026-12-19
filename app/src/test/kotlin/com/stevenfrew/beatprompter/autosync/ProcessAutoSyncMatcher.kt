package com.stevenfrew.beatprompter.autosync

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.stevenfrew.beatprompter.audio.tempo.AudioPcmDecoder
import com.stevenfrew.beatprompter.audio.tempo.AutoSyncMatchResult
import com.stevenfrew.beatprompter.audio.tempo.AutoSyncMatcher
import com.stevenfrew.beatprompter.audio.tempo.DspAutoSyncMatcher
import com.stevenfrew.beatprompter.audio.tempo.SegmentAudioMetrics
import com.stevenfrew.beatprompter.audio.tempo.SpectralFluxOnsetDetector
import com.stevenfrew.beatprompter.audio.tempo.SyncableSong
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.song.load.SongLoadCancelledException
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * [AutoSyncMatcher] that delegates tempo matching to an external CLI process (such as the C#
 * `tools/AutoSyncAgent` project) via UTF-8 JSON over `stdin` / `stdout`.
 */
class ProcessAutoSyncMatcher(
	private val command: List<String>,
	private val workingDirectory: File? = null,
	private val includeDspBaseline: Boolean = true,
	private val timeoutSeconds: Long = 300L
) : AutoSyncMatcher {
	constructor(
		commandLine: String,
		workingDirectory: File? = null,
		includeDspBaseline: Boolean = true,
		timeoutSeconds: Long = 300L
	) : this(parseCommandLine(commandLine), workingDirectory, includeDspBaseline, timeoutSeconds)

	override fun match(
		song: SyncableSong,
		audioPcmDecoder: AudioPcmDecoder,
		isCancelled: () -> Boolean
	): AutoSyncMatchResult {
		if (song.segments.isEmpty())
			return AutoSyncMatchResult.Empty

		val [request, segmentMetrics] = buildRequest(song, audioPcmDecoder, isCancelled, includeDspBaseline)
		val requestJson = GSON.toJson(request)

		val pb = ProcessBuilder(command).apply {
			if (workingDirectory != null)
				directory(workingDirectory)
		}
		val process = pb.start()

		val stdoutBuilder = StringBuilder()
		val stderrBuilder = StringBuilder()
		val stdoutThread = Thread {
			process.inputStream.bufferedReader(Charsets.UTF_8).use { stdoutBuilder.append(it.readText()) }
		}.apply { start() }
		val stderrThread = Thread {
			process.errorStream.bufferedReader(Charsets.UTF_8).use { stderrBuilder.append(it.readText()) }
		}.apply { start() }

		try {
			process.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(requestJson) }
		} catch (_: java.io.IOException) {
			// Child may have exited before reading all of stdin; report its exit code & stderr below.
		}

		val deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds)
		while (!process.waitFor(100, TimeUnit.MILLISECONDS)) {
			if (isCancelled()) {
				process.destroyForcibly()
				throw SongLoadCancelledException()
			}
			if (System.nanoTime() > deadlineNanos) {
				process.destroyForcibly()
				error("External auto-sync matcher timed out after ${timeoutSeconds}s: ${command.joinToString(" ")}")
			}
		}

		stdoutThread.join(5000)
		stderrThread.join(5000)

		val exitCode = process.exitValue()
		if (exitCode != 0)
			error(
				"External auto-sync matcher failed (exit $exitCode): ${command.joinToString(" ")}\n" +
					stderrBuilder.toString().trim()
			)

		val rawOutput = stdoutBuilder.toString().trim()
		if (rawOutput.isEmpty())
			error("External auto-sync matcher produced empty stdout.\n${stderrBuilder.toString().trim()}")

		val response = GSON.fromJson(rawOutput, AutoSyncProcessResponse::class.java)
			?: error("Failed to parse AutoSyncProcessResponse JSON:\n$rawOutput")

		return AutoSyncMatchResult(
			bpmByLineId = response.bpmByLineId,
			syncedSegmentIndices = response.syncedSegmentIndices,
			segmentAudioMetrics = segmentMetrics,
			warnings = response.warnings
				.filter { it.message.isNotBlank() }
				.map { ContentParsingError(it.lineNumber, null, it.message) }
		)
	}

	companion object {
		private val GSON: Gson = GsonBuilder().create()
		private val PRETTY_GSON: Gson = GsonBuilder().setPrettyPrinting().create()

		fun toPrettyJson(request: AutoSyncProcessRequest): String = PRETTY_GSON.toJson(request)

		fun buildRequest(
			song: SyncableSong,
			audioPcmDecoder: AudioPcmDecoder,
			isCancelled: () -> Boolean = { false },
			includeDspBaseline: Boolean = true
		): Pair<AutoSyncProcessRequest, Map<Int, SegmentAudioMetrics>> {
			val baseline = if (includeDspBaseline)
				DspAutoSyncMatcher.Default.match(song, audioPcmDecoder, isCancelled)
			else
				AutoSyncMatchResult.Empty

			val segmentMetrics = mutableMapOf<Int, SegmentAudioMetrics>()
			val processSegments = song.segments.map { segment ->
				val profile = try {
					SpectralFluxOnsetDetector.detect(segment.audioFile, audioPcmDecoder, isCancelled)
				} catch (e: SongLoadCancelledException) {
					throw e
				} catch (_: Exception) {
					null
				}
				if (profile != null && profile.onsets.isNotEmpty())
					segmentMetrics[segment.segmentIndex] = SegmentAudioMetrics(
						durationSeconds = profile.durationSeconds,
						onsetTimesSeconds = profile.onsets.map { it.timeSeconds }
					)

				val segmentLineIds = segment.lines.map { it.id }.toSet()
				val baselineForSeg = baseline.bpmByLineId.filterKeys { it in segmentLineIds }

				AutoSyncProcessSegment(
					segmentIndex = segment.segmentIndex,
					audioFilePath = segment.audioFile.absolutePath,
					audioName = segment.audioName,
					audioDurationSeconds = profile?.durationSeconds ?: segment.audioDurationSeconds,
					onsets = profile?.onsets?.map { AutoSyncProcessOnset(it.timeSeconds, it.strength) }.orEmpty(),
					baselineBpmByLineId = baselineForSeg,
					lines = segment.lines.map { line ->
						AutoSyncProcessLine(
							id = line.id,
							sourceLineNumber = line.sourceLineNumber,
							lyricText = line.lyricText,
							chords = line.chords,
							comments = line.comments,
							inChorus = line.inChorus,
							beatCount = line.beatCount,
							clockAdvanceBeats = line.clockAdvanceBeats,
							bpb = line.bpb,
							authoredBpm = line.authoredBpm,
							hasInlineBpmTag = line.hasInlineBpmTag,
							precedingFixedNanos = line.precedingFixedNanos
						)
					}
				)
			}

			val request = AutoSyncProcessRequest(
				title = song.title,
				artist = song.artist,
				variation = song.variation,
				segments = processSegments
			)
			return request to segmentMetrics
		}

		fun parseCommandLine(commandLine: String): List<String> {
			val tokens = mutableListOf<String>()
			val current = StringBuilder()
			var quote: Char? = null
			for (ch in commandLine)
				when {
					quote != null -> if (ch == quote) quote = null else current.append(ch)
					ch == '"' || ch == '\'' -> quote = ch
					ch.isWhitespace() -> if (current.isNotEmpty()) {
						tokens.add(current.toString())
						current.clear()
					}
					else -> current.append(ch)
				}
			if (current.isNotEmpty())
				tokens.add(current.toString())
			require(tokens.isNotEmpty()) { "Command line cannot be blank" }
			return tokens
		}
	}
}
