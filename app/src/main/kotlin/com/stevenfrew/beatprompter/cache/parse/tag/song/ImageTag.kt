package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.tag.DisallowedLineContent
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.NoOtherLineContent
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.Timing
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.Visible
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.graphics.ImageScalingMode
import com.stevenfrew.beatprompter.util.splitAndTrim
import java.io.File
import java.util.Locale

@Timing
@OncePerLine
@Visible
@NoOtherLineContent(DisallowedLineContent.VisibleContent)
@TagName("image")
@TagType(Type.Directive)
/**
 * Tag that defines an image to use for the current line instead of text.
 */
class ImageTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ValueTag(name, lineNumber, position, value) {
	val filename: String
	val scalingMode: ImageScalingMode
	var isOptional: Boolean

	init {
		val bits = value.splitAndTrim(":")
		val rawFilename = File(bits[0]).name
		isOptional = rawFilename.endsWith("?")
		filename = if (isOptional) rawFilename.dropLast(1) else rawFilename
		scalingMode =
			if (bits.size > 1)
				parseImageScalingMode(bits[1])
			else
				ImageScalingMode.Stretch
	}

	companion object {
		fun parseImageScalingMode(value: String): ImageScalingMode =
			try {
				val locale = Locale.getDefault()
				ImageScalingMode.valueOf(value.lowercase()
					.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() })
			} catch (_: Exception) {
				throw MalformedTagException(R.string.unknown_image_scaling_mode)
			}
	}
}
