package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagParsingUtility
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.song.event.DrumEvent
import com.stevenfrew.beatprompter.song.event.DrumEventAction
import com.stevenfrew.beatprompter.util.splitAndTrim

/**
 * Song tag that starts or switches to the named drum pattern (`{drum_pattern:n}`), with an
 * optional second boolean parameter (`{drum_pattern:n, false}`) to skip the intro or lead-in transition.
 */
@TagName("drum_pattern", "drumpattern")
@TagType(Type.Directive)
class DrumPatternTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : DrumActionTag(name, lineNumber, position, value) {
	val patternId: String
	val playTransition: Boolean

	init {
		val parts = payload.splitAndTrim(",").filter { it.isNotEmpty() }
		if (parts.isEmpty() || parts.size > 2)
			throw MalformedTagException(R.string.drums_invalid_directive, value)
		patternId = parts[0]
		playTransition = parts.size != 2 || TagParsingUtility.parseBooleanValue(parts[1])
	}

	override fun toDrumEvent(time: Long): DrumEvent =
		DrumEvent(time, DrumEventAction.SelectPattern(patternId, playTransition))
}
