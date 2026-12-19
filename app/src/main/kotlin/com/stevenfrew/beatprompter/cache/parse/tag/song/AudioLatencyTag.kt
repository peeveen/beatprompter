package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.OncePerFile
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagParsingUtility
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.Timing
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@Timing
@OncePerFile
@TagName("audiolatency", "audio_latency")
@TagType(Type.Directive)
/**
 * Tag that defines audio latency in milliseconds.
 */
class AudioLatencyTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ValueTag(name, lineNumber, position, value) {
	val audioLatency: Int = TagParsingUtility.parseIntegerValue(value, MIN_VALUE, MAX_VALUE)

	companion object {
		const val MIN_VALUE = 0
		const val MAX_VALUE = 10000
	}
}
