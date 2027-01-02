package com.stevenfrew.beatprompter.drums.audio

import com.stevenfrew.beatprompter.audio.tempo.AndroidAudioPcmDecoder
import com.stevenfrew.beatprompter.audio.tempo.AudioPcmDecoder
import com.stevenfrew.beatprompter.drums.DrumTrackConfig
import java.io.File
import java.io.IOException
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Decodes and resamples all audio files referenced by a [DrumTrackConfig]'s kit into mono float
 * PCM buffers at the target playback sample rate, precomputing equal-power stereo panning gains
 * and integer choke group IDs.
 */
class DrumSampleLoader(
	private val decoder: AudioPcmDecoder = AndroidAudioPcmDecoder
) {
	/** Decodes, resamples, and packages all pieces of [config]'s drum kit into a [LoadedDrumKit]. */
	fun load(
		config: DrumTrackConfig,
		targetSampleRate: Int = DEFAULT_SAMPLE_RATE,
		isCancelled: () -> Boolean = { false }
	): LoadedDrumKit {
		val chokeGroupIds = mutableMapOf<String, Int>()
		val decodedCache = mutableMapOf<String, FloatArray>()
		val pieceList = mutableListOf<LoadedDrumPiece>()
		val pieceIndexByName = mutableMapOf<String, Int>()

		for (piece in config.kit.pieces.values) {
			if (isCancelled())
				throw IOException("Drum sample loading cancelled.")
			val file = config.sampleFiles[piece.normalizedName]
				?: throw IOException("Missing sample file for drum piece '${piece.name}'.")
			val cacheKey = file.canonicalPath
			val samples = decodedCache.getOrPut(cacheKey) {
				decodeAndResample(file, targetSampleRate, isCancelled)
			}
			val chokeId = piece.normalizedChokeGroup?.let { group ->
				chokeGroupIds.getOrPut(group) { chokeGroupIds.size }
			} ?: NO_CHOKE_GROUP
			val panAngle = (piece.pan.coerceIn(-1f, 1f) + 1f) * 0.25 * PI
			val gainLeft = (piece.volume * cos(panAngle)).toFloat()
			val gainRight = (piece.volume * sin(panAngle)).toFloat()
			pieceIndexByName[piece.normalizedName] = pieceList.size
			pieceList.add(
				LoadedDrumPiece(
					name = piece.name,
					samples = samples,
					gainLeft = gainLeft,
					gainRight = gainRight,
					chokeGroupId = chokeId
				)
			)
		}

		return LoadedDrumKit(
			sampleRate = targetSampleRate,
			pieceIndexByName = pieceIndexByName,
			pieces = pieceList.toTypedArray()
		)
	}

	private fun decodeAndResample(
		file: File,
		targetSampleRate: Int,
		isCancelled: () -> Boolean
	): FloatArray {
		var sourceSampleRate = targetSampleRate
		var buffer = FloatArray(INITIAL_BUFFER_SIZE)
		var totalSamples = 0

		decoder.decode(
			file = file,
			isCancelled = isCancelled,
			onFormat = { sr -> if (sr > 0) sourceSampleRate = sr },
			consumer = { chunk, count ->
				if (count > 0) {
					val required = totalSamples + count
					if (required > buffer.size) {
						var newSize = buffer.size * 2
						while (newSize < required)
							newSize *= 2
						buffer = buffer.copyOf(newSize)
					}
					System.arraycopy(chunk, 0, buffer, totalSamples, count)
					totalSamples += count
				}
			}
		)

		val raw = if (totalSamples == buffer.size) buffer else buffer.copyOf(totalSamples)
		return if (sourceSampleRate == targetSampleRate || raw.isEmpty())
			raw
		else
			resampleLinear(raw, sourceSampleRate, targetSampleRate)
	}

	companion object {
		const val DEFAULT_SAMPLE_RATE = 48_000
		const val NO_CHOKE_GROUP = -1
		private const val INITIAL_BUFFER_SIZE = 16_384

		fun resampleLinear(input: FloatArray, sourceRate: Int, targetRate: Int): FloatArray {
			if (input.isEmpty() || sourceRate <= 0 || targetRate <= 0 || sourceRate == targetRate)
				return input
			val ratio = sourceRate.toDouble() / targetRate.toDouble()
			val outLength = ((input.size.toDouble() * targetRate.toDouble()) / sourceRate.toDouble())
				.toInt()
				.coerceAtLeast(1)
			val output = FloatArray(outLength)
			val lastIndex = input.size - 1
			for (i in 0 until outLength) {
				val srcPos = i * ratio
				val idx = srcPos.toInt()
				if (idx >= lastIndex) {
					output[i] = input[lastIndex]
				} else {
					val frac = (srcPos - idx).toFloat()
					output[i] = input[idx] + (input[idx + 1] - input[idx]) * frac
				}
			}
			return output
		}
	}
}
