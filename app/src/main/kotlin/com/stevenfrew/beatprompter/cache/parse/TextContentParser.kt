package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.parse.tag.EndedBy
import com.stevenfrew.beatprompter.cache.parse.tag.LineExclusive
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerFile
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.StartedBy
import com.stevenfrew.beatprompter.cache.parse.tag.Tag
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagParsingHelper
import com.stevenfrew.beatprompter.cache.parse.tag.TagParsingUtility
import com.stevenfrew.beatprompter.cache.parse.tag.find.FoundTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.TagFinder
import com.stevenfrew.beatprompter.util.removeControlCharacters
import org.w3c.dom.Element
import java.lang.reflect.InvocationTargetException
import kotlin.reflect.KClass
import kotlin.reflect.KParameter
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.primaryConstructor

/**
 * Base class for text file parsers.
 */
abstract class TextContentParser<TFileResult>(
	private val contentProvider: TextContentProvider,
	private val reportUnexpectedTags: Boolean,
	private val useUnicodeEllipsis: Boolean,
	private val trimTrailingPunctuation: Boolean,
	private vararg val tagFinders: TagFinder
) : ContentParser<TFileResult> {
	override fun parse(element: Element?): TFileResult {
		val tagParseHelper = TagParsingUtility.getTagParsingHelper(this)
		val fileTags = mutableSetOf<KClass<out Tag>>()
		val livePairings = mutableSetOf<Pair<KClass<out Tag>, KClass<out Tag>>>()
		val sourceLines = contentProvider.getSourceLines()
		if (contentProvider is CachedFile) {
			contentProvider.includeErrors.forEach { e ->
				val lineNum = e.sourceLine?.lineNumber ?: 1
				val srcFile = e.sourceLine?.sourceFile
				when (e) {
					is CircularIncludeException -> addError(ContentParsingError(lineNumber = lineNum, sourceFile = srcFile, resourceId = R.string.circular_include_error, e.fragmentName))
					is FragmentNotFoundException -> addError(ContentParsingError(lineNumber = lineNum, sourceFile = srcFile, resourceId = R.string.fragment_not_found_error, e.fragmentName))
				}
			}
		}
		sourceLines.forEach { sourceLine ->
			val lineNumber = sourceLine.lineNumber
			val sourceFile = sourceLine.sourceFile
			val txt = sourceLine.text.trim().removeControlCharacters()

			// Ignore empty lines and comments
			if (txt.isNotEmpty() && !txt.startsWith('#')) {
				val processedTxt = preprocessLine(txt, lineNumber, sourceFile)
				val textLine = TextContentLine(
					processedTxt,
					lineNumber,
					sourceFile,
					tagParseHelper,
					this,
					useUnicodeEllipsis,
					trimTrailingPunctuation
				)
				val lineTags = mutableSetOf<KClass<out Tag>>()
				textLine.tags.forEach { tag ->
					val tagClass = tag::class
					val isOncePerFile = tagClass.findAnnotation<OncePerFile>() != null
					val isOncePerLine = tagClass.findAnnotation<OncePerLine>() != null
					val startedByAnnotation = tagClass.findAnnotation<StartedBy>()
					val endedByAnnotation = tagClass.findAnnotation<EndedBy>()
					val lineExclusiveTags = tagClass.annotations.filterIsInstance<LineExclusive>()
					val alreadyUsedInFile = fileTags.contains(tagClass)
					val alreadyUsedInLine = lineTags.contains(tagClass)
					fileTags.add(tagClass)
					lineTags.add(tagClass)
					if (isOncePerFile && alreadyUsedInFile)
						addError(ContentParsingError(tag, R.string.tag_used_multiple_times_in_file, tag.name))
					if (isOncePerLine && alreadyUsedInLine)
						addError(ContentParsingError(tag, R.string.tag_used_multiple_times_in_line, tag.name))
					if (startedByAnnotation != null) {
						val startedByClass = startedByAnnotation.startedBy
						val startedByEndedByAnnotation = startedByClass.findAnnotation<EndedBy>()!!
						val endedByClass = startedByEndedByAnnotation.endedBy
						if (!livePairings.remove(startedByClass to endedByClass))
							addError(
								ContentParsingError(
									tag,
									R.string.ending_tag_found_before_starting_tag,
									tag.name
								)
							)
					} else if (endedByAnnotation != null) {
						val endedByClass = endedByAnnotation.endedBy
						val endedByStartedByAnnotation = endedByClass.findAnnotation<StartedBy>()!!
						val startedByClass = endedByStartedByAnnotation.startedBy
						val pairing = startedByClass to endedByClass
						if (livePairings.contains(pairing))
							addError(
								ContentParsingError(
									tag,
									R.string.starting_tag_found_after_starting_tag,
									tag.name
								)
							)
						else
							livePairings.add(pairing)
					}
					lineExclusiveTags.forEach {
						if (lineTags.contains(it.cannotShareWith))
							addError(
								ContentParsingError(
									tag, R.string.tag_cant_share_line_with,
									tag.name,
									it.cannotShareWith.findAnnotation<TagName>()!!.names.first()
								)
							)
					}
				}
				parseLine(textLine)
			}
		}
		return getResult()
	}

	abstract fun getResult(): TFileResult

	abstract fun parseLine(line: TextContentLine<TFileResult>): Boolean

	open fun resolvePlaceholder(placeholderName: String, lineNumber: Int): String? = null

	private fun preprocessLine(line: String, lineNumber: Int, sourceFile: String? = null): String {
		var result = line
		PLACEHOLDER_REGEX.findAll(line).forEach { match ->
			val fullPlaceholder = match.value
			val placeholderName = match.groupValues[1].trim()
			val resolvedValue = resolvePlaceholder(placeholderName, lineNumber)
			if (resolvedValue != null)
				result = result.replace(fullPlaceholder, resolvedValue, ignoreCase = true)
			else
				addError(
					ContentParsingError(
						lineNumber,
						sourceFile,
						R.string.placeholder_not_yet_available,
						fullPlaceholder
					)
				)
		}
		return result
	}

	companion object {
		private val PLACEHOLDER_REGEX = Regex("""\[\[([^]]+)]]""")
	}

	fun parseTag(
		foundTag: FoundTag,
		lineNumber: Int,
		sourceFile: String?,
		parseHelper: TagParsingHelper<TFileResult>
	): Tag? {
		// Should we ignore this tag?
		if (!parseHelper.ignoreTagNames.contains(foundTag.name)) {
			// Nope, better parse it!
			val tagClass = parseHelper.nameToClassMap[foundTag.type to foundTag.name]
				?: parseHelper.noNameToClassMap[foundTag.type]
			if (tagClass != null) {
				// We found a match!
				// Construct a tag of this class
				try {
					tagClass.primaryConstructor?.apply {
						val args = parameters.map { param ->
							when (param.name) {
								"name", "chordText" -> foundTag.name
								"lineNumber" -> lineNumber
								"position" -> foundTag.start
								"sourceFile" -> sourceFile
								else -> foundTag.value
							}
						}
						return call(*args.toTypedArray<Any?>())
					}
				} catch (ite: InvocationTargetException) {
					throw ite.targetException
				}
			} else if (reportUnexpectedTags)
				throw MalformedTagException(R.string.unexpected_tag_in_file, foundTag.name)
		}
		return null
	}

	fun findFirstTag(text: String): FoundTag? =
		tagFinders
			.mapNotNull { it.findTag(text) }
			.minByOrNull { it.start }

	private val errorList = mutableListOf<ContentParsingError>()
	val errors: List<ContentParsingError> get() = errorList
	fun addError(error: ContentParsingError) = errorList.add(error)
}
