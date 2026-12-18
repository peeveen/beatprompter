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
import com.stevenfrew.beatprompter.cache.parse.tag.Timing
import com.stevenfrew.beatprompter.cache.parse.tag.Visible
import com.stevenfrew.beatprompter.cache.parse.tag.find.FoundTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.TagFinder
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.util.normalize
import com.stevenfrew.beatprompter.util.removeControlCharacters
import com.stevenfrew.beatprompter.util.splitAndTrim
import org.w3c.dom.Element
import java.lang.reflect.InvocationTargetException
import kotlin.reflect.KClass
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.hasAnnotation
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
	/**
	 * A line waiting to be parsed from the front of the work queue.
	 *
	 * @property sourceLine The raw text along with its original line number and source file (null for the main file,
	 *   fragment name for lines expanded from an `{include}`).
	 * @property includeStack Normalized names of all active ancestor fragments for this line, used to detect circular includes.
	 * @property isFromConditionalBranch True if this line was produced from a multi-variant expansion (for example,
	 *   an `{include:[[frag]]}` where `[[frag]]` had multiple possible values across unevaluated conditional sections).
	 *   Once set, this flag propagates to any nested includes expanded from this line so that downstream checks
	 *   (such as `@OncePerFile` validation and conditional variable storage) know the line is not guaranteed to execute.
	 */
	private data class PendingLine(
		val sourceLine: SourceLine,
		val includeStack: Set<String>,
		val isFromConditionalBranch: Boolean = false
	)

	protected open val isExcludingLines: Boolean get() = false
	protected open val includeGlobalFragment: Boolean get() = false
	protected open val isInConditionalSection: Boolean get() = false
	protected open val shouldStopParsing: Boolean get() = false

	/**
	 * True while parsing a line that originated from a multi-variant expansion (see [PendingLine.isFromConditionalBranch]).
	 * This can be true even when [isInConditionalSection] is false — e.g., when a `{var}` was assigned different values
	 * in earlier `{with_midi_device}` blocks that have already closed, and is now expanded in an `{include}` outside any block.
	 */
	protected var isInConditionalBranch: Boolean = false
		private set

	override fun parse(element: Element?): TFileResult {
		parseAllLines()
		return getResult()
	}

	protected fun parseAllLines() {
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

			// Handle literal `{include:...}` lines before general placeholder expansion so
			// expandIncludeMatch can enforce that `{include}` is on its own line and expand
			// any multi-value placeholders inside its fragment name/parameters.
			val includeMatch = CachedFile.INCLUDE_TAG_REGEX.find(txt)
			if (includeMatch != null) {
				expandIncludeMatch(includeMatch, txt, current, pendingLines)
				continue
			}

			// Substitute `[[placeholder]]` tokens in this line.
			// During playback (SongParser), every placeholder resolves to a single value, so
			// `processedVariants` has size 1.
			// During metadata/dependency scanning (SongInfoParser), a variable set to different
			// values inside unevaluated conditional blocks (e.g. `{with_midi_device}`) can resolve
			// to multiple values, producing one line variant per combination of possible values.
			val processedVariants = preprocessLineVariants(txt, lineNumber, sourceFile)

			// Parse the primary (first) variant through full tag validation and `parseLine`.
			val textLine = TextContentLine(
				processedVariants.first(),
				lineNumber,
				sourceFile,
				tagParseHelper,
				this,
				useUnicodeEllipsis,
				trimTrailingPunctuation
			)
			// Treat lines from a multi-variant branch the same as lines inside a conditional section
			// for `@OncePerFile` checks so mutually-exclusive branches don't falsely trigger duplicate-tag errors.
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
				val blocksAutoSync = tagBlocksAutoSync(tagClass)
				if (isOncePerFile && !inConditionalSection && alreadyUsedInFile)
					addError(
						ContentParsingError(
							tag,
							R.string.tag_used_multiple_times_in_file,
							tag.name,
							blocksAutoSync = blocksAutoSync
						)
					)
				if (isOncePerLine && alreadyUsedInLine)
					addError(
						ContentParsingError(
							tag,
							R.string.tag_used_multiple_times_in_line,
							tag.name,
							blocksAutoSync = blocksAutoSync
						)
					)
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

			// If placeholder expansion produced additional variants (indices 1..lastIndex),
			// do NOT pass them through `parseLine` or structural validation — that would double-count
			// lines/bars/pauses and re-run pairing checks for the same source line. Instead, pass them
			// to `parseAdditionalLineVariant` so subclasses (e.g. SongInfoParser) can harvest alternate
			// dependencies (audio files, images, chords, tags, variables) from every possible branch.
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
	}

	/**
	 * Expands an `{include: fragmentName[, param1, ...]}` line into its constituent fragment lines
	 * and prepends them onto [pendingLines].
	 *
	 * When the include's fragment name or parameters contain a multi-value placeholder (during
	 * `SongInfoParser`), [preprocessLineVariants] returns one resolved tag payload per possible
	 * value. All resulting fragments are expanded and marked with `isBranchInclude = true` so
	 * their lines know they belong to a conditional branch rather than an unconditional path.
	 */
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

		// Expand any placeholders inside `{include: ...}` into all distinct candidate payloads.
		val resolvedContents =
			preprocessLineVariants(includeMatch.groupValues[1], lineNumber, sourceFile)
				.map { it.trim() }
				.distinct()
		// Any lines coming out of a multi-variant include (or nested inside one) are conditional
		// branches — only one of them would actually execute at playback time.
		val isBranchInclude = current.isFromConditionalBranch || resolvedContents.size > 1

		// Iterate in reverse when pushing via `addFirst` so variant 0's lines end up at the very
		// front of `pendingLines` and are parsed before variant 1's lines.
		for (variantIdx in resolvedContents.lastIndex downTo 0) {
			val resolvedTagContent = resolvedContents[variantIdx]
			val tokens = resolvedTagContent.splitAndTrim(",")
			val rawFragmentName = tokens.firstOrNull() ?: ""
			val isOptionalInclude = rawFragmentName.endsWith("?")
			val fragmentName =
				if (isOptionalInclude) rawFragmentName.dropLast(1).trim() else rawFragmentName
			val parameters = tokens.drop(1)
			val normalized = fragmentName.normalize()

			// Subclasses can suppress expansion (e.g. SongInfoParser skips `[[variation]]`
			// sentinel includes during its initial discovery pass before per-variation passes run).
			if (!validateIncludeFragmentName(rawFragmentName, lineNumber, sourceFile))
				continue

			// If a placeholder in the fragment name could not be resolved, preprocessLineVariants
			// already reported the error; skip looking up a literal `[[...]]` fragment name.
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
			// Prepend fragment lines in reverse so line 1 of the fragment is popped next.
			for (i in fragSourceLines.lastIndex downTo 0)
				pendingLines.addFirst(PendingLine(fragSourceLines[i], childStack, isBranchInclude))
		}
	}

	abstract fun getResult(): TFileResult

	abstract fun parseLine(line: TextContentLine<TFileResult>): Boolean

	/**
	 * Called for each additional line variant produced by [preprocessLineVariants] beyond the first
	 * (which is already handled by [parseLine]).
	 *
	 * Subclasses override this to record dependencies or branch variable assignments from alternate
	 * placeholder expansions without affecting single-line state like line counts or bar totals.
	 */
	protected open fun parseAdditionalLineVariant(line: TextContentLine<TFileResult>) {}

	/**
	 * Resolves a single-value placeholder name (without enclosing `[[` / `]]`).
	 * Subclasses that only ever produce one value per placeholder can override this instead of
	 * [resolvePlaceholderValues].
	 */
	open fun resolvePlaceholder(placeholderName: String, lineNumber: Int): String? = null

	/**
	 * Resolves a placeholder name (without enclosing `[[` / `]]`) to all possible values it may
	 * take at this point in the file, or `null` if the placeholder is not yet defined.
	 *
	 * Returning multiple values causes [preprocessLineVariants] to generate one line variant per
	 * value (combined as a Cartesian product across distinct placeholders on the same line).
	 */
	open fun resolvePlaceholderValues(placeholderName: String, lineNumber: Int): List<String>? =
		resolvePlaceholder(placeholderName, lineNumber)?.let(::listOf)

	protected open fun validateIncludeFragmentName(
		fragmentName: String,
		lineNumber: Int,
		sourceFile: String?
	): Boolean = true

	protected open fun validateTagBeforeConstruct(foundTag: FoundTag, tagClass: KClass<out Tag>) {}

	/**
	 * Expands all `[[placeholder]]` tokens in [line], returning every distinct resulting line variant.
	 *
	 * Example: if `[[a]]` resolves to `["x", "y"]` and `[[b]]` resolves to `["1", "2"]`, then
	 * `"{audio:[[a]]_[[b]].mp3}"` expands into the Cartesian product:
	 * `["{audio:x_1.mp3}", "{audio:x_2.mp3}", "{audio:y_1.mp3}", "{audio:y_2.mp3}"]`.
	 *
	 * - Duplicate occurrences of the same placeholder on one line are substituted together in one step
	 *   (via `seenPlaceholders`) so `[[x]]_[[x]]` produces `"a_a"` and `"b_b"`, never the impossible
	 *   cross-term `"a_b"`.
	 * - Expansion is capped at [MAX_LINE_VARIANTS] to guard against combinatorial explosion if a single
	 *   line references many multi-valued variables.
	 * - Unresolved placeholders are left untouched and reported as an error only when not inside an
	 *   excluded conditional section (`!isExcludingLines`).
	 */
	private fun preprocessLineVariants(line: String, lineNumber: Int, sourceFile: String? = null): List<String> {
		val matches = PLACEHOLDER_REGEX.findAll(line).toList()
		if (matches.isEmpty())
			return listOf(line)
		var variants = listOf(line)
		val seenPlaceholders = mutableSetOf<String>()
		matches.forEach { match ->
			val fullPlaceholder = match.value
			// Skip if this placeholder was already substituted across all current variants above.
			if (!seenPlaceholders.add(fullPlaceholder.lowercase()))
				return@forEach
			val placeholderName = match.groupValues[1].trim()
			val resolvedValues = resolvePlaceholderValues(placeholderName, lineNumber)
			if (resolvedValues != null)
				// Multiply existing variants by every possible value of this placeholder.
				// String.replace replaces all occurrences of `fullPlaceholder` in each variant at once.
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
		/** Upper bound on variants produced for a single line by [preprocessLineVariants]. */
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
				if (foundTag.type == Type.Directive && foundTag.value.contains('{'))
					throw MalformedTagException(R.string.tag_value_cannot_contain_braces, foundTag.name)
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
					val target = ite.targetException
					if (target is MalformedTagException && !tagBlocksAutoSync(tagClass))
						throw MalformedTagException(target.message, blocksAutoSync = false)
					throw target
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

	protected fun tagBlocksAutoSync(tagClass: KClass<out Tag>): Boolean =
		tagClass.hasAnnotation<Timing>() ||
			tagClass.hasAnnotation<StartedBy>() ||
			tagClass.hasAnnotation<EndedBy>()

	private val errorList = mutableListOf<ContentParsingError>()
	val errors: List<ContentParsingError> get() = errorList
	fun addError(error: ContentParsingError) = errorList.add(error)
}
