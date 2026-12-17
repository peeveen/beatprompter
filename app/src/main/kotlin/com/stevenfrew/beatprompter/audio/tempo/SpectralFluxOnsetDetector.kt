package com.stevenfrew.beatprompter.audio.tempo

import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A detected musical onset in an audio recording.
 *
 * @param timeSeconds Time of the onset from the start of the audio, in seconds.
 * @param strength Relative onset strength in (0, 1].
 */
data class Onset(val timeSeconds: Double, val strength: Double)

/**
 * Extracted onset timeline for an audio file.
 */
data class OnsetProfile(
	val onsets: List<Onset>,
	val durationSeconds: Double
)

/**
 * Detects musical onsets from a mono PCM stream using log-compressed, half-wave rectified
 * spectral flux. Unlike broadband RMS amplitude rise, spectral flux reliably captures drum
 * hits and note attacks even in compressed/mastered full studio mixes.
 */
object SpectralFluxOnsetDetector {
	private const val TARGET_WINDOW_SECONDS = 0.021
	private const val HOP_SECONDS = 0.005
	private const val LOG_COMPRESSION_GAMMA = 100.0
	private const val LEAD_OFFSET_FRACTION = 0.73
	private const val MINIMUM_RELATIVE_STRENGTH = 0.08
	private const val LOCAL_MEAN_RADIUS_SECONDS = 0.5
	private const val LOCAL_MEAN_RATIO = 1.35
	private const val PEAK_RADIUS_SECONDS = 0.05
	private const val MAX_CACHED_PROFILES = 20

	private data class CacheKey(val path: String, val lastModified: Long, val length: Long)

