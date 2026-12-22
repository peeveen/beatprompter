package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.util.Utils
import com.stevenfrew.beatprompter.cache.parse.tag.find.ChordFinder
import com.stevenfrew.beatprompter.cache.parse.tag.find.DirectiveFinder
import com.stevenfrew.beatprompter.cache.parse.tag.find.ShorthandFinder
import com.stevenfrew.beatprompter.cache.parse.tag.song.AudioTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.BarMarkerTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.BarsPerLineTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.BarsTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.BeatStartTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.BeatStopTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.BeatsPerBarTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.BeatsPerMinuteTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.ChordTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.ConditionalSectionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.VariableTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.EndOfUserExclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.EndOfUserInclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.EndOfVariationExclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.EndOfVariationInclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.EndWithMidiDeviceTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.EndWithoutMidiDeviceTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.FragmentTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.ImageTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.ScrollBeatModifierTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.ScrollBeatTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.StartOfUserExclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.StartOfUserInclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.StartOfVariationExclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.StartOfVariationInclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.StartOfVariationTag
import com.stevenfrew.beatprompter.cache.parse.tag.Unconditional
import com.stevenfrew.beatprompter.cache.parse.tag.song.TitleTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.VariationsTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.WithMidiDeviceTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.WithoutMidiDeviceTag
import com.stevenfrew.beatprompter.song.ScrollingMode
import kotlin.reflect.full.findAnnotation

/**
 * Base class for song file parsing.
 */
