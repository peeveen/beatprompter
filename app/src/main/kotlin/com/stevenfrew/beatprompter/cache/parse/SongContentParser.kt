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
import com.stevenfrew.beatprompter.cache.parse.tag.Unconditional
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
	reportUnexpectedTags: Boolean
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
	protected val definedVariables = mutableMapOf<String, String>()

	abstract val title: String?

	override val includeGlobalFragment: Boolean
		get() = contentProvider is CachedFile

	override val isExcludingLines: Boolean
		get() = (variation != null && variationExclusions.any { it.contains(variation) }) ||
			(connectedMidiDevices != null &&
				(midiDeviceInclusionExclusions.any { it } || midiDeviceExclusionExclusions.any { it })) ||
			userInclusionExclusions.any { it } ||
			userExclusionExclusions.any { it }

	private val isInConditionalSection: Boolean
		get() = variationExclusions.isNotEmpty() ||
			midiDeviceInclusionExclusions.isNotEmpty() ||
			midiDeviceExclusionExclusions.isNotEmpty() ||
			userInclusionExclusions.isNotEmpty() ||
			userExclusionExclusions.isNotEmpty()

	override fun isInConditionalSection(line: TextContentLine<TResultType>): Boolean =
		isInConditionalSection || line.tags.any {
			it is StartOfVariationExclusionTag ||
				it is StartOfVariationInclusionTag ||
				it is WithMidiDeviceTag ||
				it is WithoutMidiDeviceTag ||
				it is StartOfUserInclusionTag ||
				it is StartOfUserExclusionTag
		}

	override fun resolvePlaceholder(placeholderName: String, lineNumber: Int): String? {
		val isOptional = placeholderName.endsWith("?")
		val cleanName = if (isOptional) placeholderName.dropLast(1) else placeholderName
		val lowercaseName = cleanName.lowercase()

		val resolvedValue = when {
			definedVariables.containsKey(lowercaseName) -> definedVariables[lowercaseName]
			lowercaseName == "title" -> title
			lowercaseName == "symtitle" -> title?.let { Utils.makeDefaultSymbolicTitle(it) }
			lowercaseName == "user" -> userName.takeIf { it.isNotBlank() }
			else -> super.resolvePlaceholder(cleanName, lineNumber)
		}

		return resolvedValue ?: if (isOptional) "" else null
	}

	private fun isAnyMidiDeviceConnected(devices: List<String>): Boolean =
		connectedMidiDevices != null &&
			devices.any { target ->
				connectedMidiDevices.any { it.equals(target, ignoreCase = true) }
			}

	private fun matchesCurrentUser(users: List<String>): Boolean =
		userName.isNotBlank() && users.any { it.equals(userName, ignoreCase = true) }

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

		// We're going to check if we're in a variation exclusion section.
		// This section MIGHT be defined as a one-line exclusion, with varxstart/varxstop on the same line.
		// So before we check, we need to look for varxstart tags.
		val variationExclusionStartTag =
			tagSequence.filterIsInstance<StartOfVariationExclusionTag>().firstOrNull()
		val variationInclusionStartTag =
			tagSequence.filterIsInstance<StartOfVariationInclusionTag>().firstOrNull()
		val variationEntries =
			variationInclusionStartTag?.variationEntries
				?: variationExclusionStartTag?.variationEntries
				?: emptyList()

		val unknownNamedVariations = variationEntries.filter { entry ->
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

		val effectiveTagVariations = variationEntries.mapNotNull { entry ->
			if (variations.contains(entry.name)) entry.name else null
		}.toSet()

		if (variationExclusionStartTag != null || variationInclusionStartTag != null) {
			val isOptionalSection = variationEntries.any { it.isOptional }
			optionalVariationSectionStack.addLast(isOptionalSection)
		}

		val inOptionalSection = optionalVariationSectionStack.any { it }
		if (inOptionalSection) {
			line.tags.filterIsInstance<AudioTag>().forEach { it.isOptional = true }
			line.tags.filterIsInstance<ImageTag>().forEach { it.isOptional = true }
		}

		if (variationExclusionStartTag != null)
			variationExclusions.add(effectiveTagVariations.toList())
		if (variationInclusionStartTag != null)
			variationExclusions.add(
				if (variations.isEmpty() && inOptionalSection)
					listOf(BeatPrompter.appResources.getString(R.string.defaultVariationName))
				else
					variations.minus(effectiveTagVariations)
			)

		currentLineExcludedVariations = variationExclusions.flatten().toSet()

		// Check for MIDI device inclusion/exclusion start tags (which may also be one-line sections).
		val withoutMidiDeviceTag =
			tagSequence.filterIsInstance<WithoutMidiDeviceTag>().firstOrNull()
		val withMidiDeviceTag =
			tagSequence.filterIsInstance<WithMidiDeviceTag>().firstOrNull()
		if (withoutMidiDeviceTag != null)
			midiDeviceExclusionExclusions.addLast(
				isAnyMidiDeviceConnected(withoutMidiDeviceTag.devices)
			)
		if (withMidiDeviceTag != null)
			midiDeviceInclusionExclusions.addLast(
				!isAnyMidiDeviceConnected(withMidiDeviceTag.devices)
			)

		// Check for user inclusion/exclusion start tags (which may also be one-line sections).
		val userExclusionStartTag =
			tagSequence.filterIsInstance<StartOfUserExclusionTag>().firstOrNull()
		val userInclusionStartTag =
			tagSequence.filterIsInstance<StartOfUserInclusionTag>().firstOrNull()
		if (userExclusionStartTag != null)
			userExclusionExclusions.addLast(matchesCurrentUser(userExclusionStartTag.users))
		if (userInclusionStartTag != null)
			userInclusionExclusions.addLast(!matchesCurrentUser(userInclusionStartTag.users))

		if (isInConditionalSection)
			line.tags
				.filter { it::class.findAnnotation<Unconditional>() != null }
				.forEach {
					addError(ContentParsingError(it, R.string.tag_not_allowed_in_conditional_section, it.name))
				}

		// Are we in a variation, MIDI device, or user exclusion section?
		// Does it instruct us to exclude this line?
		val excludeByVariation = if (variation == null) false else
			currentLineExcludedVariations.contains(variation)
		val excludeByMidiDevice = if (connectedMidiDevices == null) false else
			midiDeviceInclusionExclusions.any { it } || midiDeviceExclusionExclusions.any { it }
		val excludeByUser =
			userInclusionExclusions.any { it } || userExclusionExclusions.any { it }
		val excludeLine = excludeByVariation || excludeByMidiDevice || excludeByUser

		// Now that we've figured out whether this is an exclusion section, we need to look for end tags
		// on this line.
		val variationExclusionEndTag =
			tagSequence.filterIsInstance<EndOfVariationExclusionTag>().firstOrNull()
		val variationInclusionEndTag =
			tagSequence.filterIsInstance<EndOfVariationInclusionTag>().firstOrNull()
		if (variationExclusionEndTag != null || variationInclusionEndTag != null) {
			if (variationExclusions.isNotEmpty())
				variationExclusions.removeLast()
			if (optionalVariationSectionStack.isNotEmpty())
				optionalVariationSectionStack.removeLast()
		}

		val endWithoutMidiDeviceTag =
			tagSequence.filterIsInstance<EndWithoutMidiDeviceTag>().firstOrNull()
		val endWithMidiDeviceTag =
			tagSequence.filterIsInstance<EndWithMidiDeviceTag>().firstOrNull()
		if (endWithoutMidiDeviceTag != null && midiDeviceExclusionExclusions.isNotEmpty())
			midiDeviceExclusionExclusions.removeLast()
		if (endWithMidiDeviceTag != null && midiDeviceInclusionExclusions.isNotEmpty())
			midiDeviceInclusionExclusions.removeLast()

		val userExclusionEndTag =
			tagSequence.filterIsInstance<EndOfUserExclusionTag>().firstOrNull()
		val userInclusionEndTag =
			tagSequence.filterIsInstance<EndOfUserInclusionTag>().firstOrNull()
		if (userExclusionEndTag != null && userExclusionExclusions.isNotEmpty())
			userExclusionExclusions.removeLast()
		if (userInclusionEndTag != null && userInclusionExclusions.isNotEmpty())
			userInclusionExclusions.removeLast()

		// If we're in an exclusion section, bail out. We do not process any other tags or text.
		if (excludeLine)
			return false

		line.tags.filterIsInstance<VariableTag>().forEach { tag ->
			definedVariables[tag.variableName.lowercase()] = tag.variableValue
		}

		val barsTag = tagSequence.filterIsInstance<BarsTag>().firstOrNull()
		val barsPerLineTag = tagSequence.filterIsInstance<BarsPerLineTag>().firstOrNull()
		val beatsPerBarTag = tagSequence.filterIsInstance<BeatsPerBarTag>().firstOrNull()
		val beatsPerMinuteTag = tagSequence.filterIsInstance<BeatsPerMinuteTag>().firstOrNull()
		val scrollBeatTag = tagSequence.filterIsInstance<ScrollBeatTag>().firstOrNull()
		val audioTags = tagSequence.filterIsInstance<AudioTag>()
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
		val noVariationsDefined = variations.isEmpty()
		audioTags.forEachIndexed { index, it ->
			val variationNames = getVariationNamesForIndexedAudioFile(
				index,
				audioTags.count(),
				line.lineNumber,
				line.sourceFile,
				it.filename,
				noVariationsDefined
			)
			variationNames
				?.filterNot { currentLineExcludedVariations.contains(it) }
				?.forEach { variationName -> variationAudioTags[variationName]?.add(it) }
		}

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
}
