package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.Tag

/**
 * A description of a parsing error that can be shown to the user.
 */
class ContentParsingError internal constructor(
	val lineNumber: Int,
	val sourceFile: String?,
	val message: String,
	val blocksAutoSync: Boolean = true
) {

	internal constructor(
		lineNumber: Int,
		sourceFile: String?,
		resourceId: Int,
		vararg args: Any,
		blocksAutoSync: Boolean = true
	) : this(lineNumber, sourceFile, BeatPrompter.appResources.getString(resourceId, *args), blocksAutoSync)

	internal constructor(lineNumber: Int, resourceId: Int, vararg args: Any, blocksAutoSync: Boolean = true)
		: this(lineNumber, null, resourceId, *args, blocksAutoSync = blocksAutoSync)

	internal constructor(tag: Tag, t: Throwable, blocksAutoSync: Boolean = blocksForThrowable(t))
		: this(tag.lineNumber, tag.sourceFile, t.message ?: t.toString(), blocksAutoSync)

	internal constructor(
		lineNumber: Int,
		sourceFile: String?,
		t: Throwable,
		blocksAutoSync: Boolean = blocksForThrowable(t)
	) : this(lineNumber, sourceFile, t.message ?: t.toString(), blocksAutoSync)

	internal constructor(lineNumber: Int, t: Throwable, blocksAutoSync: Boolean = blocksForThrowable(t))
		: this(lineNumber, null, t.message ?: t.toString(), blocksAutoSync)

	internal constructor(tag: Tag, resourceId: Int, vararg args: Any, blocksAutoSync: Boolean = true)
		: this(tag.lineNumber, tag.sourceFile, resourceId, *args, blocksAutoSync = blocksAutoSync)

	internal constructor(resourceId: Int, vararg args: Any, blocksAutoSync: Boolean = true)
		: this(-1, null, resourceId, *args, blocksAutoSync = blocksAutoSync)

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
		this === other || (other is ContentParsingError && javaClass == other.javaClass &&
			message == other.message && lineNumber == other.lineNumber && sourceFile == other.sourceFile)

	companion object {
		private fun blocksForThrowable(t: Throwable): Boolean =
			(t as? MalformedTagException)?.blocksAutoSync ?: true
	}
}
