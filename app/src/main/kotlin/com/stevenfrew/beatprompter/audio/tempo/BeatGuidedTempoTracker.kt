package com.stevenfrew.beatprompter.audio.tempo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Tracks local tempo and beat phase of an audio [OnsetProfile] using the song's authored BPM as a
 * prior. Constraining the tempo search around the authored BPM eliminates half/double-time octave
 * errors while still following human tempo drift in studio recordings.
 */
class BeatGuidedTempoTracker(private val profile: OnsetProfile) : SegmentTempoTracker {
	private var lastAuthoredBpm: Double = 0.0
	private var authoredBpmStartAudioSeconds: Double = 0.0
	private var currentTrackedBpm: Double = 0.0
	private var lastEmittedBpm: Double = 0.0

	/**
	 * Computes the effective BPM for a span of [beatCount] beats starting at [audioElapsedSeconds]
	 * from the beginning of the audio track, guided by the song's [authoredBpm].
	 */
	override fun effectiveBpmForSpan(
		audioElapsedSeconds: Double,
		beatCount: Int,
		authoredBpm: Double
	): Double {
		if (authoredBpm <= 0.0 || beatCount <= 0 || profile.onsets.size < MIN_WINDOW_ONSETS)
			return authoredBpm
		if (audioElapsedSeconds >= profile.durationSeconds)
			return if (lastEmittedBpm > 0.0) lastEmittedBpm else authoredBpm

		if (lastAuthoredBpm <= 0.0 ||
			abs(authoredBpm - lastAuthoredBpm) / lastAuthoredBpm > AUTHORED_BPM_CHANGE_THRESHOLD
		) {
			lastAuthoredBpm = authoredBpm
			authoredBpmStartAudioSeconds = max(0.0, audioElapsedSeconds)
			currentTrackedBpm = authoredBpm
			lastEmittedBpm = authoredBpm
		}

		val authoredMin = authoredBpm * (1.0 - MAX_AUTHORED_DEVIATION)
		val authoredMax = authoredBpm * (1.0 + MAX_AUTHORED_DEVIATION)
		val localMin = max(authoredMin, currentTrackedBpm * (1.0 - MAX_STEP_DEVIATION))
		val localMax = min(authoredMax, currentTrackedBpm * (1.0 + MAX_STEP_DEVIATION))

		val expectedSpanSeconds = beatCount * (60.0 / currentTrackedBpm)
		val windowStart = max(authoredBpmStartAudioSeconds, audioElapsedSeconds - BACK_LOOK_SECONDS)
		val windowEnd = min(
			profile.durationSeconds,
			audioElapsedSeconds + max(FORWARD_LOOK_SECONDS, expectedSpanSeconds + 1.0)
		)

		val fit = fitGrid(windowStart, windowEnd, localMin, localMax, currentTrackedBpm, audioElapsedSeconds)
			?: return lastEmittedBpm
		if (fit.confidence < MIN_CONFIDENCE)
			return lastEmittedBpm

		currentTrackedBpm = fit.bpm

		val nearestBeatIndex = round((audioElapsedSeconds - fit.anchor) / fit.period)
		val nearestBeatTime = fit.anchor + nearestBeatIndex * fit.period
		val phaseError = nearestBeatTime - audioElapsedSeconds

		val shouldCorrectPhase = fit.confidence >= MIN_PHASE_CONFIDENCE &&
			abs(phaseError) > DRIFT_DEADBAND_SECONDS &&
			abs(phaseError) <= MAX_PHASE_CORRECTION_FRACTION * fit.period
		val phaseAdjustment = if (shouldCorrectPhase) PHASE_GAIN * phaseError else 0.0

		val targetDuration = beatCount * fit.period + phaseAdjustment
		val rawEffectiveBpm = if (targetDuration > 0.0) beatCount * 60.0 / targetDuration else fit.bpm
		val clampedBpm = rawEffectiveBpm.coerceIn(authoredMin, authoredMax)
		val roundedBpm = round(clampedBpm * 100.0) / 100.0

		if (abs(roundedBpm - lastEmittedBpm) < MIN_BPM_CHANGE &&
			(!shouldCorrectPhase || abs(phaseError) <= PHASE_HOLD_SECONDS)
		)
			return lastEmittedBpm

		lastEmittedBpm = roundedBpm
		return roundedBpm
	}

