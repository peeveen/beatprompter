package com.stevenfrew.beatprompter.drums.audio

import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.tanh

/**
 * Lock-free, zero-allocation polyphonic drum sample mixer with choke-group fade-outs,
 * smooth master volume ramping, and gentle soft-clipping.
 */
class DrumMixer(
	private val kit: LoadedDrumKit,
	maxVoices: Int = DEFAULT_MAX_VOICES
) {
	private class Voice {
		var active: Boolean = false
		var pieceIndex: Int = -1
		var position: Int = 0
		var velocity: Float = 0f
		var chokeGroupId: Int = DrumSampleLoader.NO_CHOKE_GROUP
		var age: Long = 0L
		var fadeSamplesRemaining: Int = 0
		var fadeTotalSamples: Int = 0
	}

	private val voices = Array(maxVoices) { Voice() }
	private val chokeFadeSamples = (kit.sampleRate * CHOKE_FADE_MS / 1000.0).toInt().coerceAtLeast(1)
	private val volumeRampStep = 1f / (kit.sampleRate * VOLUME_RAMP_MS / 1000.0).toFloat().coerceAtLeast(1f)
	private var voiceAgeCounter = 0L
	private var currentMasterVolume = 1f
	private var volumeInitialized = false

	val hasActiveVoices: Boolean
		get() {
			for (v in voices)
				if (v.active) return true
			return false
		}

	val activeVoiceCount: Int
		get() {
			var count = 0
			for (v in voices)
				if (v.active) count++
			return count
		}

	fun trigger(pieceIndex: Int, velocity: Float) {
		if (pieceIndex !in kit.pieces.indices || velocity <= 0f)
			return
		val piece = kit.pieces[pieceIndex]
		if (piece.samples.isEmpty())
			return

		if (piece.chokeGroupId != DrumSampleLoader.NO_CHOKE_GROUP) {
			for (v in voices) {
				if (v.active && v.chokeGroupId == piece.chokeGroupId)
					applyFadeOut(v, chokeFadeSamples)
			}
		}

		val slot = allocateVoice()
		slot.active = true
		slot.pieceIndex = pieceIndex
		slot.position = 0
		slot.velocity = velocity
		slot.chokeGroupId = piece.chokeGroupId
		slot.age = ++voiceAgeCounter
		slot.fadeSamplesRemaining = 0
		slot.fadeTotalSamples = 0
	}

	fun cutAll(fadeMs: Float = DEFAULT_CUT_FADE_MS) {
		val fadeSamples = (kit.sampleRate * fadeMs / 1000.0).toInt().coerceAtLeast(1)
		for (v in voices)
			if (v.active) applyFadeOut(v, fadeSamples)
	}

	fun reset() {
		for (v in voices)
			v.active = false
	}

	fun render(
		outStereo: FloatArray,
		outFrameOffset: Int,
		frameCount: Int,
		targetMasterVolume: Float
	) {
		if (frameCount <= 0)
			return
		val startSample = outFrameOffset * 2
		val endSample = (outFrameOffset + frameCount) * 2
		for (i in startSample until endSample)
			outStereo[i] = 0f

		for (v in voices) {
			if (!v.active) continue
			val piece = kit.pieces[v.pieceIndex]
			val samples = piece.samples
			val gainL = piece.gainLeft
			val gainR = piece.gainRight
			val sampleLen = samples.size
			var pos = v.position
			var fadeRem = v.fadeSamplesRemaining
			val fadeTot = v.fadeTotalSamples
			val vel = v.velocity
			var outIdx = startSample

			var remaining = frameCount
			while (remaining-- > 0) {
				if (pos >= sampleLen) {
					v.active = false
					break
				}
				var env = 1f
				if (fadeTot > 0) {
					if (fadeRem <= 0) {
						v.active = false
						break
					}
					env = fadeRem.toFloat() / fadeTot.toFloat()
					fadeRem--
				}
				val s = samples[pos++] * vel * env
				outStereo[outIdx] += s * gainL
				outStereo[outIdx + 1] += s * gainR
				outIdx += 2
				if (pos >= sampleLen || (fadeTot > 0 && fadeRem <= 0)) {
					v.active = false
					break
				}
			}
			v.position = pos
			v.fadeSamplesRemaining = fadeRem
		}

		val clampedTarget = targetMasterVolume.coerceIn(0f, 1f)
		if (!volumeInitialized) {
			currentMasterVolume = clampedTarget
			volumeInitialized = true
		}

		var vol = currentMasterVolume
		var outIdx = startSample
		repeat(frameCount) {
			if (vol < clampedTarget)
				vol = (vol + volumeRampStep).coerceAtMost(clampedTarget)
			else if (vol > clampedTarget)
				vol = (vol - volumeRampStep).coerceAtLeast(clampedTarget)

			outStereo[outIdx] = softClip(outStereo[outIdx] * vol)
			outStereo[outIdx + 1] = softClip(outStereo[outIdx + 1] * vol)
			outIdx += 2
		}
		currentMasterVolume = vol
	}

	private fun applyFadeOut(v: Voice, fadeSamples: Int) {
		if (v.fadeTotalSamples == 0 || v.fadeSamplesRemaining > fadeSamples) {
			v.fadeTotalSamples = fadeSamples
			v.fadeSamplesRemaining = fadeSamples
		}
	}

	private fun allocateVoice(): Voice {
		for (v in voices)
			if (!v.active) return v

		var bestFading: Voice? = null
		for (v in voices) {
			if (v.fadeTotalSamples > 0) {
				if (bestFading == null || v.fadeSamplesRemaining < bestFading.fadeSamplesRemaining)
					bestFading = v
			}
		}
		if (bestFading != null)
			return bestFading

		var oldest = voices[0]
		for (i in 1 until voices.size)
			if (voices[i].age < oldest.age) oldest = voices[i]
		return oldest
	}

	companion object {
		const val DEFAULT_MAX_VOICES = 24
		const val CHOKE_FADE_MS = 20.0
		const val DEFAULT_CUT_FADE_MS = 10f
		private const val VOLUME_RAMP_MS = 15.0
		private const val SOFT_CLIP_KNEE = 0.9f
		private const val SOFT_CLIP_HEADROOM = 1f - SOFT_CLIP_KNEE

		fun softClip(x: Float): Float {
			val ax = abs(x)
			if (ax <= SOFT_CLIP_KNEE)
				return x
			val compressed = SOFT_CLIP_KNEE + SOFT_CLIP_HEADROOM *
				tanh(((ax - SOFT_CLIP_KNEE) / SOFT_CLIP_HEADROOM).toDouble()).toFloat()
			return sign(x) * compressed
		}
	}
}
