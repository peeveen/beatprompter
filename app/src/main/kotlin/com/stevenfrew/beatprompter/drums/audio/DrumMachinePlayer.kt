package com.stevenfrew.beatprompter.drums.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Process
import com.stevenfrew.beatprompter.Logger
import com.stevenfrew.beatprompter.drums.DrumTrackConfig
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.max

/**
 * High-priority streaming AudioTrack player for the built-in Drum Machine.
 */
class DrumMachinePlayer(
	config: DrumTrackConfig,
	initialVolume: Int,
	sampleLoader: DrumSampleLoader = DrumSampleLoader()
) {
	private val sampleRate: Int = resolveNativeSampleRate()
	private val loadedKit: LoadedDrumKit = sampleLoader.load(config, sampleRate)
	private val sequencer: DrumSequencer = DrumSequencer(config, loadedKit)

	private val audioTrack: AudioTrack
	private val renderThread: Thread
	private val wakeLock = ReentrantLock()
	private val wakeCondition = wakeLock.newCondition()

	@Volatile
	private var released = false

	@Volatile
	private var awake = false

	@Volatile
	private var currentVolume: Int = initialVolume.coerceIn(0, 100)

	var volume: Int
		get() = currentVolume
		set(value) {
			currentVolume = value.coerceIn(0, 100)
		}

	val isActivelyPlaying: Boolean
		get() = !released && sequencer.isActivelyPlaying

	init {
		val minBufBytes = AudioTrack.getMinBufferSize(
			sampleRate,
			AudioFormat.CHANNEL_OUT_STEREO,
			AudioFormat.ENCODING_PCM_FLOAT
		).coerceAtLeast(FRAMES_PER_BLOCK * 2 * Float.SIZE_BYTES)
		val bufferSizeBytes = max(minBufBytes, FRAMES_PER_BLOCK * 2 * Float.SIZE_BYTES * 4)

		audioTrack = AudioTrack.Builder()
			.setAudioAttributes(
				AudioAttributes.Builder()
					.setUsage(AudioAttributes.USAGE_MEDIA)
					.setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
					.build()
			)
			.setAudioFormat(
				AudioFormat.Builder()
					.setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
					.setSampleRate(sampleRate)
					.setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
					.build()
			)
			.setTransferMode(AudioTrack.MODE_STREAM)
			.setBufferSizeInBytes(bufferSizeBytes)
			.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
			.build()

		renderThread = Thread(::renderLoop, "BeatPrompter-DrumEngine").apply {
			isDaemon = true
			start()
		}
	}

	fun start(songTimeNanos: Long) {
		if (released) return
		sequencer.enqueue(LiveDrumCommand.Start(songTimeNanos))
		wakeRenderThread()
	}

	fun seekTo(songTimeNanos: Long) {
		if (released) return
		sequencer.enqueue(LiveDrumCommand.Seek(songTimeNanos))
		wakeRenderThread()
	}

	fun pause() {
		if (released) return
		sequencer.enqueue(LiveDrumCommand.Pause)
		wakeRenderThread()
	}

	fun stop() {
		if (released) return
		sequencer.enqueue(LiveDrumCommand.Stop)
		wakeRenderThread()
	}

	fun onLiveCommand(command: LiveDrumCommand) {
		if (released) return
		sequencer.enqueue(command)
		wakeRenderThread()
	}

	fun release() {
		if (released) return
		released = true
		sequencer.enqueue(LiveDrumCommand.Stop)
		wakeRenderThread()
		try {
			renderThread.join(RELEASE_JOIN_TIMEOUT_MS)
		} catch (_: InterruptedException) {
			Thread.currentThread().interrupt()
		}
		try {
			if (audioTrack.playState == AudioTrack.PLAYSTATE_PLAYING)
				audioTrack.stop()
			audioTrack.release()
		} catch (t: Throwable) {
			Logger.log("Error releasing DrumMachinePlayer AudioTrack", t)
		}
	}

	private fun wakeRenderThread() {
		wakeLock.withLock {
			awake = true
			wakeCondition.signalAll()
		}
	}

	private fun renderLoop() {
		try {
			Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
		} catch (_: Throwable) {
		}

		val blockBuffer = FloatArray(FRAMES_PER_BLOCK * 2)
		var trackPlaying = false

		while (!released) {
			val shouldWait = wakeLock.withLock {
				if (!awake && !released) {
					wakeCondition.await()
					true
				} else {
					false
				}
			}
			if (released) break
			if (shouldWait && !awake) continue

			if (!trackPlaying) {
				try {
					audioTrack.play()
					trackPlaying = true
				} catch (t: Throwable) {
					Logger.log("Error starting DrumMachinePlayer AudioTrack", t)
					break
				}
			}

			val masterGain = currentVolume * 0.01f
			sequencer.renderBlock(blockBuffer, FRAMES_PER_BLOCK, masterGain)

			if (released) break

			val written = audioTrack.write(blockBuffer, 0, blockBuffer.size, AudioTrack.WRITE_BLOCKING)
			if (written < 0) {
				Logger.log("DrumMachinePlayer AudioTrack write error: $written")
				break
			}

			// When paused/stopped and all fade-out tails have finished, pause AudioTrack and sleep to save power.
			if (!sequencer.isRunning && !sequencer.hasActiveVoices && !sequencer.hasPendingCommands) {
				var goIdle = false
				wakeLock.withLock {
					if (!sequencer.isRunning && !sequencer.hasActiveVoices && !sequencer.hasPendingCommands) {
						awake = false
						goIdle = true
					}
				}
				if (goIdle) {
					try {
						audioTrack.pause()
						audioTrack.flush()
						trackPlaying = false
					} catch (_: Throwable) {
					}
				}
			}
		}
	}

	companion object {
		private const val FRAMES_PER_BLOCK = 256
		private const val RELEASE_JOIN_TIMEOUT_MS = 500L

		private fun resolveNativeSampleRate(): Int =
			try {
				val nativeRate = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC)
				if (nativeRate in 22_050..96_000) nativeRate else DrumSampleLoader.DEFAULT_SAMPLE_RATE
			} catch (_: Throwable) {
				DrumSampleLoader.DEFAULT_SAMPLE_RATE
			}
	}
}