	internal fun fitGrid(
		windowStart: Double,
		windowEnd: Double,
		minBpm: Double,
		maxBpm: Double,
		priorBpm: Double,
		referenceTimeSeconds: Double? = null
	): FittedGrid? {
		val startIndex = lowerBound(profile.onsets, windowStart)
		val window = ArrayList<Onset>()
		var i = startIndex
		while (i < profile.onsets.size && profile.onsets[i].timeSeconds < windowEnd) {
			window.add(profile.onsets[i])
			i++
		}
		if (window.size < MIN_WINDOW_ONSETS)
			return null

		val coarse = searchTempoRange(window, minBpm, maxBpm, COARSE_BPM_STEP, priorBpm)
		val fineMin = max(minBpm, coarse.bpm - FINE_SEARCH_RADIUS)
		val fineMax = min(maxBpm, coarse.bpm + FINE_SEARCH_RADIUS)
		val fine = searchTempoRange(window, fineMin, fineMax, FINE_BPM_STEP, priorBpm)

		var period = 60.0 / fine.bpm
		var anchor = if (fine.usedSubdivision)
			resolveSubdivisionAnchor(fine, period, referenceTimeSeconds)
		else
			fine.phase1 / TWO_PI * period

		// Place anchor on a beat near the window center so least-squares k-indices stay small
		// (preserving numerical precision and on-beat parity across refinement iterations).
		val windowCenter = 0.5 * (windowStart + windowEnd)
		anchor += round((windowCenter - anchor) / period) * period

		// Refine period and phase using strength-weighted linear least squares over matched onsets.
		if (fine.usedSubdivision) {
			var halfPeriod = period * 0.5
			repeat(3) {
				val refined = refineGridLeastSquares(window, anchor, halfPeriod, minBpm * 2.0, maxBpm * 2.0)
					?: return@repeat
				anchor = refined.first
				halfPeriod = refined.second
			}
			period = halfPeriod * 2.0
			anchor = recenterOnBeatAnchor(window, anchor, period)
		} else {
			repeat(3) {
				val refined = refineGridLeastSquares(window, anchor, period, minBpm, maxBpm)
					?: return@repeat
				anchor = refined.first
				period = refined.second
			}
		}

		return FittedGrid(anchor, period, fine.rawConfidence)
	}

	private fun resolveSubdivisionAnchor(
		fine: CandidateResult,
		period: Double,
		referenceTimeSeconds: Double?
	): Double {
		val anchorA = (fine.phase2 / (2.0 * TWO_PI)) * period
		val anchorB = anchorA + period * 0.5
		if (fine.r1 >= MIN_CONFIDENCE || referenceTimeSeconds == null)
			return if (cos(fine.phase2 * 0.5 - fine.phase1) >= 0.0) anchorA else anchorB
		val errA = abs(wrappedPhaseError(referenceTimeSeconds, anchorA, period))
		val errB = abs(wrappedPhaseError(referenceTimeSeconds, anchorB, period))
		return if (errA <= errB) anchorA else anchorB
	}

	private fun wrappedPhaseError(timeSeconds: Double, anchor: Double, period: Double): Double =
		anchor + round((timeSeconds - anchor) / period) * period - timeSeconds

	private fun refineGridLeastSquares(
		window: List<Onset>,
		anchor: Double,
		gridPeriod: Double,
		minBpm: Double,
		maxBpm: Double
	): Pair<Double, Double>? {
		var sumW = 0.0
		var sumWK = 0.0
		var sumWT = 0.0
		var sumWKK = 0.0
		var sumWKT = 0.0
		var matched = 0
		for (onset in window) {
			val k = round((onset.timeSeconds - anchor) / gridPeriod)
			val residual = onset.timeSeconds - (anchor + k * gridPeriod)
			if (abs(residual) > MATCH_TOLERANCE_FRACTION * gridPeriod)
				continue
			val w = onset.strength
			matched++
			sumW += w
			sumWK += w * k
			sumWT += w * onset.timeSeconds
			sumWKK += w * k * k
			sumWKT += w * k * onset.timeSeconds
		}
		val denom = sumW * sumWKK - sumWK * sumWK
		if (matched < 3 || abs(denom) < 1e-9)
			return null
		val refinedPeriod = (sumW * sumWKT - sumWK * sumWT) / denom
		val refinedBpm = 60.0 / refinedPeriod
		if (refinedBpm !in minBpm..maxBpm)
			return null
		return ((sumWT - refinedPeriod * sumWK) / sumW) to refinedPeriod
	}

	private fun recenterOnBeatAnchor(window: List<Onset>, anchor: Double, period: Double): Double {
		var sumW = 0.0
		var sumWR = 0.0
		var matched = 0
		for (onset in window) {
			val k = round((onset.timeSeconds - anchor) / period)
			val residual = onset.timeSeconds - (anchor + k * period)
			if (abs(residual) > ON_BEAT_RECENTER_FRACTION * period)
				continue
			val w = onset.strength
			matched++
			sumW += w
			sumWR += w * residual
		}
		return if (matched >= 3 && sumW > 0.0) anchor + sumWR / sumW else anchor
	}

