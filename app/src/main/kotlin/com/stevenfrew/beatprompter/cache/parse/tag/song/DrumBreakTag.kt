package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagParsingUtility
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.song.event.DrumEvent
import com.stevenfrew.beatprompter.song.event.DrumEventAction

/**
 * Song tag that silences drum hits until beat 1 of the next pattern loop (`{drum_break}`), with
 * optional `true`/`cut` or `false`/`ring` override and `;` beat offset (`>` / `<`).
 */
@TagName("drum_break", "drumbreak")
@TagType(Type.Directive)
class DrumBreakTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String = ""
) : DrumActionTag(name, lineNumber, position, value, allowOffset = true) {
	val cutRinging: Boolean? = payload.takeIf { it.isNotBlank() }?.let { arg ->
		when (arg.lowercase()) {
			"cut" -> true
			"ring" -> false
			else -> TagParsingUtility.parseBooleanValue(arg)
		}
	}

	override fun toDrumEvent(time: Long): DrumEvent =
		DrumEvent(time, DrumEventAction.Break(cutRinging), offset.copy(sourceFile = sourceFile))
}
