package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.cache.parse.tag.Tag

/**
 * A description of a parsing error that can be shown to the user.
 */
class ContentParsingError private constructor(
	val lineNumber: Int,
	val sourceFile: String?,
	val message: String
) {

	internal constructor(lineNumber: Int, sourceFile: String?, resourceId: Int, vararg args: Any)
		: this(lineNumber, sourceFile, BeatPrompter.appResources.getString(resourceId, *args))

	internal constructor(lineNumber: Int, resourceId: Int, vararg args: Any)
		: this(lineNumber, null, resourceId, *args)

	internal constructor(tag: Tag, t: Throwable)
		: this(tag.lineNumber, tag.sourceFile, t.message ?: t.toString())

	internal constructor(lineNumber: Int, sourceFile: String?, t: Throwable)
		: this(lineNumber, sourceFile, t.message ?: t.toString())

	internal constructor(lineNumber: Int, t: Throwable)
		: this(lineNumber, null, t.message ?: t.toString())

	internal constructor(tag: Tag, resourceId: Int, vararg args: Any)
		: this(tag.lineNumber, tag.sourceFile, resourceId, *args)

	internal constructor(resourceId: Int, vararg args: Any)
		: this(-1, null, resourceId, *args)

	override fun toString(): String {
		val prefix = when {
			sourceFile != null && lineNumber != -1 -> "$sourceFile ($lineNumber): "
			sourceFile != null -> "$sourceFile: "
			lineNumber != -1 -> "$lineNumber: "
			else -> ""
		}
		return "$prefix$message"
	}

	override fun hashCode(): Int = (31 * lineNumber.hashCode() + (sourceFile?.hashCode() ?: 0)) * 31 + message.hashCode()

	override fun equals(other: Any?): Boolean =
		if (this === other) true
		else if (javaClass != other?.javaClass) false
		else (other as ContentParsingError).let {
			if (message != other.message)
				false
			else if (lineNumber != other.lineNumber)
				false
			else if (sourceFile != other.sourceFile)
				false
			else
				true
		}
}