	private fun searchTempoRange(
		window: List<Onset>,
		minBpm: Double,
		maxBpm: Double,
		stepBpm: Double,
		priorBpm: Double
	): CandidateResult {
		var bestWeightedScore = -1.0
		var bestRawConfidence = 0.0
		var bestR1 = 0.0
		var bestBpm = priorBpm.coerceIn(minBpm, maxBpm)
		var bestPhase1 = 0.0
		var bestPhase2 = 0.0
		var bestUsedSubdivision = false

		val steps = max(0, round((maxBpm - minBpm) / stepBpm).toInt())
		for (step in 0..steps) {
			val bpm = min(maxBpm, minBpm + step * stepBpm)
			val period = 60.0 / bpm
			var cosSum1 = 0.0
			var sinSum1 = 0.0
			var cosSum2 = 0.0
			var sinSum2 = 0.0
			var totalWeight = 0.0
			for (onset in window) {
				val angle = TWO_PI * onset.timeSeconds / period
				val c1 = cos(angle)
				val s1 = sin(angle)
				val w = onset.strength
				cosSum1 += w * c1
				sinSum1 += w * s1
				cosSum2 += w * (c1 * c1 - s1 * s1)
				sinSum2 += w * (2.0 * s1 * c1)
				totalWeight += w
			}
			val r1 = if (totalWeight > 0.0)
				sqrt(cosSum1 * cosSum1 + sinSum1 * sinSum1) / totalWeight
			else
				0.0
			val r2 = if (totalWeight > 0.0)
				sqrt(cosSum2 * cosSum2 + sinSum2 * sinSum2) / totalWeight
			else
				0.0
			val subConfidence = r2 * SUBDIVISION_CONFIDENCE_WEIGHT
			val usedSubdivision = subConfidence > r1
			val rawConfidence = if (usedSubdivision) subConfidence else r1
			val selectionScore = r1 + subConfidence

			val relDiff = (bpm - priorBpm) / priorBpm
			val prior = exp(-0.5 * (relDiff / PRIOR_SIGMA) * (relDiff / PRIOR_SIGMA))
			val weightedScore = selectionScore * (1.0 - PRIOR_WEIGHT + PRIOR_WEIGHT * prior)
			if (weightedScore > bestWeightedScore) {
				bestWeightedScore = weightedScore
				bestRawConfidence = rawConfidence
				bestR1 = r1
				bestBpm = bpm
				bestPhase1 = kotlin.math.atan2(sinSum1, cosSum1)
				bestPhase2 = kotlin.math.atan2(sinSum2, cosSum2)
				bestUsedSubdivision = usedSubdivision
			}
		}

		return CandidateResult(bestBpm, bestPhase1, bestPhase2, bestR1, bestRawConfidence, bestUsedSubdivision)
	}

	private fun lowerBound(onsets: List<Onset>, timeSeconds: Double): Int {
		var low = 0
		var high = onsets.size
		while (low < high) {
			val mid = (low + high) ushr 1
			if (onsets[mid].timeSeconds < timeSeconds)
				low = mid + 1
			else
				high = mid
		}
		return low
	}

	internal data class FittedGrid(val anchor: Double, val period: Double, val confidence: Double) {
		val bpm: Double get() = 60.0 / period
	}

	private data class CandidateResult(
		val bpm: Double,
		val phase1: Double,
		val phase2: Double,
		val r1: Double,
		val rawConfidence: Double,
		val usedSubdivision: Boolean
	)

	companion object {
		private const val TWO_PI = 2.0 * PI
		private const val MIN_WINDOW_ONSETS = 6
		private const val BACK_LOOK_SECONDS = 3.0
		private const val FORWARD_LOOK_SECONDS = 7.0
		private const val MAX_AUTHORED_DEVIATION = 0.15
		private const val MAX_STEP_DEVIATION = 0.08
		private const val AUTHORED_BPM_CHANGE_THRESHOLD = 0.02
		private const val COARSE_BPM_STEP = 0.25
		private const val FINE_SEARCH_RADIUS = 0.5
		private const val FINE_BPM_STEP = 0.02
		private const val PRIOR_SIGMA = 0.12
		private const val PRIOR_WEIGHT = 0.10
		private const val SUBDIVISION_CONFIDENCE_WEIGHT = 0.75
		private const val MATCH_TOLERANCE_FRACTION = 0.25
		private const val ON_BEAT_RECENTER_FRACTION = 0.20
		private const val MIN_CONFIDENCE = 0.30
		private const val MIN_PHASE_CONFIDENCE = 0.35
		private const val MAX_PHASE_CORRECTION_FRACTION = 0.32
		private const val PHASE_GAIN = 0.50
		private const val MIN_BPM_CHANGE = 0.50
		private const val DRIFT_DEADBAND_SECONDS = 0.025
		private const val PHASE_HOLD_SECONDS = 0.045
	}
}