abstract class SongContentParser<TResultType>(
	contentProvider: TextContentProvider,
	initialScrollMode: ScrollingMode,
	private val allowModeChange: Boolean,
	protected val variation: String?,
	protected val connectedMidiDevices: Set<String>?,
	reportUnexpectedTags: Boolean,
	private val variableStore: IVariableStore
) : TextContentParser<TResultType>(
	contentProvider,
	reportUnexpectedTags,
	BeatPrompter.preferences.useUnicodeEllipsis,
	BeatPrompter.preferences.trimTrailingPunctuation,
	DirectiveFinder,
	ChordFinder,
	ShorthandFinder
) {
	protected var ongoingBeatInfo: SongBeatInfo = SongBeatInfo(scrollMode = initialScrollMode)
	protected var currentLineBeatInfo: LineBeatInfo = LineBeatInfo(ongoingBeatInfo)

	// Audio files are now a 2D array ... list of audio files per variation.
	protected val variationAudioTags = mutableMapOf<String, MutableList<AudioTag>>()
	protected val variations = mutableListOf<String>()

	protected val userName: String = BeatPrompter.preferences.userName.trim()
	protected val variationExclusions: ArrayDeque<List<String>> = ArrayDeque()
	protected var currentLineExcludedVariations: Set<String> = emptySet()
	private val optionalVariationSectionStack = ArrayDeque<Boolean>()
	private val midiDeviceInclusionExclusions: ArrayDeque<Boolean> = ArrayDeque()
	private val midiDeviceExclusionExclusions: ArrayDeque<Boolean> = ArrayDeque()
	private val userInclusionExclusions: ArrayDeque<Boolean> = ArrayDeque()
	private val userExclusionExclusions: ArrayDeque<Boolean> = ArrayDeque()
	private val activeConditionalTags: ArrayDeque<ConditionalSectionTag> = ArrayDeque()
	protected var sawVariationSection: Boolean = false
		private set

	protected var title: String? = null
		private set

	init {
		if (userName.isNotBlank())
			variableStore.setVariableValue(VariableTag.USER_VARIABLE, userName)
	}

	override val includeGlobalFragment: Boolean
		get() = contentProvider is CachedFile

	override val isExcludingLines: Boolean
		get() = (variation != null && variationExclusions.any { it.contains(variation) }) ||
			(connectedMidiDevices != null &&
				(midiDeviceInclusionExclusions.any { it } || midiDeviceExclusionExclusions.any { it })) ||
			userInclusionExclusions.any { it } ||
			userExclusionExclusions.any { it }

	override val isInConditionalSection: Boolean
		get() = activeConditionalTags.isNotEmpty()

	protected open fun resolveVariationPlaceholder(): String? =
		variation?.takeIf { it.isNotBlank() } ?: VARIATION_PLACEHOLDER_SENTINEL

	override fun resolvePlaceholderValues(placeholderName: String, lineNumber: Int): List<String>? {
		val isOptional = placeholderName.endsWith("?")
		val cleanName = if (isOptional) placeholderName.dropLast(1) else placeholderName
		val lowercaseName = cleanName.lowercase()

		val resolvedValues = variableStore.getVariableValues(lowercaseName) ?: if (lowercaseName == VariableTag.VARIATION_VARIABLE)
			resolveVariationPlaceholder()?.let(::listOf)
		else
			super.resolvePlaceholderValues(cleanName, lineNumber)

		return resolvedValues ?: if (isOptional) listOf("") else null
	}

	private fun isAnyMidiDeviceConnected(devices: List<String>): Boolean =
		connectedMidiDevices != null &&
			devices.any { target ->
				val trimmedTarget = target.trim()
				connectedMidiDevices.any { it.trim().equals(trimmedTarget, ignoreCase = true) }
			}

	private fun matchesCurrentUser(users: List<String>): Boolean =
		userName.isNotBlank() && users.any { it.equals(userName, ignoreCase = true) }

	private fun popActiveConditionalTag(predicate: (ConditionalSectionTag) -> Boolean) {
		val index = activeConditionalTags.indexOfLast(predicate)
		if (index >= 0)
			activeConditionalTags.removeAt(index)
	}

	private fun handleConditionalSectionTag(
		tag: ConditionalSectionTag,
		line: TextContentLine<TResultType>
	) {
		when (tag) {
			is StartOfVariationTag -> {
				sawVariationSection = true
				activeConditionalTags.addLast(tag)
				val unknownNamedVariations = tag.variationEntries.filter { entry ->
					!entry.isOptional && !variations.contains(entry.name)
				}.map { it.name }

				if (unknownNamedVariations.any())
					addError(
						ContentParsingError(
							line.lineNumber,
							line.sourceFile,
							R.string.unknownVariations,
							unknownNamedVariations.joinToString(", ")
						)
					)

				val effectiveTagVariations = tag.variationEntries.mapNotNull { entry ->
					if (variations.contains(entry.name)) entry.name else null
				}.toSet()

				optionalVariationSectionStack.addLast(tag.variationEntries.any { it.isOptional })

				when (tag) {
					is StartOfVariationExclusionTag -> variationExclusions.add(effectiveTagVariations.toList())
					is StartOfVariationInclusionTag -> variationExclusions.add(
						if (variations.isEmpty() && optionalVariationSectionStack.any { it })
							listOfNotNull(variation, BeatPrompter.appResources.getString(R.string.defaultVariationName))
						else
							variations.minus(effectiveTagVariations)
					)
				}
			}

			is EndOfVariationExclusionTag, is EndOfVariationInclusionTag -> {
				if (variationExclusions.isNotEmpty())
					variationExclusions.removeLast()
				if (optionalVariationSectionStack.isNotEmpty())
					optionalVariationSectionStack.removeLast()
				popActiveConditionalTag { it is StartOfVariationTag }
			}

			is WithoutMidiDeviceTag -> {
				activeConditionalTags.addLast(tag)
				midiDeviceExclusionExclusions.addLast(isAnyMidiDeviceConnected(tag.devices))
			}

			is WithMidiDeviceTag -> {
				activeConditionalTags.addLast(tag)
				midiDeviceInclusionExclusions.addLast(!isAnyMidiDeviceConnected(tag.devices))
			}

			is EndWithoutMidiDeviceTag -> {
				if (midiDeviceExclusionExclusions.isNotEmpty())
					midiDeviceExclusionExclusions.removeLast()
				popActiveConditionalTag { it is WithoutMidiDeviceTag }
			}

			is EndWithMidiDeviceTag -> {
				if (midiDeviceInclusionExclusions.isNotEmpty())
					midiDeviceInclusionExclusions.removeLast()
				popActiveConditionalTag { it is WithMidiDeviceTag }
			}

			is StartOfUserExclusionTag -> {
				activeConditionalTags.addLast(tag)
				userExclusionExclusions.addLast(matchesCurrentUser(tag.users))
			}

			is StartOfUserInclusionTag -> {
				activeConditionalTags.addLast(tag)
				userInclusionExclusions.addLast(!matchesCurrentUser(tag.users))
			}

			is EndOfUserExclusionTag -> {
				if (userExclusionExclusions.isNotEmpty())
					userExclusionExclusions.removeLast()
				popActiveConditionalTag { it is StartOfUserExclusionTag }
			}

			is EndOfUserInclusionTag -> {
				if (userInclusionExclusions.isNotEmpty())
					userInclusionExclusions.removeLast()
				popActiveConditionalTag { it is StartOfUserInclusionTag }
			}
		}
	}

	override fun parseLine(line: TextContentLine<TResultType>): Boolean {
		val lastLineBeatInfo = currentLineBeatInfo

		val commaBars = line.tags.filterIsInstance<BarMarkerTag>().size
		var thisScrollBeatTotalOffset = line
			.tags
			.filterIsInstance<ScrollBeatModifierTag>()
			.sumOf { it.modifier }

		// ... or by a tag (which overrides commas)
		val tagSequence = line.tags.asSequence()

		val fragmentTag = tagSequence.filterIsInstance<FragmentTag>().firstOrNull()
		if (fragmentTag != null)
			addError(ContentParsingError(fragmentTag, R.string.fragment_tag_not_allowed_in_song))

		// Conditional section start/end tags must be on their own lines, so update their
		// stacks first and bail out immediately when any are present.
		val conditionalTags = line.tags.filterIsInstance<ConditionalSectionTag>()
		if (conditionalTags.isNotEmpty()) {
			conditionalTags.forEach { handleConditionalSectionTag(it, line) }
			currentLineExcludedVariations = variationExclusions.flatten().toSet()
			return false
		}

		if (isInConditionalSection)
			line.tags
				.filter { it::class.findAnnotation<Unconditional>() != null }
				.forEach {
					addError(
						ContentParsingError(
							it,
							R.string.tag_not_allowed_in_conditional_section,
							it.name,
							blocksAutoSync = tagBlocksAutoSync(it::class)
						)
					)
				}

		if (optionalVariationSectionStack.any { it }) {
			line.tags.filterIsInstance<AudioTag>().forEach { it.isOptional = true }
			line.tags.filterIsInstance<ImageTag>().forEach { it.isOptional = true }
		}

		// If we're in an exclusion section, bail out. We do not process any other tags or text.
		if (isExcludingLines)
			return false

		tagSequence.filterIsInstance<TitleTag>().firstOrNull()?.also { recordTitle(it) }
		line.tags.filterIsInstance<VariableTag>().forEach { recordVariable(it) }

		val barsTag = tagSequence.filterIsInstance<BarsTag>().firstOrNull()
		val barsPerLineTag = tagSequence.filterIsInstance<BarsPerLineTag>().firstOrNull()
		val beatsPerBarTag = tagSequence.filterIsInstance<BeatsPerBarTag>().firstOrNull()
		val beatsPerMinuteTag = tagSequence.filterIsInstance<BeatsPerMinuteTag>().firstOrNull()
		val scrollBeatTag = tagSequence.filterIsInstance<ScrollBeatTag>().firstOrNull()
		val audioTags = tagSequence.filterIsInstance<AudioTag>().toList()
		val variationsTags = tagSequence.filterIsInstance<VariationsTag>()

		// Variations can only be defined once.
		if (variationsTags.any()) {
			if (variations.isEmpty()) {
				variations.addAll(variationsTags.flatMap { it.variations })
				variations.forEach {
					variationAudioTags[it] = mutableListOf()
				}
			} else
				addError(ContentParsingError(line.lineNumber, line.sourceFile, R.string.variationsAlreadyDefined))
		}

		// Each audio file defined on a line now maps to a variation.
		// The audio filename itself can be a variation name is no explicitly-named variations
		// have been defined. Otherwise, they are mapped to variation by index.
		recordAudioTags(audioTags, line.lineNumber, line.sourceFile)

		// Commas take precedence.
		val barsInThisLine = if (commaBars == 0) barsTag?.bars ?: barsPerLineTag?.bpl
		?: ongoingBeatInfo.bpl else commaBars

		val beatsPerBarInThisLine = beatsPerBarTag?.bpb ?: ongoingBeatInfo.bpb
		val beatsPerMinuteInThisLine = beatsPerMinuteTag?.bpm ?: ongoingBeatInfo.bpm
		var scrollBeatInThisLine = scrollBeatTag?.scrollBeat ?: ongoingBeatInfo.scrollBeat

		val previousBeatsPerBar = ongoingBeatInfo.bpb
		val previousScrollBeat = ongoingBeatInfo.scrollBeat
		// If the beats-per-bar have changed, and there is no indication of what the new scrollbeat should be,
		// set the new scrollbeat to have the same "difference" as before. For example, if the old BPB was 4,
		// and the scrollbeat was 3 (one less than BPB), a new BPB of 6 should have a scrollbeat of 5 (one
		// less than BPB)
		if ((beatsPerBarInThisLine != previousBeatsPerBar) && (scrollBeatTag == null)) {
			val prevScrollBeatDiff = previousBeatsPerBar - previousScrollBeat
			if (beatsPerBarInThisLine - prevScrollBeatDiff > 0)
				scrollBeatInThisLine = beatsPerBarInThisLine - prevScrollBeatDiff
		}
		// If this results in the new scrollbeat being off the chart, auto-fix it.
		if (scrollBeatInThisLine > beatsPerBarInThisLine)
			scrollBeatInThisLine = beatsPerBarInThisLine

		val scrollBeatTagDiff = scrollBeatInThisLine - beatsPerBarInThisLine
		thisScrollBeatTotalOffset += scrollBeatTagDiff

		if ((beatsPerBarInThisLine != 0) && (thisScrollBeatTotalOffset < -beatsPerBarInThisLine || thisScrollBeatTotalOffset >= beatsPerBarInThisLine)) {
			addError(ContentParsingError(line.lineNumber, line.sourceFile, R.string.scrollbeatOffTheMap))
			thisScrollBeatTotalOffset = 0
		}

		val beatStartTags = tagSequence.filterIsInstance<BeatStartTag>().toMutableList()
		val beatStopTags = tagSequence.filterIsInstance<BeatStopTag>().toMutableList()
		val beatModeTags = listOf(beatStartTags, beatStopTags).flatten().toMutableList()

		// Multiple beatstart or beatstop tags on the same line are nonsensical
		val newScrollMode =
			if (allowModeChange && beatModeTags.size == 1)
				if (beatStartTags.isNotEmpty())
					if (ongoingBeatInfo.bpm == 0.0) {
						addError(ContentParsingError(beatStartTags.first(), R.string.beatstart_with_no_bpm))
						lastLineBeatInfo.scrollMode
					} else
						ScrollingMode.Beat
				else
					ScrollingMode.Manual
			else
				lastLineBeatInfo.scrollMode

		val imageTags = tagSequence.filterIsInstance<ImageTag>().toList()
		val chordTags = tagSequence.filterIsInstance<ChordTag>().toList()
		val hasContent =
			line.lineWithNoTags.isNotBlank() || imageTags.isNotEmpty() || chordTags.isNotEmpty()

		// If this line is not in Beat mode, or has no line content, then the scrollbeat offset stops here.
		if (newScrollMode !== ScrollingMode.Beat || !hasContent)
			thisScrollBeatTotalOffset = 0

		val lastScrollBeatTotalOffset =
			if (lastLineBeatInfo.scrollMode !== ScrollingMode.Beat) 0 else lastLineBeatInfo.scrollBeatTotalOffset

		val beatsForThisLine =
			((beatsPerBarInThisLine * barsInThisLine)
				- lastScrollBeatTotalOffset) + thisScrollBeatTotalOffset

		ongoingBeatInfo = SongBeatInfo(
			barsPerLineTag?.bpl
				?: ongoingBeatInfo.bpl,
			beatsPerBarInThisLine,
			beatsPerMinuteInThisLine,
			scrollBeatInThisLine,
			ongoingBeatInfo.scrollMode
		)
		currentLineBeatInfo = LineBeatInfo(
			beatsForThisLine,
			barsInThisLine,
			beatsPerBarInThisLine,
			beatsPerMinuteInThisLine,
			scrollBeatInThisLine,
			thisScrollBeatTotalOffset,
			lastScrollBeatTotalOffset,
			newScrollMode
		)
		return true
	}

	private fun recordTitle(tag: TitleTag, isAdditionalVariant: Boolean = false) {
		if (!isAdditionalVariant)
			title = tag.title
		val conditionals = activeConditionalTags.toList()
		val inBranch = isAdditionalVariant || isInConditionalBranch
		variableStore.setVariableValue(VariableTag.TITLE_VARIABLE, tag.title, conditionals, inBranch)
		if (variableStore.getVariableValues(VariableTag.SYMTITLE_VARIABLE) == null)
			variableStore.setVariableValue(
				VariableTag.SYMTITLE_VARIABLE,
				Utils.makeDefaultSymbolicTitle(tag.title),
				conditionals,
				inBranch
			)
	}

	private fun recordVariable(tag: VariableTag, isAdditionalVariant: Boolean = false) =
		variableStore.setVariableValue(
			tag.variableName,
			tag.variableValue,
			activeConditionalTags.toList(),
			isAdditionalVariant || isInConditionalBranch
		)

	private fun recordAudioTags(audioTags: List<AudioTag>, lineNumber: Int, sourceFile: String?) {
		val noVariationsDefined = variations.isEmpty()
		audioTags.forEachIndexed { index, it ->
			val variationNames = getVariationNamesForIndexedAudioFile(
				index,
				audioTags.count(),
				lineNumber,
				sourceFile,
				it.filename,
				noVariationsDefined
			)
			variationNames
				?.filterNot { currentLineExcludedVariations.contains(it) }
				?.forEach { variationName -> variationAudioTags[variationName]?.add(it) }
		}
	}

	override fun parseAdditionalLineVariant(line: TextContentLine<TResultType>) {
		if (isExcludingLines)
			return
		if (optionalVariationSectionStack.any { it }) {
			line.tags.filterIsInstance<AudioTag>().forEach { it.isOptional = true }
			line.tags.filterIsInstance<ImageTag>().forEach { it.isOptional = true }
		}
		line.tags.filterIsInstance<TitleTag>().firstOrNull()?.also { recordTitle(it, isAdditionalVariant = true) }
		line.tags.filterIsInstance<VariableTag>().forEach { recordVariable(it, isAdditionalVariant = true) }
		recordAudioTags(line.tags.filterIsInstance<AudioTag>(), line.lineNumber, line.sourceFile)
	}

	private fun getVariationNamesForIndexedAudioFile(
		index: Int,
		audioTagCount: Int,
		lineNumber: Int,
		sourceFile: String?,
		filename: String,
		canAddVariation: Boolean
	): List<String>? {
		if (variations.size > index)
			return if (audioTagCount > index + 1)
				listOf(variations[index])
			else
				variations.takeLast(variations.size - index)
		if (canAddVariation) {
			variations.add(filename)
			variationAudioTags[filename] = mutableListOf()
			return listOf(filename)
		}
		addError(ContentParsingError(lineNumber, sourceFile, R.string.tooManyAudioTags))
		return null
	}

	protected data class LineBeatInfo(
		val beats: Int,
		val bpl: Int,
		val bpb: Int,
		val bpm: Double,
		val scrollBeat: Int,
		val scrollBeatTotalOffset: Int,
		val lastScrollBeatTotalOffset: Int,
		val scrollMode: ScrollingMode = ScrollingMode.Beat
	) {
		constructor(songBeatInfo: SongBeatInfo) : this(
			songBeatInfo.bpb * songBeatInfo.bpl,
			songBeatInfo.bpl,
			songBeatInfo.bpb,
			songBeatInfo.bpm,
			songBeatInfo.scrollBeat,
			songBeatInfo.bpb - songBeatInfo.scrollBeat,
			0,
			songBeatInfo.scrollMode
		)
	}

	protected data class SongBeatInfo(
		val bpl: Int = 4,
		val bpb: Int = 4,
		val bpm: Double = 120.0,
		val scrollBeat: Int = 4,
		val scrollMode: ScrollingMode = ScrollingMode.Beat
	)

	protected companion object {
		const val VARIATION_PLACEHOLDER_SENTINEL = "\uE000"
	}
}
