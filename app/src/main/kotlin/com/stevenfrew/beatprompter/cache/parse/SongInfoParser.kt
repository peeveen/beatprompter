package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.SongFile
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.Tag
import com.stevenfrew.beatprompter.cache.parse.tag.find.FoundTag
import com.stevenfrew.beatprompter.cache.parse.tag.midi.trigger.MidiProgramChangeTriggerTag
import com.stevenfrew.beatprompter.cache.parse.tag.midi.trigger.MidiSongSelectTriggerTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.ActivateMidiAliasesTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.ArtistTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.AudioLatencyTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.AudioTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.AutoSyncTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.BarMarkerTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.BarsPerLineTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.BarsTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.BeatStartTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.BeatStopTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.BeatsPerBarTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.BeatsPerMinuteTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.CapoTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.ChordTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.CommentTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.ConditionalSectionType
import com.stevenfrew.beatprompter.cache.parse.tag.song.CountTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.DeactivateMidiAliasesTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.DrumBreakBehaviorTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.DrumBreakTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.DrumEndTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.DrumFillBehaviorTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.DrumFillTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.DrumPatternTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.DrumsTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.EndOfHighlightTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.EndOfTabTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.EndOfUserExclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.EndOfUserInclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.EndOfVariationExclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.EndOfVariationInclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.EndWithMidiDeviceTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.EndWithoutMidiDeviceTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.FilterOnlyTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.FragmentTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.IconTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.ImageTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.KeyTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.LegacyTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.MuteTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.PauseTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.RatingTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.ScrollBeatModifierTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.ScrollBeatTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.SendMIDIClockTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.StartOfHighlightTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.StartOfTabTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.StartOfUserExclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.StartOfUserInclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.StartOfVariationExclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.StartOfVariationInclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.TagTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.TimeTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.TitleTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.TransposeTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.VariableTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.VariationsTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.WithMidiDeviceTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.WithoutMidiDeviceTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.YearTag
import com.stevenfrew.beatprompter.chord.Chord
import com.stevenfrew.beatprompter.chord.KeySignatureDefinition
import com.stevenfrew.beatprompter.midi.MidiTrigger
import com.stevenfrew.beatprompter.midi.SongTrigger
import com.stevenfrew.beatprompter.song.ScrollingMode
import com.stevenfrew.beatprompter.song.VariationSongInfo
import org.w3c.dom.Element
import kotlin.reflect.KClass

@ParseTags(
	TimeTag::class,
	ImageTag::class,
	VariableTag::class,
	StartOfTabTag::class,
	EndOfTabTag::class,
	MidiSongSelectTriggerTag::class,
	MidiProgramChangeTriggerTag::class,
	TitleTag::class,
	FragmentTag::class,
	ArtistTag::class,
	KeyTag::class,
	RatingTag::class,
	PauseTag::class,
	TagTag::class,
	FilterOnlyTag::class,
	BarMarkerTag::class,
	BarsTag::class,
	BeatsPerMinuteTag::class,
	BeatsPerBarTag::class,
	BarsPerLineTag::class,
	ScrollBeatModifierTag::class,
	ScrollBeatTag::class,
	BeatStartTag::class,
	StartOfVariationExclusionTag::class,
	EndOfVariationExclusionTag::class,
	StartOfVariationInclusionTag::class,
	EndOfVariationInclusionTag::class,
	WithoutMidiDeviceTag::class,
	EndWithoutMidiDeviceTag::class,
	WithMidiDeviceTag::class,
	EndWithMidiDeviceTag::class,
	StartOfUserInclusionTag::class,
	EndOfUserInclusionTag::class,
	StartOfUserExclusionTag::class,
	EndOfUserExclusionTag::class,
	BeatStopTag::class,
	AudioTag::class,
	AutoSyncTag::class,
	SendMIDIClockTag::class,
	VariationsTag::class,
	ChordTag::class,
	YearTag::class,
	IconTag::class,
	CapoTag::class,
	TransposeTag::class
)
@IgnoreTags(
	LegacyTag::class,
	AudioLatencyTag::class,
	CommentTag::class,
	CountTag::class,
	StartOfHighlightTag::class,
	EndOfHighlightTag::class,
	ActivateMidiAliasesTag::class,
	DeactivateMidiAliasesTag::class,
	MuteTag::class,
	DrumsTag::class,
	DrumPatternTag::class,
	DrumFillTag::class,
	DrumBreakTag::class,
	DrumEndTag::class,
	DrumFillBehaviorTag::class,
	DrumBreakBehaviorTag::class
)
/**
 * Song file parser. This returns ENOUGH information to display the songs in the song list.
 */
