package com.stevenfrew.beatprompter.drums.audio

import com.stevenfrew.beatprompter.drums.DrumBreakBehavior
import com.stevenfrew.beatprompter.drums.DrumFillBehavior
import com.stevenfrew.beatprompter.drums.DrumSequence
import com.stevenfrew.beatprompter.drums.DrumTrackConfig
import com.stevenfrew.beatprompter.song.event.DrumEventAction
import com.stevenfrew.beatprompter.util.normalize
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Compiles scripted song [com.stevenfrew.beatprompter.song.event.DrumEvent]s and a [DrumTrackConfig]
 * into a sample-indexed [CompiledDrumTimeline], resolving intros, lead-in transitions before pattern
 * changes, fills (sequential or random), breaks (ring or cut), and outros.
 */
object DrumTimelineCompiler {
	private const val EPSILON = CompiledDrumTimeline.EPSILON
	private const val ORDER_CUT = 0
	private const val ORDER_HIT = 1

	private data class RawBeatEvent(
		val beat: Double,
		val order: Int,
		val action: ScheduledDrumAction
	)

	/** Compiles all scripted drum events in [config] into sample-accurate events for [kit]. */
	fun compile(
		config: DrumTrackConfig,
		kit: LoadedDrumKit,
		random: Random = Random.Default
	): CompiledDrumTimeline {
		val beatTimeMap = BeatTimeMap(config.beatTimeline, config.fallbackBpm)
		if (config.drumEvents.isEmpty()) {
			return CompiledDrumTimeline(
				sampleRate = kit.sampleRate,
				beatTimeMap = beatTimeMap,
				events = emptyList(),
				patternSpans = emptyList(),
				tailPatternId = null,
				tailPatternStartBeat = 0.0
			)
		}

		val program = config.program
		val sortedDrumEvents = config.drumEvents.sortedBy { it.eventTime }
		val eventBeats = sortedDrumEvents.map { beatTimeMap.timeNanosToBeat(it.eventTime) }
		val lastBeat = max(
			if (beatTimeMap.beatCount > 0) beatTimeMap.beatCount.toDouble() + 4.0 else 0.0,
			(eventBeats.lastOrNull() ?: 0.0) + 8.0
		)

		val rawEvents = mutableListOf<RawBeatEvent>()
		val spans = mutableListOf<ActivePatternSpan>()

		var activePattern: DrumSequence? = null
		var patternStartBeat = 0.0
		var patternResumeBeat = 0.0
		var currentSpanStartBeat = 0.0
		var lastHardBoundaryBeat = Double.NEGATIVE_INFINITY
		var hasPlayedIntro = false

		val fillCycleCursor = mutableMapOf<String, Int>()
		val lastRandomFillId = mutableMapOf<String, String>()

		fun emitSequenceHits(
			sequence: DrumSequence,
			originBeat: Double,
			minBeat: Double = Double.NEGATIVE_INFINITY,
			maxBeatExclusive: Double = Double.POSITIVE_INFINITY
		) {
			for (hit in sequence.hits) {
				val pieceIndex = kit.pieceIndex(hit.normalizedPieceName)
				if (pieceIndex < 0) continue
				val hitBeat = originBeat + sequence.stepBeatOffset(hit.stepIndex)
				if (hitBeat >= minBeat - EPSILON && hitBeat < maxBeatExclusive - EPSILON)
					rawEvents.add(RawBeatEvent(hitBeat, ORDER_HIT, ScheduledDrumAction.Hit(pieceIndex, hit.velocity)))
			}
		}

		fun emitActivePatternRange(fromBeat: Double, toBeatExclusive: Double) {
			val pattern = activePattern ?: return
			val len = pattern.lengthInBeats
			if (len <= 0.0) return
			val effectiveStart = max(fromBeat, patternResumeBeat)
			if (effectiveStart >= toBeatExclusive - EPSILON) return

			val firstLoop = floor((effectiveStart - patternStartBeat + EPSILON) / len).toLong().coerceAtLeast(0L)
			var loopIndex = firstLoop
			while (true) {
				val loopOrigin = patternStartBeat + loopIndex * len
				if (loopOrigin >= toBeatExclusive - EPSILON) break
				emitSequenceHits(pattern, loopOrigin, effectiveStart, toBeatExclusive)
				loopIndex++
			}
		}

		fun pickFillForPattern(pattern: DrumSequence?): DrumSequence? {
			val candidates = program.getFillsForPattern(pattern?.id)
			if (candidates.isEmpty()) return null
			val key = pattern?.normalizedId ?: ""
			return when (config.fillBehavior) {
				DrumFillBehavior.Cycle -> {
					val idx = fillCycleCursor[key] ?: 0
					fillCycleCursor[key] = idx + 1
					candidates[idx % candidates.size]
				}
				DrumFillBehavior.Random -> {
					if (candidates.size == 1) {
						candidates[0]
					} else {
						val previous = lastRandomFillId[key]
						val pool = candidates.filter { it.normalizedId != previous }.ifEmpty { candidates }
						val chosen = pool[random.nextInt(pool.size)]
						lastRandomFillId[key] = chosen.normalizedId
						chosen
					}
				}
			}
		}

		var prevBeat = eventBeats.first()

		for (i in sortedDrumEvents.indices) {
			val ev = sortedDrumEvents[i]
			val evBeat = eventBeats[i]

			if (evBeat > prevBeat + EPSILON)
				emitActivePatternRange(prevBeat, evBeat)

			when (val action = ev.action) {
				is DrumEventAction.SelectPattern -> {
					val newPattern = program.getPattern(action.patternId)
					if (newPattern != null) {
						val current = activePattern
						if (current == null) {
							rawEvents.removeAll { it.beat >= evBeat - EPSILON }
							val intro = if (!hasPlayedIntro && action.playTransition) program.intro else null
							hasPlayedIntro = true
							if (intro != null && intro.lengthInBeats > 0.0) {
								emitSequenceHits(intro, evBeat)
								patternStartBeat = evBeat + intro.lengthInBeats
								patternResumeBeat = patternStartBeat
								currentSpanStartBeat = patternStartBeat
							} else {
								patternStartBeat = evBeat
								patternResumeBeat = evBeat
								currentSpanStartBeat = evBeat
							}
							activePattern = newPattern
							lastHardBoundaryBeat = patternStartBeat
						} else {
							val samePattern = current.normalizedId == newPattern.normalizedId
							val transition = when {
								!action.playTransition -> null
								samePattern -> program.transitions["${current.normalizedId}->${newPattern.normalizedId}".normalize()]
								else -> program.getTransition(current.id, newPattern.id)
							}

							if (evBeat > currentSpanStartBeat + EPSILON) {
								spans.add(
									ActivePatternSpan(
										startBeat = currentSpanStartBeat,
										endBeat = evBeat,
										patternId = current.id,
										patternStartBeat = patternStartBeat
									)
								)
							}

							if (transition != null && transition.lengthInBeats > 0.0 && lastHardBoundaryBeat < evBeat - EPSILON) {
								val transStart = max(lastHardBoundaryBeat, evBeat - transition.lengthInBeats)
								rawEvents.removeAll { it.beat >= transStart - EPSILON && it.beat < evBeat + EPSILON }
								emitSequenceHits(
									sequence = transition,
									originBeat = evBeat - transition.lengthInBeats,
									minBeat = transStart,
									maxBeatExclusive = evBeat
								)
							} else {
								rawEvents.removeAll { it.beat >= evBeat - EPSILON }
							}

							activePattern = newPattern
							patternStartBeat = evBeat
							patternResumeBeat = evBeat
							currentSpanStartBeat = evBeat
							lastHardBoundaryBeat = evBeat
						}
					}
				}

				is DrumEventAction.Fill -> {
					val fill = if (action.fillId != null)
						program.getFill(action.fillId)
					else
						pickFillForPattern(activePattern)

					if (fill != null && fill.lengthInBeats > 0.0) {
						// End-align the fill so it finishes right at evBeat (the end of its line).
						val fillStart = max(lastHardBoundaryBeat, evBeat - fill.lengthInBeats)
						rawEvents.removeAll { it.beat >= fillStart - EPSILON && it.beat < evBeat + EPSILON }
						emitSequenceHits(
							sequence = fill,
							originBeat = evBeat - fill.lengthInBeats,
							minBeat = fillStart,
							maxBeatExclusive = evBeat
						)
						patternResumeBeat = max(patternResumeBeat, evBeat)
						lastHardBoundaryBeat = evBeat
					}
				}

				is DrumEventAction.Break -> {
					val cut = action.cutRinging ?: (config.breakBehavior == DrumBreakBehavior.Cut)
					rawEvents.removeAll { it.beat >= evBeat - EPSILON }
					if (cut)
						rawEvents.add(RawBeatEvent(evBeat, ORDER_CUT, ScheduledDrumAction.CutAll))
					val current = activePattern
					if (current != null && current.lengthInBeats > 0.0) {
						val len = current.lengthInBeats
						val elapsed = evBeat - patternStartBeat
						val nextLoopIndex = if (elapsed <= EPSILON)
							1L
						else
							floor((elapsed + EPSILON) / len).toLong() + 1L
						val nextLoopStart = patternStartBeat + nextLoopIndex * len
						patternResumeBeat = max(patternResumeBeat, nextLoopStart)
					}
					lastHardBoundaryBeat = evBeat
				}

				is DrumEventAction.End -> {
					val current = activePattern
					if (current != null && evBeat > currentSpanStartBeat + EPSILON) {
						spans.add(
							ActivePatternSpan(
								startBeat = currentSpanStartBeat,
								endBeat = evBeat,
								patternId = current.id,
								patternStartBeat = patternStartBeat
							)
						)
					}
					rawEvents.removeAll { it.beat >= evBeat - EPSILON }
					val outro = program.outro
					if (outro != null && outro.lengthInBeats > 0.0)
						emitSequenceHits(outro, evBeat)
					activePattern = null
					patternResumeBeat = Double.POSITIVE_INFINITY
					lastHardBoundaryBeat = evBeat
				}
			}

			prevBeat = evBeat
		}

		val finalPattern = activePattern
		if (finalPattern != null) {
			val tailEnd = max(lastBeat, prevBeat + finalPattern.lengthInBeats)
			emitActivePatternRange(prevBeat, tailEnd)
			if (tailEnd > currentSpanStartBeat + EPSILON) {
				spans.add(
					ActivePatternSpan(
						startBeat = currentSpanStartBeat,
						endBeat = Double.POSITIVE_INFINITY,
						patternId = finalPattern.id,
						patternStartBeat = patternStartBeat
					)
				)
			}
		}

		val sampleRate = kit.sampleRate
		val scheduled = rawEvents
			.asSequence()
			.mapNotNull { raw ->
				val nanos = beatTimeMap.beatToTimeNanos(raw.beat)
				if (nanos < 0L)
					null
				else {
					val sampleIndex = timeNanosToSampleIndex(nanos, sampleRate)
					Triple(sampleIndex, raw.order, raw.action)
				}
			}
			.sortedWith(compareBy<Triple<Long, Int, ScheduledDrumAction>> { it.first }.thenBy { it.second })
			.map { ScheduledDrumEvent(it.first, it.third) }
			.toList()

		return CompiledDrumTimeline(
			sampleRate = sampleRate,
			beatTimeMap = beatTimeMap,
			events = scheduled,
			patternSpans = spans,
			tailPatternId = finalPattern?.id,
			tailPatternStartBeat = patternStartBeat
		)
	}

	fun timeNanosToSampleIndex(timeNanos: Long, sampleRate: Int): Long =
		(timeNanos.toDouble() * sampleRate.toDouble() / 1_000_000_000.0).roundToLong()

	fun sampleIndexToTimeNanos(sampleIndex: Long, sampleRate: Int): Long =
		(sampleIndex.toDouble() * 1_000_000_000.0 / sampleRate.toDouble()).roundToLong()
}
