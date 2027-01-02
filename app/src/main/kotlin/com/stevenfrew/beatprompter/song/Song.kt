package com.stevenfrew.beatprompter.song

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import com.stevenfrew.beatprompter.cache.AudioFile
import com.stevenfrew.beatprompter.comm.midi.message.MidiMessage
import com.stevenfrew.beatprompter.drums.DrumTrackConfig
import com.stevenfrew.beatprompter.graphics.DisplaySettings
import com.stevenfrew.beatprompter.graphics.Rect
import com.stevenfrew.beatprompter.graphics.ScreenComment
import com.stevenfrew.beatprompter.graphics.ScreenString
import com.stevenfrew.beatprompter.midi.BeatBlock
import com.stevenfrew.beatprompter.midi.alias.AliasSet
import com.stevenfrew.beatprompter.song.event.AudioEvent
import com.stevenfrew.beatprompter.song.event.LineEvent
import com.stevenfrew.beatprompter.song.event.LinkedEvent
import com.stevenfrew.beatprompter.song.line.Line
import com.stevenfrew.beatprompter.util.Utils
import com.stevenfrew.beatprompter.util.splitAndTrim
import java.util.UUID

class Song(
	val songInfo: SongInfo,
	val displaySettings: DisplaySettings,
	firstEvent: LinkedEvent,
	internal val lines: List<Line>,
	internal val audioEvents: List<AudioEvent>,
	val initialMidiMessages: List<MidiMessage>,
	private val beatBlocks: List<BeatBlock>,
	val sendMidiClock: Boolean,
	val startScreenStrings: List<ScreenString>,
	val nextSongString: ScreenString?,
	val totalStartScreenTextHeight: Int,
	val wasStartedByBandLeader: Boolean,
	val nextSong: String,
	val displayOffset: Int,
	val height: Int,
	val scrollEndPixel: Int,
	val noScrollLines: List<Line>,
	val beatCounterRect: Rect,
	val beatCounterTextOverlayScreenString: ScreenString,
	val songTitleHeaderLocation: PointF,
	val loadId: UUID,
	internal val audioLatency: Int,
	val activeMidiAliasSets: Set<AliasSet>,
	val mutedFromStart: Boolean = false,
	val bpm: Double = songInfo.bpm,
	val syncedSongContent: String? = null,
	val manualClockBpm: Double = 0.0,
	val drumTrackConfig: DrumTrackConfig? = null
) {
	val effectiveManualClockBpm: Double
		get() = if (manualClockBpm > 0.0) manualClockBpm else bpm
	internal var currentLine: Line = lines.first()
	internal var currentEvent = firstEvent // Last event that executed.
	private var nextEvent: LinkedEvent? = firstEvent.nextEvent // Upcoming event.
	private val numberOfMidiBeatBlocks = beatBlocks.size

	var cancelled = false
	val smoothMode: Boolean =
		lines.any { it.scrollMode === ScrollingMode.Smooth }
	val manualMode: Boolean = lines.all { it.scrollMode === ScrollingMode.Manual }
	val mixedMode: Boolean =
		lines.any { it.scrollMode === ScrollingMode.Beat } &&
			lines.any { it.scrollMode === ScrollingMode.Manual }
	internal val backingTrack = findBackingTrack(firstEvent)

	private fun getProgressLineEvent(event: LinkedEvent): LineEvent? {
		var nextEvent: LinkedEvent? = event
		val latencyCompensatedEventTime = event.time + Utils.milliToNano(audioLatency)
		// Look at events where the time is the SAME as the progress event, or
		// the same with audio latency compensation.
		while (nextEvent != null) {
			val nextEventEvent = nextEvent.event
			if (nextEventEvent is LineEvent)
				if (nextEvent.time == latencyCompensatedEventTime) // This is the line
					return nextEventEvent
				else // Found a line event with a daft time
					break
			nextEvent = nextEvent.nextEvent
		}
		// Nothing else for it, use the previous line
		return event.previousLineEvent
	}

	private val lastManualSectionFirstLine: Line?
		get() = if (lines.isNotEmpty() && lines.last().scrollMode === ScrollingMode.Manual) {
			var l = lines.last()
			while (l.previousLine != null && l.previousLine!!.scrollMode === ScrollingMode.Manual)
				l = l.previousLine!!
			l
		} else null

	internal fun setProgress(nano: Long) {
		val e = currentEvent
		val newCurrentEvent = e.findLatestEventOnOrBefore(nano)
		currentEvent = newCurrentEvent
		nextEvent = currentEvent.nextEvent
		val lastManual = lastManualSectionFirstLine
		if (lastManual != null && nano >= lastManual.lineTime)
			currentLine = lastManual
		else {
			val lineEvent = getProgressLineEvent(newCurrentEvent)
			currentLine = lineEvent?.line ?: lines.first()
		}
	}

	internal fun getNextEvent(time: Long): LinkedEvent? =
		if (nextEvent != null && nextEvent!!.time <= time) {
			currentEvent = nextEvent!!
			nextEvent = nextEvent!!.nextEvent
			currentEvent
		} else null

	internal fun getTimeFromPixel(pixel: Int): Long =
		if (pixel == 0) 0 else currentLine.getTimeFromPixel(pixel)

	internal fun getPixelFromTime(time: Long): Int =
		if (time == 0L) 0 else currentLine.getPixelFromTime(time)

	internal fun recycleGraphics() =
		lines.forEach {
			it.recycleGraphics()
		}

	internal fun getMIDIBeatTime(beat: Int): Long {
		repeat(numberOfMidiBeatBlocks) {
			val [blockStartTime, midiBeatCount, nanoPerBeat] = beatBlocks[it]
			if (midiBeatCount <= beat && (it + 1 == numberOfMidiBeatBlocks || beatBlocks[it + 1].midiBeatCount > beat))
				return (blockStartTime + nanoPerBeat * (beat - midiBeatCount)).toLong()
		}
		return 0
	}

	class Comment internal constructor(
		var text: String,
		audience: List<String>,
		val textColor: Int,
		screenSize: Rect,
		paint: Paint
	) {
		private val commentAudience = audience
		private val commentGraphic = ScreenComment(text, screenSize, paint)

		fun isIntendedFor(audience: String): Boolean =
			commentAudience.isEmpty() ||
				audience.isBlank() ||
				audience.lowercase().splitAndTrim(",").intersect(commentAudience.toSet()).any()

		fun draw(canvas: Canvas, paint: Paint) =
			commentGraphic.draw(canvas, paint, textColor)
	}

	companion object {
		private fun findBackingTrack(firstEvent: LinkedEvent): AudioFile? {
			// Find the backing track (if any)
			var thisEvent: LinkedEvent? = firstEvent
			while (thisEvent != null) {
				val innerEvent = thisEvent.event
				if (innerEvent is AudioEvent && innerEvent.isBackingTrack)
					return innerEvent.audioFile
				thisEvent = thisEvent.nextEvent
			}
			return null
		}
	}
}
