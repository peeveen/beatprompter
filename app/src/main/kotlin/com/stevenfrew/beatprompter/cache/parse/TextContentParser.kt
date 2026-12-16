package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.Cache
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.SourceLine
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
import com.stevenfrew.beatprompter.util.normalize
import com.stevenfrew.beatprompter.util.removeControlCharacters
import com.stevenfrew.beatprompter.util.splitAndTrim
import org.w3c.dom.Element
import java.lang.reflect.InvocationTargetException
import kotlin.reflect.KClass
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.primaryConstructor

/**
 * Base class for text file parsers.
 */
abstract class TextContentParser<TFileResult>(
	protected val contentProvider: TextContentProvider,
	private val reportUnexpectedTags: Boolean,
	private val useUnicodeEllipsis: Boolean,
	private val trimTrailingPunctuation: Boolean,
	private vararg val tagFinders: TagFinder
) : ContentParser<TFileResult> {
	private data class PendingLine(
		val sourceLine: SourceLine,
		val includeStack: Set<String>
	)

	protected open val isExcludingLines: Boolean get() = false
	protected open val includeGlobalFragment: Boolean get() = false
	protected open fun isInConditionalSection(line: TextContentLine<TFileResult>): Boolean = false

	override fun parse(element: Element?): TFileResult {
		val tagParseHelper = TagParsingUtility.getTagParsingHelper(this)
		val fileTags = mutableSetOf<KClass<out Tag>>()
		val livePairings = mutableSetOf<Pair<KClass<out Tag>, KClass<out Tag>>>()
		val pendingLines = ArrayDeque<PendingLine>()
		val unexpandedSourceLines = contentProvider.getUnexpandedSourceLines()
		if (includeGlobalFragment && unexpandedSourceLines.isNotEmpty())
			pendingLines.addLast(PendingLine(SourceLine("{include: Global?}", 1, null), emptySet()))
		unexpandedSourceLines.forEach {
			pendingLines.addLast(PendingLine(it, emptySet()))
		}
		while (pendingLines.isNotEmpty()) {
			val current = pendingLines.removeFirst()
			val sourceLine = current.sourceLine
			val lineNumber = sourceLine.lineNumber
			val sourceFile = sourceLine.sourceFile
			val txt = sourceLine.text.trim().removeControlCharacters()

			// Ignore empty lines and comments
			if (txt.isEmpty() || txt.startsWith('#'))
				continue

			val includeMatch = CachedFile.INCLUDE_TAG_REGEX.find(txt)
			if (includeMatch != null) {
				expandIncludeMatch(includeMatch, txt, current, pendingLines)
				continue
			}

			val processedTxt = preprocessLine(txt, lineNumber, sourceFile)
			if (processedTxt != txt && CachedFile.INCLUDE_TAG_REGEX.containsMatchIn(processedTxt)) {
				pendingLines.addFirst(PendingLine(sourceLine.copy(text = processedTxt), current.includeStack))
				continue
			}

			val textLine = TextContentLine(
				processedTxt,
				lineNumber,
				sourceFile,
				tagParseHelper,
				this,
				useUnicodeEllipsis,
				trimTrailingPunctuation
			)
				val inConditionalSection = isInConditionalSection(textLine)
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
					if (!inConditionalSection)
						fileTags.add(tagClass)
					lineTags.add(tagClass)
					if (isOncePerFile && !inConditionalSection && alreadyUsedInFile)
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
		return getResult()
	}

	private fun expandIncludeMatch(
		includeMatch: MatchResult,
		txt: String,
		current: PendingLine,
		pendingLines: ArrayDeque<PendingLine>
	) {
		val sourceLine = current.sourceLine
		val lineNumber = sourceLine.lineNumber
		val sourceFile = sourceLine.sourceFile
		val fullTag = includeMatch.value
		val tagIndex = includeMatch.range.first
		val prefix = txt.substring(0, tagIndex)
		val suffix = txt.substring(tagIndex + fullTag.length)

		if (isExcludingLines) {
			val remaining = prefix + suffix
			if (remaining.isNotBlank())
				pendingLines.addFirst(PendingLine(sourceLine.copy(text = remaining), current.includeStack))
			return
		}

		val resolvedTagContent = preprocessLine(includeMatch.groupValues[1], lineNumber, sourceFile).trim()
		val tokens = resolvedTagContent.splitAndTrim(",")
		val rawFragmentName = tokens.firstOrNull() ?: ""
		val isOptionalInclude = rawFragmentName.endsWith("?")
		val fragmentName =
			if (isOptionalInclude) rawFragmentName.dropLast(1).trim() else rawFragmentName
		val parameters = tokens.drop(1)
		val normalized = fragmentName.normalize()

		val expandedLines = mutableListOf<PendingLine>()

		if (PLACEHOLDER_REGEX.containsMatchIn(rawFragmentName)) {
			// Unresolved placeholder already reported by preprocessLine; strip the include tag.
			val remaining = prefix + suffix
			if (remaining.isNotBlank())
				expandedLines.add(PendingLine(sourceLine.copy(text = remaining), current.includeStack))
		} else if (fragmentName.isBlank()) {
			if (!isOptionalInclude)
				addError(
					ContentParsingError(
						lineNumber = lineNumber,
						sourceFile = sourceFile,
						resourceId = R.string.fragment_not_found_error,
						fragmentName
					)
				)
			val remaining = prefix + suffix
			if (remaining.isNotBlank())
				expandedLines.add(PendingLine(sourceLine.copy(text = remaining), current.includeStack))
		} else if (current.includeStack.contains(normalized)) {
			addError(
				ContentParsingError(
					lineNumber = lineNumber,
					sourceFile = sourceFile,
					resourceId = R.string.circular_include_error,
					fragmentName
				)
			)
			val remaining = prefix + suffix
			if (remaining.isNotBlank())
				expandedLines.add(PendingLine(sourceLine.copy(text = remaining), current.includeStack))
		} else {
			val fragmentFile = Cache.getFragment(fragmentName)
			if (fragmentFile == null) {
				if (!isOptionalInclude)
					addError(
						ContentParsingError(
							lineNumber = lineNumber,
							sourceFile = sourceFile,
							resourceId = R.string.fragment_not_found_error,
							fragmentName
						)
					)
				val remaining = prefix + suffix
				if (remaining.isNotBlank())
					expandedLines.add(PendingLine(sourceLine.copy(text = remaining), current.includeStack))
			} else {
				val fragSourceLines =
					CachedFile.applyFragmentParameters(fragmentFile.getRawSourceLines(), parameters)
				val childStack = current.includeStack + normalized
				if (fragSourceLines.isEmpty()) {
					val remaining = prefix + suffix
					if (remaining.isNotBlank())
						expandedLines.add(PendingLine(sourceLine.copy(text = remaining), current.includeStack))
				} else if (fragSourceLines.size == 1) {
					val firstFrag = fragSourceLines.first()
					val stack =
						if (suffix.isNotBlank() &&
							CachedFile.INCLUDE_TAG_REGEX.containsMatchIn(suffix) &&
							!CachedFile.INCLUDE_TAG_REGEX.containsMatchIn(firstFrag.text) &&
							!PLACEHOLDER_REGEX.containsMatchIn(firstFrag.text)
						)
							current.includeStack
						else
							childStack
					expandedLines.add(
						PendingLine(firstFrag.copy(text = prefix + firstFrag.text + suffix), stack)
					)
				} else {
					fragSourceLines.forEachIndexed { idx, fragLine ->
						when (idx) {
							0 -> expandedLines.add(
								PendingLine(fragLine.copy(text = prefix + fragLine.text), childStack)
							)

							fragSourceLines.size - 1 -> {
								val stack =
									if (suffix.isNotBlank() &&
										CachedFile.INCLUDE_TAG_REGEX.containsMatchIn(suffix) &&
										!CachedFile.INCLUDE_TAG_REGEX.containsMatchIn(fragLine.text) &&
										!PLACEHOLDER_REGEX.containsMatchIn(fragLine.text)
									)
										current.includeStack
									else
										childStack
								expandedLines.add(
									PendingLine(fragLine.copy(text = fragLine.text + suffix), stack)
								)
							}

							else -> expandedLines.add(PendingLine(fragLine, childStack))
						}
					}
				}
			}
		}

		for (i in expandedLines.lastIndex downTo 0)
			pendingLines.addFirst(expandedLines[i])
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
			else if (!isExcludingLines)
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
		val PLACEHOLDER_REGEX = Regex("""\[\[([^]]+)]]""")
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
						return call(*args.toTypedArray<Any?>()).also { it.sourceFile = sourceFile }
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
