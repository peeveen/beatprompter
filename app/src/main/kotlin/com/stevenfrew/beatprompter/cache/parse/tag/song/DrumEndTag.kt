package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.song.event.DrumEvent
import com.stevenfrew.beatprompter.song.event.DrumEventAction

/**
 * Song tag that triggers the drum file's outro (if any) and stops drum playback (`{drum_end}`).
 */
@TagName("drum_end", "drumend")
@TagType(Type.Directive)
class DrumEndTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int
) : DrumActionTag(name, lineNumber, position) {
	override fun toDrumEvent(time: Long): DrumEvent =
		DrumEvent(time, DrumEventAction.End)
}