class SongInfoParser private constructor(
	private val cachedCloudFile: CachedFile,
	private val targetVariation: String?,
	private val initialKeyState: KeyState = KeyState(),
	private val hasResolvedInitialKey: Boolean = false,
	private val initialBpm: Double? = null,
	private val hasResolvedInitialBpm: Boolean = false
) : SongContentParser<SongFile>(
	cachedCloudFile,
	ScrollingMode.Beat,
	false,
	targetVariation,
	null,
	false,
	ConditionalVariableStore(
		if (targetVariation == null)
			setOf(ConditionalSectionType.MidiDevice, ConditionalSectionType.Variation)
		else
			setOf(ConditionalSectionType.MidiDevice)
	),
	initialKeyState,
	initialBpm = initialBpm
) {
	constructor(cachedCloudFile: CachedFile) : this(cachedCloudFile, null)

	private var artist: String? = null
	private var key: String? = null
	private var capo: Int = 0
	private val transposes = mutableListOf<String>()
	private var hasSeenContent = false
	private var currentBpm: Double = 0.0
	private var firstSeenBpm: Double = 0.0
	private var firstContentBpm: Double? = null
	private var firstBeatStartedContentBpm: Double? = null
	private var sawBeatStart = false
	private var inBeatStartSection = false
	private var bars: Int = 0
	private var firstChord: String? = null
	private val chords: MutableList<String> = mutableListOf()
	private var totalPauseDuration: Long = 0L
	private var duration: Long = 0L
	private val imageFiles = mutableListOf<String>()
	private var isFilterOnly = false
	private val tags = mutableListOf<String>()
	private var midiProgramChangeTrigger: MidiTrigger? = null
	private var midiSongSelectTrigger: MidiTrigger? = null
	private var isMixedMode = false
	private var autoSync = false
	private var sendMidiClock: Boolean? = null
	private var lines = 0
	private var rating = 0
	private var year: Int? = null
	private var icon: String? = null
	private var sawVariationPlaceholder = false
	private var sawUnresolvedKeyPlaceholder = false
	private var sawUnresolvedBpmPlaceholder = false
	private var hasInvalidVariationPlaceholderError = false
	private var stoppedEarlyForVariations = false

	override val shouldStopParsing: Boolean
		get() = (targetVariation == null &&
			!hasInvalidVariationPlaceholderError &&
			variations.none {
				it.contains(KEY_PLACEHOLDER_SENTINEL) || it.contains(BPM_PLACEHOLDER_SENTINEL)
			} &&
			(variations.size > 1 || (variations.isNotEmpty() && (sawVariationPlaceholder || sawVariationSection)))).also {
			if (it)
				stoppedEarlyForVariations = true
		}

	override fun resolveVariationPlaceholder(): String? =
		if (targetVariation != null)
			targetVariation.takeIf { it.isNotBlank() }
		else {
			sawVariationPlaceholder = true
			VARIATION_PLACEHOLDER_SENTINEL
		}

	override fun resolveUnresolvedKeyPlaceholder(placeholderName: String): String? =
		if (!hasResolvedInitialKey) {
			sawUnresolvedKeyPlaceholder = true
			KEY_PLACEHOLDER_SENTINEL
		} else
			null

	override fun resolveUnresolvedBpmPlaceholder(): String? =
		if (!hasResolvedInitialBpm) {
			sawUnresolvedBpmPlaceholder = true
			BPM_PLACEHOLDER_SENTINEL
		} else
			null

	override fun validateIncludeFragmentName(
		fragmentName: String,
		lineNumber: Int,
		sourceFile: String?
	): Boolean =
		!fragmentName.contains(VARIATION_PLACEHOLDER_SENTINEL) &&
			!fragmentName.contains(KEY_PLACEHOLDER_SENTINEL) &&
			!fragmentName.contains(BPM_PLACEHOLDER_SENTINEL)

	override fun validateTagBeforeConstruct(foundTag: FoundTag, tagClass: KClass<out Tag>) {
		if (targetVariation == null &&
			(tagClass == VariationsTag::class || (tagClass == AudioTag::class && variations.isEmpty())) &&
			foundTag.value.contains(VARIATION_PLACEHOLDER_SENTINEL)
		) {
			hasInvalidVariationPlaceholderError = true
			throw MalformedTagException(R.string.variation_placeholder_not_allowed_in_tag, foundTag.name)
		}
	}

	private fun buildDiscoveredKeyState(): KeyState {
		val explicitKey = key?.let { KeySignatureDefinition.getKeySignature(it) }
		val baseKey = explicitKey ?: firstChord?.let { KeySignatureDefinition.getKeySignature(it) }
		return KeyState(
			baseKey = baseKey,
			isExplicitKey = explicitKey != null,
			capo = capo
		)
	}

	private fun computeStartingBpm(): Double =
		(if (sawBeatStart) firstBeatStartedContentBpm else null) ?: firstContentBpm ?: firstSeenBpm

	override fun parse(element: Element?): SongFile {
		if (targetVariation != null) {
			val result = super.parse(element)
			val needsKeyReparse = sawUnresolvedKeyPlaceholder && !hasResolvedInitialKey
			val needsBpmReparse = sawUnresolvedBpmPlaceholder && !hasResolvedInitialBpm
			return if (needsKeyReparse || needsBpmReparse)
				SongInfoParser(
					cachedCloudFile,
					targetVariation,
					if (hasResolvedInitialKey) initialKeyState else buildDiscoveredKeyState(),
					hasResolvedInitialKey = hasResolvedInitialKey || needsKeyReparse,
					initialBpm = if (hasResolvedInitialBpm) initialBpm else computeStartingBpm(),
					hasResolvedInitialBpm = hasResolvedInitialBpm || needsBpmReparse
				).parse(null)
			else
				result
		}

		try {
			SongFile.readSongInfoFromAttributes(element, cachedCloudFile)?.also {
				return it
			}
		} catch (_: Exception) {
			// Not bothered about what the exception is ... file tags are obviously broken.
			// So re-parse the whole file.
		}

		val discoveryResult = super.parse(null)
		if (hasInvalidVariationPlaceholderError)
			return discoveryResult

		val needsKeyReparse = sawUnresolvedKeyPlaceholder && !hasResolvedInitialKey
		val needsBpmReparse = sawUnresolvedBpmPlaceholder && !hasResolvedInitialBpm
		if (!stoppedEarlyForVariations &&
			(needsKeyReparse || needsBpmReparse) &&
			(variations.any { it.contains(KEY_PLACEHOLDER_SENTINEL) || it.contains(BPM_PLACEHOLDER_SENTINEL) } ||
				(!sawVariationPlaceholder && !sawVariationSection && variations.size <= 1))
		)
			return SongInfoParser(
				cachedCloudFile,
				null,
				if (hasResolvedInitialKey) initialKeyState else buildDiscoveredKeyState(),
				hasResolvedInitialKey = hasResolvedInitialKey || needsKeyReparse,
				initialBpm = if (hasResolvedInitialBpm) initialBpm else computeStartingBpm(),
				hasResolvedInitialBpm = hasResolvedInitialBpm || needsBpmReparse
			).parse(null)

		val defaultVariationName = BeatPrompter.appResources.getString(R.string.defaultVariationName)
		val effectiveVariations = variations.ifEmpty { listOf(defaultVariationName) }

		if (!stoppedEarlyForVariations && effectiveVariations.size == 1 && !sawVariationPlaceholder && !sawVariationSection)
			return discoveryResult

		val passResults = effectiveVariations.map { SongInfoParser(cachedCloudFile, it).parse(null) }
		return mergeVariationPasses(effectiveVariations, passResults)
	}

	override fun parseLine(line: TextContentLine<SongFile>): Boolean {
		++lines
		if (!super.parseLine(line))
			return false

		val tagSequence = line.tags.asSequence()
		val artistTag = tagSequence.filterIsInstance<ArtistTag>().firstOrNull()
		val keyTag = tagSequence.filterIsInstance<KeyTag>().firstOrNull()
		val chordTags = tagSequence.filterIsInstance<ChordTag>().toList()
		val midiSongSelectTriggerTag =
			tagSequence.filterIsInstance<MidiSongSelectTriggerTag>().firstOrNull()
		val midiProgramChangeTriggerTag =
			tagSequence.filterIsInstance<MidiProgramChangeTriggerTag>().firstOrNull()
		val bpmTag = tagSequence.filterIsInstance<BeatsPerMinuteTag>().firstOrNull()
		val filterOnlyTag = tagSequence.filterIsInstance<FilterOnlyTag>().firstOrNull()
		val autoSyncTag = tagSequence.filterIsInstance<AutoSyncTag>().firstOrNull()
		val sendMidiClockTag = tagSequence.filterIsInstance<SendMIDIClockTag>().firstOrNull()
		val beatStartTag = tagSequence.filterIsInstance<BeatStartTag>().firstOrNull()
		val beatStopTag = tagSequence.filterIsInstance<BeatStopTag>().firstOrNull()
		val timeTag = tagSequence.filterIsInstance<TimeTag>().firstOrNull()
		val imageTags = line.tags.filterIsInstance<ImageTag>()
		val linePauseDuration = tagSequence.filterIsInstance<PauseTag>().sumOf { it.duration }
		val tagTags = tagSequence.filterIsInstance<TagTag>()
		val ratingTag = tagSequence.filterIsInstance<RatingTag>().firstOrNull()
		val yearTag = tagSequence.filterIsInstance<YearTag>().firstOrNull()
		val iconTag = tagSequence.filterIsInstance<IconTag>().firstOrNull()
		val capoTag = tagSequence.filterIsInstance<CapoTag>().firstOrNull()
		val transposeTags = tagSequence.filterIsInstance<TransposeTag>().toList()

		if (artistTag != null)
			artist = artistTag.artist

		if (keyTag != null)
			key = keyTag.key

		if (filterOnlyTag != null)
			isFilterOnly = true

		if (autoSyncTag != null)
			autoSync = true

		if (sendMidiClockTag != null)
			sendMidiClock = sendMidiClockTag.send

		chords.addAll(chordTags.map { it.name })
		if (firstChord == null)
			firstChord = chordTags.map { it.name }.firstOrNull { Chord.isChord(it) }

		if (midiSongSelectTriggerTag != null)
			midiSongSelectTrigger = midiSongSelectTriggerTag.trigger

		if (midiProgramChangeTriggerTag != null)
			midiProgramChangeTrigger = midiProgramChangeTriggerTag.trigger

		if (bpmTag != null) {
			currentBpm = bpmTag.bpm
			if (firstSeenBpm == 0.0)
				firstSeenBpm = bpmTag.bpm
		}

		if (linePauseDuration > 0L)
			totalPauseDuration += linePauseDuration

		if (timeTag != null)
			duration = timeTag.duration

		if (beatStartTag != null || beatStopTag != null)
			isMixedMode = true
		if (beatStartTag != null && beatStopTag == null) {
			sawBeatStart = true
			inBeatStartSection = true
		} else if (beatStopTag != null && beatStartTag == null)
			inBeatStartSection = false

		if (ratingTag != null)
			rating = ratingTag.rating

		if (yearTag != null)
			year = yearTag.year

		if (iconTag != null)
			icon = iconTag.icon

		if (capoTag != null)
			capo = capoTag.value

		if (transposeTags.isNotEmpty() && !hasSeenContent)
			transposes.addAll(transposeTags.map { it.value })

		if (line.lineWithNoTags.isNotBlank() || imageTags.isNotEmpty() || chordTags.isNotEmpty()) {
			bars += currentLineBeatInfo.bpl
			hasSeenContent = true
			if (linePauseDuration == 0L && currentBpm > 0.0) {
				if (firstContentBpm == null)
					firstContentBpm = currentBpm
				if (inBeatStartSection && firstBeatStartedContentBpm == null)
					firstBeatStartedContentBpm = currentBpm
			}
		}

		imageFiles.addAll(imageTags.map { it.filename })
		tags.addAll(tagTags.map { it.tag })
		return true
	}

	override fun parseAdditionalLineVariant(line: TextContentLine<SongFile>) {
		super.parseAdditionalLineVariant(line)
		if (isExcludingLines)
			return
		chords.addAll(line.tags.filterIsInstance<ChordTag>().map { it.name })
		imageFiles.addAll(line.tags.filterIsInstance<ImageTag>().map { it.filename })
		tags.addAll(line.tags.filterIsInstance<TagTag>().map { it.tag })
	}

	override fun getResult(): SongFile {
		if (stoppedEarlyForVariations)
			return SongFile(
				cachedCloudFile,
				0,
				"",
				"",
				emptyList(),
				SongTrigger.DEAD_TRIGGER,
				SongTrigger.DEAD_TRIGGER,
				false,
				0,
				null,
				null,
				emptyList(),
				errors,
				emptyMap(),
				userName
			)

		if (title.isNullOrBlank())
			throw InvalidBeatPrompterFileException(R.string.noTitleFound, cachedCloudFile.name)

		val defaultVariationName = BeatPrompter.appResources.getString(R.string.defaultVariationName)
		val activeVariation = targetVariation ?: variations.firstOrNull() ?: defaultVariationName
		val startingBpm = computeStartingBpm()
		val singleVariationInfo = VariationSongInfo(
			bpm = startingBpm,
			duration = duration,
			key = key?.takeIf { it.isNotBlank() },
			capo = capo,
			transposes = transposes.toList(),
			audioFiles = variationAudioTags[activeVariation]?.map { it.normalizedFilename }?.distinct() ?: emptyList(),
			isMixedMode = isMixedMode,
			firstChord = firstChord,
			totalPauseDuration = totalPauseDuration,
			bars = bars,
			autoSync = autoSync,
			sendMidiClock = sendMidiClock,
			tags = tags.toSet()
		)
		return SongFile(
			cachedCloudFile,
			lines,
			title!!,
			artist ?: "",
			imageFiles.distinct(),
			midiProgramChangeTrigger ?: SongTrigger.DEAD_TRIGGER,
			midiSongSelectTrigger ?: SongTrigger.DEAD_TRIGGER,
			isFilterOnly,
			rating,
			year,
			icon,
			chords.distinct(),
			errors,
			mapOf(activeVariation to singleVariationInfo),
			userName
		)
	}

	private fun mergeVariationPasses(
		effectiveVariations: List<String>,
		passResults: List<SongFile>
	): SongFile {
		val primary = passResults.first()
		val mergedVariationInfo = LinkedHashMap<String, VariationSongInfo>(effectiveVariations.size).apply {
			effectiveVariations.forEachIndexed { index, v ->
				passResults[index].variationSongInfo[v]?.let { put(v, it) }
			}
		}
		return SongFile(
			cachedCloudFile,
			passResults.maxOf { it.lines },
			passResults.firstNotNullOfOrNull { it.title.takeIf(String::isNotBlank) } ?: primary.title,
			passResults.firstNotNullOfOrNull { it.artist.takeIf(String::isNotBlank) } ?: "",
			passResults.flatMap { it.imageFiles }.distinct(),
			passResults.firstOrNull { !it.programChangeTrigger.isDeadTrigger }?.programChangeTrigger
				?: SongTrigger.DEAD_TRIGGER,
			passResults.firstOrNull { !it.songSelectTrigger.isDeadTrigger }?.songSelectTrigger
				?: SongTrigger.DEAD_TRIGGER,
			passResults.any { it.isFilterOnly },
			passResults.firstOrNull { it.rating != 0 }?.rating ?: 0,
			passResults.firstNotNullOfOrNull { it.year },
			passResults.firstNotNullOfOrNull { it.icon },
			passResults.flatMap { it.chords }.distinct(),
			passResults.flatMap { it.errors }.distinct(),
			mergedVariationInfo,
			userName
		)
	}
}
