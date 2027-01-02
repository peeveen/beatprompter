package com.stevenfrew.beatprompter.drums.audio

import com.stevenfrew.beatprompter.drums.DrumBreakBehavior
import com.stevenfrew.beatprompter.drums.DrumFillBehavior
import com.stevenfrew.beatprompter.drums.DrumSequence
import com.stevenfrew.beatprompter.drums.DrumTrackConfig
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.random.Random

/**
 * Sample-accurate drum sequencer supporting both scripted song timelines and live MIDI CC triggers.
 * Designed for lock-free command submission from UI/MIDI threads and zero-allocation rendering on the audio thread.
 */
class DrumSequencer(
	private val config: DrumTrackConfig,
	private val kit: LoadedDrumKit,
	val mixer: DrumMixer = DrumMixer(kit),
	private val random: Random = Random.Default
) {
	private data class PreparedHit(
		val beatOffset: Double,
		val pieceIndex: Int,
		val velocity: Float
	)

	private class PreparedSequence(
		val sequence: DrumSequence,
		val hits: Array<PreparedHit>
	)

	private enum class LiveState {
		Stopped, Intro, Pattern, Fill, Transition, Outro
	}

	val compiledTimeline: CompiledDrumTimeline = DrumTimelineCompiler.compile(config, kit, random)

	private val preparedSequences: Map<DrumSequence, PreparedSequence> =
		config.program.allSequences.associateWith { seq ->
			val sortedHits = seq.hits
				.mapNotNull { hit ->
					val pieceIndex = kit.pieceIndex(hit.normalizedPieceName)
					if (pieceIndex < 0) null
					else PreparedHit(seq.stepBeatOffset(hit.stepIndex), pieceIndex, hit.velocity)
				}
				.sortedBy { it.beatOffset }
				.toTypedArray()
			PreparedSequence(seq, sortedHits)
		}

	private val commandQueue = ConcurrentLinkedQueue<LiveDrumCommand>()

	private var scriptedMode: Boolean = config.drumEvents.isNotEmpty()
	private var running: Boolean = false
	private var currentSample: Long = 0L
	private var nextScheduledIndex: Int = 0

	// Live mode state
	private var liveState: LiveState = LiveState.Stopped
	private var liveBpm: Double = config.fallbackBpm.takeIf { it > 0.0 } ?: DEFAULT_BPM
	private var activePattern: DrumSequence? = null
	private var currentSequence: PreparedSequence? = null
	private var sequenceBeatPos: Double = 0.0
	private var nextHitIndex: Int = 0
	private var mutedUntilNextLoop: Boolean = false

	// Live transitions / queued actions
	private var pendingPatternAfterSequence: DrumSequence? = null
	private var patternReturnBeatAfterFill: Double = 0.0
	private var queuedPattern: DrumSequence? = null
	private var queuedFill: DrumSequence? = null
	private var queuedEnd: Boolean = false
	private var queuedBoundaryBeat: Double = Double.POSITIVE_INFINITY

	private val fillCycleCursor = mutableMapOf<String, Int>()
	private val lastRandomFillId = mutableMapOf<String, String>()

	@Volatile
	var activePatternId: String? = null
		private set

	@Volatile
	var isRunning: Boolean = false
		private set

	val hasActiveVoices: Boolean get() = mixer.hasActiveVoices
	val hasPendingCommands: Boolean get() = commandQueue.isNotEmpty()

	val isActivelyPlaying: Boolean
		get() {
			if (!isRunning)
				return false
			return if (scriptedMode)
				nextScheduledIndex < compiledTimeline.events.size ||
					compiledTimeline.tailPatternId != null ||
					mixer.hasActiveVoices
			else
				liveState != LiveState.Stopped || mixer.hasActiveVoices
		}

	fun enqueue(command: LiveDrumCommand) {
		commandQueue.offer(command)
	}

	fun renderBlock(outStereo: FloatArray, frameCount: Int, targetMasterVolume: Float) {
		drainCommands()
		if (frameCount <= 0)
			return

		if (!running) {
			mixer.render(outStereo, 0, frameCount, targetMasterVolume)
			return
		}

		if (scriptedMode)
			renderScriptedBlock(outStereo, frameCount, targetMasterVolume)
		else
			renderLiveBlock(outStereo, frameCount, targetMasterVolume)
	}

	private fun drainCommands() {
		while (true) {
			val cmd = commandQueue.poll() ?: break
			processCommand(cmd)
		}
		isRunning = running
		activePatternId = if (scriptedMode) {
			val beat = compiledTimeline.beatTimeMap.timeNanosToBeat(
				DrumTimelineCompiler.sampleIndexToTimeNanos(currentSample, kit.sampleRate)
			)
			compiledTimeline.activeSpanAtBeat(beat)?.patternId
		} else {
			if (liveState == LiveState.Stopped) null else activePattern?.id
		}
	}

	private fun processCommand(cmd: LiveDrumCommand) {
		when (cmd) {
			is LiveDrumCommand.Start -> {
				running = true
				if (config.drumEvents.isNotEmpty()) {
					scriptedMode = true
					seekScripted(cmd.timeNanos)
				} else {
					scriptedMode = false
					liveBpm = compiledTimeline.beatTimeMap.bpmAtTimeNanos(cmd.timeNanos)
				}
			}

			is LiveDrumCommand.Resume -> {
				running = true
				if (scriptedMode)
					seekScripted(cmd.timeNanos)
				else
					liveBpm = compiledTimeline.beatTimeMap.bpmAtTimeNanos(cmd.timeNanos)
			}

			is LiveDrumCommand.Seek -> {
				mixer.cutAll()
				if (config.drumEvents.isNotEmpty()) {
					scriptedMode = true
					seekScripted(cmd.timeNanos)
				} else {
					liveBpm = compiledTimeline.beatTimeMap.bpmAtTimeNanos(cmd.timeNanos)
				}
			}

			LiveDrumCommand.Pause -> {
				running = false
				mixer.cutAll()
			}

			LiveDrumCommand.Stop -> {
				running = false
				scriptedMode = config.drumEvents.isNotEmpty()
				currentSample = 0L
				nextScheduledIndex = 0
				resetLiveState()
				mixer.reset()
			}

			is LiveDrumCommand.SelectPatternNumber -> {
				val target = config.program.getPatternByNumber(cmd.oneBasedNumber) ?: return
				handleLiveSelectPattern(target)
			}

			is LiveDrumCommand.SelectPatternId -> {
				val target = config.program.getPattern(cmd.patternId) ?: return
				handleLiveSelectPattern(target)
			}

			LiveDrumCommand.NextPattern -> {
				ensureLiveModeForMidiTrigger()
				val baseId = (queuedPattern ?: pendingPatternAfterSequence ?: activePattern)?.id
				val nextId = config.program.getNextPatternId(baseId) ?: return
				val target = config.program.getPattern(nextId) ?: return
				handleLiveSelectPattern(target)
			}

			LiveDrumCommand.PreviousPattern -> {
				ensureLiveModeForMidiTrigger()
				val baseId = (queuedPattern ?: pendingPatternAfterSequence ?: activePattern)?.id
				val prevId = config.program.getPreviousPatternId(baseId) ?: return
				val target = config.program.getPattern(prevId) ?: return
				handleLiveSelectPattern(target)
			}

			is LiveDrumCommand.Fill -> {
				ensureLiveModeForMidiTrigger()
				if (liveState == LiveState.Stopped) return
				val fill = if (cmd.fillId != null)
					config.program.getFill(cmd.fillId)
				else
					pickNextFill(activePattern)
				if (fill != null && fill.lengthInBeats > 0.0) {
					queuedFill = fill
					queuedEnd = false
					mutedUntilNextLoop = false
					updateQueuedBoundary()
				}
			}

			is LiveDrumCommand.Break -> {
				ensureLiveModeForMidiTrigger()
				val cut = cmd.cutRinging ?: (config.breakBehavior == DrumBreakBehavior.Cut)
				if (cut)
					mixer.cutAll()
				if (liveState != LiveState.Stopped)
					mutedUntilNextLoop = true
			}

			LiveDrumCommand.End -> {
				ensureLiveModeForMidiTrigger()
				if (liveState == LiveState.Stopped) return
				queuedEnd = true
				queuedFill = null
				queuedPattern = null
				updateQueuedBoundary()
			}
		}
	}

	private fun ensureLiveModeForMidiTrigger() {
		if (!scriptedMode)
			return
		val nowNanos = DrumTimelineCompiler.sampleIndexToTimeNanos(currentSample, kit.sampleRate)
		val nowBeat = compiledTimeline.beatTimeMap.timeNanosToBeat(nowNanos)
		liveBpm = compiledTimeline.beatTimeMap.bpmAtBeat(nowBeat)
		scriptedMode = false
		resetLiveState()

		val span = compiledTimeline.activeSpanAtBeat(nowBeat)
		if (span != null) {
			val pattern = config.program.getPattern(span.patternId)
			if (pattern != null && pattern.lengthInBeats > 0.0) {
				activePattern = pattern
				val pos = positiveMod(nowBeat - span.patternStartBeat, pattern.lengthInBeats)
				enterSequence(LiveState.Pattern, pattern, pos)
			}
		}
	}

	private fun handleLiveSelectPattern(target: DrumSequence) {
		ensureLiveModeForMidiTrigger()
		running = true

		if (liveState == LiveState.Stopped) {
			activePattern = target
			mutedUntilNextLoop = false
			queuedPattern = null
			queuedFill = null
			queuedEnd = false
			queuedBoundaryBeat = Double.POSITIVE_INFINITY
			val intro = config.program.intro
			if (intro != null && intro.lengthInBeats > 0.0) {
				pendingPatternAfterSequence = target
				enterSequence(LiveState.Intro, intro, 0.0)
			} else {
				pendingPatternAfterSequence = null
				enterSequence(LiveState.Pattern, target, 0.0)
			}
		} else {
			queuedPattern = target
			queuedEnd = false
			mutedUntilNextLoop = false
			updateQueuedBoundary()
		}
	}

	private fun updateQueuedBoundary() {
		val seq = currentSequence?.sequence ?: return
		val nextBeat = ceil(sequenceBeatPos - BOUNDARY_SNAP_EPSILON)
		queuedBoundaryBeat = if (nextBeat <= sequenceBeatPos + BOUNDARY_SNAP_EPSILON)
			floor(sequenceBeatPos)
		else
			nextBeat.coerceAtMost(seq.lengthInBeats)
	}

	private fun enterSequence(state: LiveState, sequence: DrumSequence, startBeat: Double) {
		liveState = state
		val prepared = preparedSequences[sequence]
		currentSequence = prepared
		sequenceBeatPos = startBeat.coerceAtLeast(0.0)
		nextHitIndex = if (prepared == null) 0 else findFirstHitAtOrAfter(prepared.hits, sequenceBeatPos)
	}

	private fun resetLiveState() {
		liveState = LiveState.Stopped
		activePattern = null
		currentSequence = null
		sequenceBeatPos = 0.0
		nextHitIndex = 0
		mutedUntilNextLoop = false
		pendingPatternAfterSequence = null
		patternReturnBeatAfterFill = 0.0
		queuedPattern = null
		queuedFill = null
		queuedEnd = false
		queuedBoundaryBeat = Double.POSITIVE_INFINITY
	}

	private fun seekScripted(timeNanos: Long) {
		currentSample = DrumTimelineCompiler.timeNanosToSampleIndex(timeNanos.coerceAtLeast(0L), kit.sampleRate)
		nextScheduledIndex = binarySearchEventIndex(compiledTimeline.events, currentSample)
	}

	private fun renderScriptedBlock(outStereo: FloatArray, frameCount: Int, targetMasterVolume: Float) {
		val events = compiledTimeline.events
		val blockStart = currentSample
		val blockEnd = blockStart + frameCount
		var rendered = 0

		while (nextScheduledIndex < events.size) {
			val ev = events[nextScheduledIndex]
			if (ev.sampleIndex >= blockEnd)
				break
			val offset = (ev.sampleIndex - blockStart).toInt().coerceIn(rendered, frameCount)
			if (offset > rendered) {
				mixer.render(outStereo, rendered, offset - rendered, targetMasterVolume)
				rendered = offset
			}
			when (val action = ev.action) {
				is ScheduledDrumAction.Hit -> mixer.trigger(action.pieceIndex, action.velocity)
				ScheduledDrumAction.CutAll -> mixer.cutAll()
			}
			nextScheduledIndex++
		}

		if (rendered < frameCount)
			mixer.render(outStereo, rendered, frameCount - rendered, targetMasterVolume)

		currentSample = blockEnd

		// If we've finished all pre-compiled events and the song didn't end with {drum_end},
		// hand off seamlessly to live mode looping the tail pattern.
		val tailId = compiledTimeline.tailPatternId
		if (nextScheduledIndex >= events.size && tailId != null) {
			val nowNanos = DrumTimelineCompiler.sampleIndexToTimeNanos(currentSample, kit.sampleRate)
			val nowBeat = compiledTimeline.beatTimeMap.timeNanosToBeat(nowNanos)
			val tailPattern = config.program.getPattern(tailId)
			if (tailPattern != null && tailPattern.lengthInBeats > 0.0) {
				scriptedMode = false
				liveBpm = compiledTimeline.beatTimeMap.bpmAtBeat(nowBeat)
				activePattern = tailPattern
				val pos = positiveMod(nowBeat - compiledTimeline.tailPatternStartBeat, tailPattern.lengthInBeats)
				enterSequence(LiveState.Pattern, tailPattern, pos)
			}
		}
	}

	private fun renderLiveBlock(outStereo: FloatArray, frameCount: Int, targetMasterVolume: Float) {
		val beatsPerSample = liveBpm / (60.0 * kit.sampleRate.toDouble())
		var rendered = 0
		var guardIterations = 0

		while (rendered < frameCount && guardIterations++ < MAX_LIVE_ITERATIONS) {
			if (liveState == LiveState.Stopped) {
				mixer.render(outStereo, rendered, frameCount - rendered, targetMasterVolume)
				return
			}
			val prepared = currentSequence
			if (prepared == null || prepared.sequence.lengthInBeats <= 0.0) {
				onLiveSequenceComplete()
				continue
			}

			val seqLen = prepared.sequence.lengthInBeats
			val hasQueued = queuedEnd || queuedPattern != null || queuedFill != null
			val nextQueuedBeat = if (hasQueued) queuedBoundaryBeat else Double.POSITIVE_INFINITY
			val nextHitBeat = if (nextHitIndex < prepared.hits.size)
				prepared.hits[nextHitIndex].beatOffset
			else
				Double.POSITIVE_INFINITY

			val targetBeat = minOf(seqLen, nextQueuedBeat, nextHitBeat)
			val deltaBeats = (targetBeat - sequenceBeatPos).coerceAtLeast(0.0)
			val samplesUntil = (deltaBeats / beatsPerSample).toInt()
			val remaining = frameCount - rendered

			if (samplesUntil >= remaining && deltaBeats > EPSILON) {
				mixer.render(outStereo, rendered, remaining, targetMasterVolume)
				sequenceBeatPos += remaining * beatsPerSample
				return
			}

			if (samplesUntil > 0) {
				mixer.render(outStereo, rendered, samplesUntil, targetMasterVolume)
				rendered += samplesUntil
				sequenceBeatPos = targetBeat
			}

			when {
				targetBeat >= seqLen - EPSILON -> {
					onLiveSequenceComplete()
				}
				hasQueued && targetBeat >= nextQueuedBeat - EPSILON -> {
					executeQueuedLiveAction()
				}
				else -> {
					fireLiveHitsAt(prepared, targetBeat)
				}
			}
		}

		if (rendered < frameCount)
			mixer.render(outStereo, rendered, frameCount - rendered, targetMasterVolume)
	}

	private fun fireLiveHitsAt(prepared: PreparedSequence, beat: Double) {
		val hits = prepared.hits
		val suppress = mutedUntilNextLoop && liveState == LiveState.Pattern
		while (nextHitIndex < hits.size && hits[nextHitIndex].beatOffset <= beat + EPSILON) {
			val hit = hits[nextHitIndex]
			if (!suppress)
				mixer.trigger(hit.pieceIndex, hit.velocity)
			nextHitIndex++
		}
	}

	private fun executeQueuedLiveAction() {
		queuedBoundaryBeat = Double.POSITIVE_INFINITY
		if (queuedEnd) {
			queuedEnd = false
			queuedPattern = null
			queuedFill = null
			val outro = config.program.outro
			if (outro != null && outro.lengthInBeats > 0.0)
				enterSequence(LiveState.Outro, outro, 0.0)
			else
				resetLiveState()
			return
		}

		val targetPattern = queuedPattern
		if (targetPattern != null) {
			queuedPattern = null
			queuedFill = null
			mutedUntilNextLoop = false
			val current = activePattern
			val samePattern = current != null && current.normalizedId == targetPattern.normalizedId
			val transition = if (samePattern)
				null
			else
				config.program.getTransition(current?.id, targetPattern.id)

			if (transition != null && transition.lengthInBeats > 0.0) {
				pendingPatternAfterSequence = targetPattern
				enterSequence(LiveState.Transition, transition, 0.0)
			} else {
				activePattern = targetPattern
				pendingPatternAfterSequence = null
				enterSequence(LiveState.Pattern, targetPattern, 0.0)
			}
			return
		}

		val fill = queuedFill
		if (fill != null) {
			queuedFill = null
			mutedUntilNextLoop = false
			val pattern = activePattern
			patternReturnBeatAfterFill = if (pattern != null && pattern.lengthInBeats > 0.0)
				positiveMod(sequenceBeatPos + fill.lengthInBeats, pattern.lengthInBeats)
			else
				0.0
			enterSequence(LiveState.Fill, fill, 0.0)
		}
	}

	private fun onLiveSequenceComplete() {
		when (liveState) {
			LiveState.Intro, LiveState.Transition -> {
				val next = pendingPatternAfterSequence ?: activePattern
				pendingPatternAfterSequence = null
				if (next != null) {
					activePattern = next
					mutedUntilNextLoop = false
					enterSequence(LiveState.Pattern, next, 0.0)
				} else {
					resetLiveState()
				}
			}

			LiveState.Fill -> {
				val pattern = activePattern
				if (pattern != null) {
					mutedUntilNextLoop = false
					enterSequence(LiveState.Pattern, pattern, patternReturnBeatAfterFill)
				} else {
					resetLiveState()
				}
			}

			LiveState.Pattern -> {
				if (queuedEnd || queuedPattern != null || queuedFill != null) {
					sequenceBeatPos = 0.0
					executeQueuedLiveAction()
				} else {
					mutedUntilNextLoop = false
					val pattern = activePattern
					if (pattern != null)
						enterSequence(LiveState.Pattern, pattern, 0.0)
					else
						resetLiveState()
				}
			}

			LiveState.Outro, LiveState.Stopped -> resetLiveState()
		}
	}

	private fun pickNextFill(pattern: DrumSequence?): DrumSequence? {
		val candidates = config.program.getFillsForPattern(pattern?.id)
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

	companion object {
		private const val DEFAULT_BPM = 120.0
		private const val EPSILON = 1e-6
		private const val BOUNDARY_SNAP_EPSILON = 0.05
		private const val MAX_LIVE_ITERATIONS = 512

		private fun positiveMod(value: Double, modulus: Double): Double {
			if (modulus <= 0.0) return 0.0
			val rem = value % modulus
			val wrapped = if (rem < 0.0) rem + modulus else rem
			return if (wrapped >= modulus - EPSILON) 0.0 else wrapped
		}

		private fun findFirstHitAtOrAfter(hits: Array<PreparedHit>, beat: Double): Int {
			var low = 0
			var high = hits.size
			while (low < high) {
				val mid = (low + high) ushr 1
				if (hits[mid].beatOffset < beat - EPSILON)
					low = mid + 1
				else
					high = mid
			}
			return low
		}

		private fun binarySearchEventIndex(events: List<ScheduledDrumEvent>, sampleIndex: Long): Int {
			var low = 0
			var high = events.size
			while (low < high) {
				val mid = (low + high) ushr 1
				if (events[mid].sampleIndex < sampleIndex)
					low = mid + 1
				else
					high = mid
			}
			return low
		}
	}
}
