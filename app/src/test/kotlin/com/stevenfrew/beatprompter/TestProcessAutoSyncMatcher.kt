package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.audio.tempo.DspAutoSyncMatcher
import com.stevenfrew.beatprompter.audio.tempo.SyncAudioSegment
import com.stevenfrew.beatprompter.audio.tempo.SyncBeatLine
import com.stevenfrew.beatprompter.audio.tempo.SyncableSong
import com.stevenfrew.beatprompter.audio.tempo.WavPcmDecoder
import com.stevenfrew.beatprompter.autosync.ProcessAutoSyncMatcher
import com.stevenfrew.beatprompter.cache.SourceLine
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TestProcessAutoSyncMatcher {
	init {
		TestUtils.init()
	}

	@Test
	fun testParseCommandLine() {
		assertEquals(
			listOf("dotnet", "tools/AutoSyncAgent/AutoSyncAgent.dll", "passthrough"),
			ProcessAutoSyncMatcher.parseCommandLine("dotnet tools/AutoSyncAgent/AutoSyncAgent.dll passthrough")
		)
		assertEquals(
			listOf("C:\\Program Files\\Tool\\agent.exe", "sync", "--model", "claude-sonnet-4-5"),
			ProcessAutoSyncMatcher.parseCommandLine("\"C:\\Program Files\\Tool\\agent.exe\" sync --model 'claude-sonnet-4-5'")
		)
		assertFailsWith<IllegalArgumentException> {
			ProcessAutoSyncMatcher.parseCommandLine("   ")
		}
	}

	@Test
	fun testCSharpAutoSyncAgentPassthroughMatchesDspBaseline() {
		val repoRoot = File(".").canonicalFile.let { cwd -> if (cwd.name == "app") cwd.parentFile else cwd }
		val dll = File(repoRoot, "tools/AutoSyncAgent/bin/Debug/net10.0/TempoMatcher.dll")
		assumeTrue(
			dll.isFile,
			"Skipping C# TempoMatcher bridge test because binary is not built at ${dll.absolutePath}"
		)

		val tempDir = kotlin.io.path.createTempDirectory("process_autosync_test").toFile()
		try {
			val trueBpm = 126.0
			val period = 60.0 / trueBpm
			val beatTimes = (0 until 24).map { it * period }
			val wav = File(tempDir, "click126.wav")
			writeClickWav(wav, beatTimes)

			val lines = (0 until 6).map { idx ->
				SyncBeatLine(
					id = idx,
					sourceLineNumber = idx + 1,
					lyricText = "Line ${idx + 1}",
					chords = listOf("C", "G"),
					comments = emptyList(),
					inChorus = idx >= 3,
					beatCount = 4,
					clockAdvanceBeats = 4,
					bpb = 4,
					authoredBpm = 120.0,
					hasInlineBpmTag = false,
					precedingFixedNanos = 0L
				)
			}
			val song = SyncableSong(
				title = "Bridge Test",
				artist = "Test Artist",
				variation = "Default",
				originalLines = lines.map { SourceLine(it.lyricText, it.sourceLineNumber!!) },
				segments = listOf(
					SyncAudioSegment(
						segmentIndex = 0,
						audioFile = wav,
						audioName = wav.name,
						audioDurationSeconds = 13.0,
						lines = lines
					)
				)
			)

			val dspResult = DspAutoSyncMatcher.Default.match(song, WavPcmDecoder)
			val command = listOf("dotnet", dll.absolutePath, "passthrough")
			val processResult = ProcessAutoSyncMatcher(command, workingDirectory = repoRoot).match(song, WavPcmDecoder)

			assertEquals(dspResult.syncedSegmentIndices, processResult.syncedSegmentIndices)
			assertEquals(dspResult.bpmByLineId.keys, processResult.bpmByLineId.keys)
			for ((lineId, expectedBpm) in dspResult.bpmByLineId) {
				val actualBpm = processResult.bpmByLineId[lineId]
				assertTrue(
					actualBpm != null && abs(actualBpm - expectedBpm) < 1e-6,
					"Line $lineId BPM mismatch: expected $expectedBpm, got $actualBpm"
				)
			}
			assertEquals(0, processResult.warnings.size)
		} finally {
			tempDir.deleteRecursively()
		}
	}

	private fun writeClickWav(file: File, beatTimes: List<Double>) {
		val sampleRate = 22050
		val durationSeconds = 13.0
		val sampleCount = (durationSeconds * sampleRate).toInt()
		val mono = FloatArray(sampleCount)
		val clickLen = (0.025 * sampleRate).toInt()
		for (t in beatTimes) {
			val start = (t * sampleRate).toInt()
			for (k in 0 until clickLen) {
				val idx = start + k
				if (idx in 0 until sampleCount) {
					val env = exp(-k.toDouble() / (0.005 * sampleRate))
					mono[idx] = (mono[idx] + env * sin(2.0 * PI * 1000.0 * k / sampleRate) * 0.85).toFloat()
						.coerceIn(-1f, 1f)
				}
			}
		}
		val dataSize = sampleCount * 2
		val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
			put("RIFF".toByteArray(Charsets.US_ASCII))
			putInt(36 + dataSize)
			put("WAVE".toByteArray(Charsets.US_ASCII))
			put("fmt ".toByteArray(Charsets.US_ASCII))
			putInt(16)
			putShort(1)
			putShort(1)
			putInt(sampleRate)
			putInt(sampleRate * 2)
			putShort(2)
			putShort(16)
			put("data".toByteArray(Charsets.US_ASCII))
			putInt(dataSize)
		}
		val pcm = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
		for (s in mono)
			pcm.putShort((s.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
		FileOutputStream(file).use {
			it.write(header.array())
			it.write(pcm.array())
		}
	}
}
