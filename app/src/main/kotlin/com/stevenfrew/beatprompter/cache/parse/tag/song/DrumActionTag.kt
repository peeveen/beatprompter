package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.Tag
import com.stevenfrew.beatprompter.midi.EventOffset
import com.stevenfrew.beatprompter.song.event.DrumEvent

/**
 * Base class for song-level drum action tags (`{drum_pattern}`, `{drum_fill}`, `{drum_break}`,
 * `{drum_end}`) that convert into a scheduled [DrumEvent]. Only tags with [allowOffset] enabled
 * (`{drum_fill}` and `{drum_break}`) accept `;` beat offsets (`>` / `<`).
 */
abstract class DrumActionTag protected constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String = "",
	allowOffset: Boolean = false
) : Tag(name, lineNumber, position) {
	protected val payload: String
	val offset: EventOffset

	init {
		if (allowOffset) {
			val semiParts = value.split(";").map { it.trim() }
			if (semiParts.size > 2)
				throw MalformedTagException(R.string.multiple_semi_colons_in_midi_tag)
			payload = semiParts[0]
			offset = if (semiParts.size == 2)
				try {
					EventOffset.parse(semiParts[1], lineNumber, allowMilliseconds = false)
				} catch (e: IllegalArgumentException) {
					throw MalformedTagException(e.message)
				}
			else
				EventOffset(lineNumber)
		} else {
			if (';' in value)
				throw MalformedTagException(R.string.drums_invalid_directive, value)
			payload = value.trim()
			offset = EventOffset(lineNumber)
		}
	}

	abstract fun toDrumEvent(time: Long): DrumEvent
}
