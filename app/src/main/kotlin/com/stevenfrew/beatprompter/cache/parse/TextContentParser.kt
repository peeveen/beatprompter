package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.Cache
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.SourceLine
import com.stevenfrew.beatprompter.cache.parse.tag.DisallowedLineContent
import com.stevenfrew.beatprompter.cache.parse.tag.EndedBy
import com.stevenfrew.beatprompter.cache.parse.tag.LineExclusive
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.NoOtherLineContent
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerFile
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.StartedBy
import com.stevenfrew.beatprompter.cache.parse.tag.Tag
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagParsingHelper
import com.stevenfrew.beatprompter.cache.parse.tag.TagParsingUtility
import com.stevenfrew.beatprompter.cache.parse.tag.Visible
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
		val includeStack: Set<String>,
		val isFromConditionalBranch: Boolean = false
	)

	protected open val isExcludingLines: Boolean get() = false
	protected open val includeGlobalFragment: Boolean get() = false
	protected open val isInConditionalSection: Boolean get() = false
	protected open val shouldStopParsing: Boolean get() = false
	protected var isInConditionalBranch: Boolean = false
		private set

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
			isInConditionalBranch = current.isFromConditionalBranch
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

			val processedVariants = preprocessLineVariants(txt, lineNumber, sourceFile)
			val includeVariants =
				processedVariants.filter { it != txt && CachedFile.INCLUDE_TAG_REGEX.containsMatchIn(it) }
			if (includeVariants.isNotEmpty()) {
				val fromBranch = current.isFromConditionalBranch || includeVariants.size > 1
				for (i in includeVariants.lastIndex downTo 0)
					pendingLines.addFirst(
						PendingLine(sourceLine.copy(text = includeVariants[i]), current.includeStack, fromBranch)
					)
				continue
			}

			val textLine = TextContentLine(
				processedVariants.first(),
				lineNumber,
				sourceFile,
				tagParseHelper,
				this,
				useUnicodeEllipsis,
				trimTrailingPunctuation
			)
			val inConditionalSection = isInConditionalSection || isInConditionalBranch
			val lineTags = mutableSetOf<KClass<out Tag>>()
			textLine.tags.forEach { tag ->
				val tagClass = tag::class
				val isOncePerFile = tagClass.findAnnotation<OncePerFile>() != null
				val isOncePerLine = tagClass.findAnnotation<OncePerLine>() != null
				val startedByAnnotation = tagClass.findAnnotation<StartedBy>()
				val endedByAnnotation = tagClass.findAnnotation<EndedBy>()
				val lineExclusiveTags = tagClass.annotations.filterIsInstance<LineExclusive>()
				val noOtherLineContent = tagClass.findAnnotation<NoOtherLineContent>()
				val alreadyUsedInFile = fileTags.contains(tagClass)
				val alreadyUsedInLine = lineTags.contains(tagClass)
				if (!inConditionalSection)
					fileTags.add(tagClass)
				lineTags.add(tagClass)
				if (isOncePerFile && !inConditionalSection && alreadyUsedInFile)
					addError(ContentParsingError(tag, R.string.tag_used_multiple_times_in_file, tag.name))
				if (isOncePerLine && alreadyUsedInLine)
					addError(ContentParsingError(tag, R.string.tag_used_multiple_times_in_line, tag.name))
				if (noOtherLineContent != null && !alreadyUsedInLine)
					when (noOtherLineContent.disallowedContent) {
						DisallowedLineContent.Anything ->
							if (textLine.lineWithNoTags.isNotBlank() || textLine.totalTagCount > 1)
								addError(ContentParsingError(tag, R.string.tag_must_be_on_own_line, tag.name))

						DisallowedLineContent.VisibleContent -> {
							val hasOtherVisibleContent =
								textLine.lineWithNoTags.isNotBlank() ||
									textLine.tags.any { it !== tag && it::class.findAnnotation<Visible>() != null }
							if (hasOtherVisibleContent)
								addError(
									ContentParsingError(tag, R.string.no_other_visible_content_on_line, tag.name)
								)
						}
					}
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
			if (shouldStopParsing)
				break
			for (i in 1 until processedVariants.size) {
				val variantLine = TextContentLine(
					processedVariants[i],
					lineNumber,
					sourceFile,
					tagParseHelper,
					this,
					useUnicodeEllipsis,
					trimTrailingPunctuation
				)
				parseAdditionalLineVariant(variantLine)
			}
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
		val prefix = txt.substring(0, includeMatch.range.first)
		val suffix = txt.substring(includeMatch.range.last + 1)

		if (prefix.isNotBlank() || suffix.isNotBlank()) {
			addError(
				ContentParsingError(
					lineNumber = lineNumber,
					sourceFile = sourceFile,
					resourceId = R.string.tag_must_be_on_own_line,
					"include"
				)
			)
			return
		}

		if (isExcludingLines)
			return

		val resolvedContents =
			preprocessLineVariants(includeMatch.groupValues[1], lineNumber, sourceFile)
				.map { it.trim() }
				.distinct()
		val isBranchInclude = current.isFromConditionalBranch || resolvedContents.size > 1

		for (variantIdx in resolvedContents.lastIndex downTo 0) {
			val resolvedTagContent = resolvedContents[variantIdx]
			val tokens = resolvedTagContent.splitAndTrim(",")
			val rawFragmentName = tokens.firstOrNull() ?: ""
			val isOptionalInclude = rawFragmentName.endsWith("?")
			val fragmentName =
				if (isOptionalInclude) rawFragmentName.dropLast(1).trim() else rawFragmentName
			val parameters = tokens.drop(1)
			val normalized = fragmentName.normalize()

			if (!validateIncludeFragmentName(rawFragmentName, lineNumber, sourceFile))
				continue

			if (PLACEHOLDER_REGEX.containsMatchIn(rawFragmentName))
				continue

			if (fragmentName.isBlank()) {
				if (!isOptionalInclude)
					addError(
						ContentParsingError(
							lineNumber = lineNumber,
							sourceFile = sourceFile,
							resourceId = R.string.fragment_not_found_error,
							fragmentName
						)
					)
				continue
			}

			if (current.includeStack.contains(normalized)) {
				addError(
					ContentParsingError(
						lineNumber = lineNumber,
						sourceFile = sourceFile,
						resourceId = R.string.circular_include_error,
						fragmentName
					)
				)
				continue
			}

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
				continue
			}

			val fragSourceLines =
				CachedFile.applyFragmentParameters(fragmentFile.getRawSourceLines(), parameters)
			val childStack = current.includeStack + normalized
			for (i in fragSourceLines.lastIndex downTo 0)
				pendingLines.addFirst(PendingLine(fragSourceLines[i], childStack, isBranchInclude))
		}
	}

	abstract fun getResult(): TFileResult

	abstract fun parseLine(line: TextContentLine<TFileResult>): Boolean

	protected open fun parseAdditionalLineVariant(line: TextContentLine<TFileResult>) {}

	open fun resolvePlaceholder(placeholderName: String, lineNumber: Int): String? = null

	open fun resolvePlaceholderValues(placeholderName: String, lineNumber: Int): List<String>? =
		resolvePlaceholder(placeholderName, lineNumber)?.let(::listOf)

	protected open fun validateIncludeFragmentName(
		fragmentName: String,
		lineNumber: Int,
		sourceFile: String?
	): Boolean = true

	protected open fun validateTagBeforeConstruct(foundTag: FoundTag, tagClass: KClass<out Tag>) {}

	private fun preprocessLineVariants(line: String, lineNumber: Int, sourceFile: String? = null): List<String> {
		val matches = PLACEHOLDER_REGEX.findAll(line).toList()
		if (matches.isEmpty())
			return listOf(line)
		var variants = listOf(line)
		val seenPlaceholders = mutableSetOf<String>()
		matches.forEach { match ->
			val fullPlaceholder = match.value
			if (!seenPlaceholders.add(fullPlaceholder.lowercase()))
				return@forEach
			val placeholderName = match.groupValues[1].trim()
			val resolvedValues = resolvePlaceholderValues(placeholderName, lineNumber)
			if (resolvedValues != null)
				variants = variants.flatMap { currentVariant ->
					resolvedValues.map { value ->
						currentVariant.replace(fullPlaceholder, value, ignoreCase = true)
					}
				}.distinct().take(MAX_LINE_VARIANTS)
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
		return variants
	}

	companion object {
		val PLACEHOLDER_REGEX = Regex("""\[\[([^]]+)]]""")
		private const val MAX_LINE_VARIANTS = 64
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
				validateTagBeforeConstruct(foundTag, tagClass)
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