	private val profileCache = object : LinkedHashMap<CacheKey, OnsetProfile>(MAX_CACHED_PROFILES + 1, 0.75f, true) {
		override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, OnsetProfile>?): Boolean =
			size > MAX_CACHED_PROFILES
	}

	fun detect(
		file: File,
		decoder: AudioPcmDecoder = AndroidAudioPcmDecoder,
		isCancelled: () -> Boolean = { false }
	): OnsetProfile {
		val key = CacheKey(file.absolutePath, file.lastModified(), file.length())
		synchronized(profileCache) {
			profileCache[key]?.let { return it }
		}
		var accumulator: FrameAccumulator? = null
		decoder.decode(
			file = file,
			isCancelled = isCancelled,
			onFormat = { sampleRate -> accumulator = FrameAccumulator(sampleRate) },
			consumer = { samples, count -> accumulator?.accept(samples, count) }
		)
		val profile = accumulator?.finish() ?: OnsetProfile(emptyList(), 0.0)
		if (!isCancelled() && profile.durationSeconds > 0.0)
			synchronized(profileCache) {
				profileCache[key] = profile
			}
		return profile
	}

	fun detect(samples: FloatArray, sampleRate: Int): OnsetProfile =
		FrameAccumulator(sampleRate).apply { accept(samples, samples.size) }.finish()

	fun clearCache() = synchronized(profileCache) { profileCache.clear() }

	private class FrameAccumulator(private val sampleRate: Int) {
		private val fftSize = nextPowerOfTwo((TARGET_WINDOW_SECONDS * sampleRate).roundToInt()).coerceIn(256, 4096)
		private val hopSize = max(1, (HOP_SECONDS * sampleRate).roundToInt())
		private val halfBins = fftSize / 2
		private val hann = DoubleArray(fftSize) { i -> 0.5 * (1.0 - cos(2.0 * PI * i / (fftSize - 1))) }
		private val fft = Radix2Fft(fftSize)
		private val re = DoubleArray(fftSize)
		private val im = DoubleArray(fftSize)
		private val prevLogMag = DoubleArray(halfBins + 1)

		// Ring buffer pre-filled with leading zeros so an onset at t=0 aligns with frame 0.
		private val leadZeros = (fftSize * LEAD_OFFSET_FRACTION).roundToInt().coerceIn(0, fftSize - 1)
		private val ring = FloatArray(fftSize)
		private var ringWritePos = leadZeros % fftSize
		private var samplesUntilNextFrame = fftSize - leadZeros
		private var totalSamples = 0L

		private var flux = DoubleArray(16384)
		private var frameCount = 0

		fun accept(samples: FloatArray, count: Int) {
			totalSamples += count
			for (i in 0 until count) {
				ring[ringWritePos] = samples[i]
				ringWritePos++
				if (ringWritePos == fftSize)
					ringWritePos = 0
				samplesUntilNextFrame--
				if (samplesUntilNextFrame == 0) {
					processFrame()
					samplesUntilNextFrame = hopSize
				}
			}
		}

		private fun processFrame() {
			var idx = ringWritePos
			for (i in 0 until fftSize) {
				re[i] = ring[idx].toDouble() * hann[i]
				im[i] = 0.0
				idx++
				if (idx == fftSize)
					idx = 0
			}
			fft.transform(re, im)

			var frameFlux = 0.0
			for (k in 1..halfBins) {
				val mag = sqrt(re[k] * re[k] + im[k] * im[k])
				val logMag = ln(1.0 + LOG_COMPRESSION_GAMMA * mag)
				val diff = logMag - prevLogMag[k]
				if (diff > 0.0)
					frameFlux += diff
				prevLogMag[k] = logMag
			}

			if (frameCount == flux.size)
				flux = flux.copyOf(flux.size * 2)
			flux[frameCount++] = frameFlux
		}

		fun finish(): OnsetProfile {
			val durationSeconds = if (sampleRate > 0) totalSamples.toDouble() / sampleRate else 0.0
			if (frameCount < 3)
				return OnsetProfile(emptyList(), durationSeconds)

			var globalMax = 0.0
			for (i in 0 until frameCount)
				if (flux[i] > globalMax)
					globalMax = flux[i]
			if (globalMax <= 0.0)
				return OnsetProfile(emptyList(), durationSeconds)

			val prefix = DoubleArray(frameCount + 1)
			for (i in 0 until frameCount)
				prefix[i + 1] = prefix[i] + flux[i]

			val meanRadius = max(1, (LOCAL_MEAN_RADIUS_SECONDS * sampleRate / hopSize).roundToInt())
			val peakRadius = max(1, (PEAK_RADIUS_SECONDS * sampleRate / hopSize).roundToInt())
			val minValue = MINIMUM_RELATIVE_STRENGTH * globalMax
			val hopSeconds = hopSize.toDouble() / sampleRate

			val onsets = ArrayList<Onset>(frameCount / 20)
			for (frame in 0 until frameCount) {
				val value = flux[frame]
				if (value < minValue)
					continue

				val from = max(0, frame - meanRadius)
				val to = min(frameCount, frame + meanRadius + 1)
				val localMean = (prefix[to] - prefix[from]) / (to - from)
				if (value < LOCAL_MEAN_RATIO * localMean)
					continue

				if (!isLocalMaximum(flux, frameCount, frame, peakRadius))
					continue

				// Parabolic interpolation around the discrete peak for sub-hop timing precision.
				val refinedFrame = if (frame in 1 until frameCount - 1) {
					val a = flux[frame - 1]
					val b = value
					val c = flux[frame + 1]
					val denom = a - 2.0 * b + c
					if (denom < -1e-12)
						frame + (0.5 * (a - c) / denom).coerceIn(-0.5, 0.5)
					else
						frame.toDouble()
				} else
					frame.toDouble()

				val timeSeconds = max(0.0, refinedFrame * hopSeconds)
				if (timeSeconds <= durationSeconds)
					onsets.add(Onset(timeSeconds, value / globalMax))
			}

			return OnsetProfile(onsets, durationSeconds)
		}
	}

	private fun isLocalMaximum(values: DoubleArray, count: Int, frame: Int, radius: Int): Boolean {
		val from = max(0, frame - radius)
		val to = min(count - 1, frame + radius)
		val target = values[frame]
		for (other in from..to) {
			if (other == frame)
				continue
			if (values[other] > target || (values[other] == target && other < frame))
				return false
		}
		return true
	}

	private fun nextPowerOfTwo(value: Int): Int {
		var p = 1
		while (p < value)
			p = p shl 1
		return p
	}

	/**
	 * Zero-allocation iterative radix-2 Cooley-Tukey FFT.
	 */
	private class Radix2Fft(private val n: Int) {
		private val bitRev = IntArray(n)
		private val cosTable = DoubleArray(n / 2)
		private val sinTable = DoubleArray(n / 2)

		init {
			val bits = Integer.numberOfTrailingZeros(n)
			for (i in 0 until n)
				bitRev[i] = Integer.reverse(i) ushr (32 - bits)
			for (k in 0 until n / 2) {
				val angle = -2.0 * PI * k / n
				cosTable[k] = cos(angle)
				sinTable[k] = sin(angle)
			}
		}

		fun transform(re: DoubleArray, im: DoubleArray) {
			for (i in 0 until n) {
				val j = bitRev[i]
				if (j > i) {
					val tr = re[i]
					re[i] = re[j]
					re[j] = tr
					val ti = im[i]
					im[i] = im[j]
					im[j] = ti
				}
			}

			var len = 2
			while (len <= n) {
				val halfLen = len ushr 1
				val tableStep = n / len
				var i = 0
				while (i < n) {
					var k = 0
					for (j in 0 until halfLen) {
						val wRe = cosTable[k]
						val wIm = sinTable[k]
						val uRe = re[i + j]
						val uIm = im[i + j]
						val vIdx = i + j + halfLen
						val vRe = re[vIdx] * wRe - im[vIdx] * wIm
						val vIm = re[vIdx] * wIm + im[vIdx] * wRe
						re[i + j] = uRe + vRe
						im[i + j] = uIm + vIm
						re[vIdx] = uRe - vRe
						im[vIdx] = uIm - vIm
						k += tableStep
					}
					i += len
				}
				len = len shl 1
			}
		}
	}
}
