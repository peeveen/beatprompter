package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.DisallowedLineContent
import com.stevenfrew.beatprompter.cache.parse.tag.NoOtherLineContent
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.Tag
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.TagParsingUtility
import com.stevenfrew.beatprompter.cache.parse.tag.Timing
import com.stevenfrew.beatprompter.cache.parse.tag.Visible
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.util.splitAndTrim

enum class TabMode {
	Static,
	Animated
}

@Timing
@OncePerLine
@Visible
@NoOtherLineContent(DisallowedLineContent.VisibleContent)
@TagName("start_of_tab", "startoftab", "sot")
@TagType(Type.Directive)
/**
 * Tag that marks the start of a guitar tablature section.
 */
class StartOfTabTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	val value: String = "",
	sourceFile: String? = null
) : Tag(name, lineNumber, position, sourceFile) {
	val tabMode: TabMode
	val stepDelayMillis: Long

	init {
		val bits = value.splitAndTrim(",")
		val modeStr = bits.firstOrNull() ?: ""
		tabMode = if (modeStr.equals("animated", ignoreCase = true)) TabMode.Animated else TabMode.Static
		stepDelayMillis = if (bits.size > 1 && bits[1].isNotBlank())
			TagParsingUtility.parseIntegerValue(bits[1], MIN_TAB_DELAY_MS, MAX_TAB_DELAY_MS).toLong()
		else
			DEFAULT_TAB_DELAY_MS
	}

	companion object {
		const val MIN_TAB_DELAY_MS = 50
		const val MAX_TAB_DELAY_MS = 5000
		const val DEFAULT_TAB_DELAY_MS = 400L
	}
}
