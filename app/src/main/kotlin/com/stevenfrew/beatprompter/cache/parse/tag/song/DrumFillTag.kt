package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.song.event.DrumEvent
import com.stevenfrew.beatprompter.song.event.DrumEventAction

/**
 * Song tag that triggers an associated fill (`{drum_fill}`) or a specific fill (`{drum_fill:id}`),
 * with optional `;` beat offset (`>` / `<`).
 */
@TagName("drum_fill", "drumfill")
@TagType(Type.Directive)
class DrumFillTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String = ""
) : DrumActionTag(name, lineNumber, position, value, allowOffset = true) {
	val fillId: String? = payload.takeIf { it.isNotBlank() }

	override fun toDrumEvent(time: Long): DrumEvent =
		DrumEvent(time, DrumEventAction.Fill(fillId), offset.copy(sourceFile = sourceFile))
}
