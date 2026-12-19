package com.stevenfrew.beatprompter.cache.parse.tag.midi.palette

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagParsingUtility
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@OncePerLine
@TagName("button")
@TagType(Type.Directive)
class PaletteButtonTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ValueTag(name, lineNumber, position, value) {
	val commandName: String
	val label: String?
	val color: Int?

	init {
		val parts = value.split(",").map { it.trim() }
		if (parts.size > 3)
			throw MalformedTagException(R.string.palette_button_too_many_parameters)
		commandName = parts[0]
		if (commandName.isBlank())
			throw MalformedTagException(R.string.palette_button_without_command_name)
		when (parts.size) {
			1 -> {
				label = null
				color = null
			}
			2 -> {
				val second = parts[1]
				if (second.isEmpty()) {
					label = null
					color = null
				} else if (second.startsWith("#")) {
					label = null
					color = TagParsingUtility.parseColourValue(second)
				} else {
					label = second
					color = null
				}
			}
			else -> {
				label = parts[1].ifEmpty { null }
				color = parts[2].ifEmpty { null }?.let { TagParsingUtility.parseColourValue(it) }
			}
		}
	}
}
