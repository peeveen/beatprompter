package com.stevenfrew.beatprompter.song.event

import com.stevenfrew.beatprompter.midi.EventOffset

/**
 * A song-timeline event representing a scripted drum machine tag (`{drum_pattern}`, `{drum_fill}`,
 * `{drum_break}`, or `{drum_end}`) and its optional [EventOffset].
 */
class DrumEvent(
	time: Long,
	val action: DrumEventAction,
	val offset: EventOffset = EventOffset(0)
) : BaseEvent(time) {
	override fun offset(nanoseconds: Long): BaseEvent =
		DrumEvent(eventTime + nanoseconds, action, offset)
}
