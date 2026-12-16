package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.SongFile
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.Tag
import com.stevenfrew.beatprompter.cache.parse.tag.find.FoundTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.cache.parse.tag.midi.trigger.MidiProgramChangeTriggerTag
import com.stevenfrew.beatprompter.cache.parse.tag.midi.trigger.MidiSongSelectTriggerTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.ActivateMidiAliasesTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.ArtistTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.AudioLatencyTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.AudioTag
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
import com.stevenfrew.beatprompter.cache.parse.tag.song.CountTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.DeactivateMidiAliasesTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.VariableTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.EndOfHighlightTag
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
import com.stevenfrew.beatprompter.cache.parse.tag.song.EndOfTabTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.StartOfUserExclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.StartOfUserInclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.StartOfVariationExclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.StartOfVariationInclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.TagTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.TimeTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.TitleTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.TransposeTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.VariationsTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.WithMidiDeviceTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.WithoutMidiDeviceTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.YearTag
import com.stevenfrew.beatprompter.chord.Chord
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
	SendMIDIClockTag::class,
	CommentTag::class,
	CountTag::class,
	StartOfHighlightTag::class,
	EndOfHighlightTag::class,
	ActivateMidiAliasesTag::class,
	DeactivateMidiAliasesTag::class,
	MuteTag::class
)
/**
 * Song file parser. This returns ENOUGH information to display the songs in the song list.
 */
class SongInfoParser(private val cachedCloudFile: CachedFile) :
	SongContentParser<SongFile>(cachedCloudFile, ScrollingMode.Beat, false, null, null, false) {
	private var mTitle: String? = null
	override val title: String? get() = mTitle
	private var artist: String? = null
	private var defaultKey: String? = null
	private val variationKeys = mutableMapOf<String, String>()
	private var defaultCapo: Int = 0
	private val variationCapos = mutableMapOf<String, Int>()
	private val defaultTransposes = mutableListOf<String>()
	private val variationTransposes = mutableMapOf<String, MutableList<String>>()
	private var defaultHasSeenContent = false
	private val variationsWithContent = mutableSetOf<String>()
	private var defaultBpm: Double = 0.0
	private val variationBpms = mutableMapOf<String, Double>()
	private var defaultBars: Int = 0
	private val variationBars = mutableMapOf<String, Int>()
	private var defaultFirstChord: String? = null
	private val variationFirstChords = mutableMapOf<String, String>()
	private val chords: MutableList<String> = mutableListOf()
	private var defaultTotalPauseDuration: Long = 0L
	private val variationTotalPauseDurations = mutableMapOf<String, Long>()
	private var defaultDuration: Long = 0L
	private val variationDurations = mutableMapOf<String, Long>()
	private val imageFiles = mutableListOf<String>()
	private var isFilterOnly = false
	private val tags = mutableListOf<String>()
	private var midiProgramChangeTrigger: MidiTrigger? = null
	private var midiSongSelectTrigger: MidiTrigger? = null
	private val mixedModeVariations = mutableSetOf<String>()
	private var hasDefaultBeatStartOrStop = false
	private var lines = 0
	private var rating = 0
	private var year: Int? = null
	private var icon: String? = null

	override fun parse(element: Element?): SongFile {
		try {
			SongFile.readSongInfoFromAttributes(element, cachedCloudFile)?.also {
				return it
			}
		} catch (_: Exception) {
			// Not bothered about what the exception is ... file tags are obviously broken.
			// So re-parse the whole file.
		}
		return super.parse(element)
	}

	override fun validateIncludeFragmentName(
		fragmentName: String,
		lineNumber: Int,
		sourceFile: String?
	): Boolean {
		if (fragmentName.contains(VARIATION_PLACEHOLDER_SENTINEL)) {
			addError(
				ContentParsingError(
					lineNumber,
					sourceFile,
					R.string.variation_placeholder_not_allowed_in_tag,
					"include"
				)
			)
			return false
		}
		return true
	}

	override fun validateTagBeforeConstruct(foundTag: FoundTag, tagClass: KClass<out Tag>) {
		if (tagClass != VariableTag::class &&
			(foundTag.name.contains(VARIATION_PLACEHOLDER_SENTINEL) || foundTag.value.contains(VARIATION_PLACEHOLDER_SENTINEL))
		)
			if (foundTag.type == Type.Chord)
				throw MalformedTagException(R.string.variation_placeholder_not_allowed_in_chord)
			else
				throw MalformedTagException(
					R.string.variation_placeholder_not_allowed_in_tag,
					foundTag.name.replace(VARIATION_PLACEHOLDER_SENTINEL, "[[variation]]")
				)
	}

	private fun applyToLineVariations(
		defaultVariationName: String,
		onDefault: () -> Unit,
		onVariation: (String) -> Unit
	) {
		if (variations.isEmpty()) {
			if (!currentLineExcludedVariations.contains(defaultVariationName))
				onDefault()
		} else
			variations.subtract(currentLineExcludedVariations).forEach(onVariation)
	}

	override fun parseLine(line: TextContentLine<SongFile>): Boolean {
		++lines
		if (!super.parseLine(line))
			return false

		val tagSequence = line.tags.asSequence()
		val titleTag = tagSequence.filterIsInstance<TitleTag>().firstOrNull()
		val artistTag = tagSequence.filterIsInstance<ArtistTag>().firstOrNull()
		val keyTag = tagSequence.filterIsInstance<KeyTag>().firstOrNull()
		val chordTags = tagSequence.filterIsInstance<ChordTag>().toList()
		val midiSongSelectTriggerTag =
			tagSequence.filterIsInstance<MidiSongSelectTriggerTag>().firstOrNull()
		val midiProgramChangeTriggerTag =
			tagSequence.filterIsInstance<MidiProgramChangeTriggerTag>().firstOrNull()
		val bpmTag = tagSequence.filterIsInstance<BeatsPerMinuteTag>().firstOrNull()
		val filterOnlyTag = tagSequence.filterIsInstance<FilterOnlyTag>().firstOrNull()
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

		if (titleTag != null)
			mTitle = titleTag.title

		if (artistTag != null)
			artist = artistTag.artist

		val defaultVariationName = BeatPrompter.appResources.getString(R.string.defaultVariationName)
		if (keyTag != null)
			applyToLineVariations(
				defaultVariationName,
				onDefault = { defaultKey = keyTag.key },
				onVariation = { variationKeys[it] = keyTag.key }
			)

		if (filterOnlyTag != null)
			isFilterOnly = true

		chords.addAll(chordTags.map { it.name })
		val lineFirstChord = chordTags.map { it.name }.firstOrNull { Chord.isChord(it) }
		if (lineFirstChord != null)
			applyToLineVariations(
				defaultVariationName,
				onDefault = { if (defaultFirstChord == null) defaultFirstChord = lineFirstChord },
				onVariation = { variationFirstChords.putIfAbsent(it, lineFirstChord) }
			)

		if (midiSongSelectTriggerTag != null)
			midiSongSelectTrigger = midiSongSelectTriggerTag.trigger

		if (midiProgramChangeTriggerTag != null)
			midiProgramChangeTrigger = midiProgramChangeTriggerTag.trigger

		if (bpmTag != null)
			applyToLineVariations(
				defaultVariationName,
				onDefault = { defaultBpm = bpmTag.bpm },
				onVariation = { variationBpms[it] = bpmTag.bpm }
			)

		if (linePauseDuration > 0L)
			applyToLineVariations(
				defaultVariationName,
				onDefault = { defaultTotalPauseDuration += linePauseDuration },
				onVariation = {
					variationTotalPauseDurations[it] =
						(variationTotalPauseDurations[it] ?: 0L) + linePauseDuration
				}
			)

		if (timeTag != null)
			applyToLineVariations(
				defaultVariationName,
				onDefault = { defaultDuration = timeTag.duration },
				onVariation = { variationDurations[it] = timeTag.duration }
			)

		if ((beatStartTag != null) || (beatStopTag != null))
			applyToLineVariations(
				defaultVariationName,
				onDefault = { hasDefaultBeatStartOrStop = true },
				onVariation = { mixedModeVariations.add(it) }
			)

		if (ratingTag != null)
			rating = ratingTag.rating

		if (yearTag != null)
			year = yearTag.year

		if (iconTag != null)
			icon = iconTag.icon

		if (capoTag != null)
			applyToLineVariations(
				defaultVariationName,
				onDefault = { defaultCapo = capoTag.value },
				onVariation = { variationCapos[it] = capoTag.value }
			)

		if (transposeTags.isNotEmpty()) {
			val transposeValues = transposeTags.map { it.value }
			applyToLineVariations(
				defaultVariationName,
				onDefault = { if (!defaultHasSeenContent) defaultTransposes.addAll(transposeValues) },
				onVariation = {
					if (!defaultHasSeenContent && !variationsWithContent.contains(it))
						variationTransposes.getOrPut(it) { mutableListOf() }.addAll(transposeValues)
				}
			)
		}

		if (line.lineWithNoTags.isNotBlank() || imageTags.isNotEmpty() || chordTags.isNotEmpty())
			applyToLineVariations(
				defaultVariationName,
				onDefault = {
					defaultBars += currentLineBeatInfo.bpl
					defaultHasSeenContent = true
				},
				onVariation = {
					variationBars[it] = (variationBars[it] ?: 0) + currentLineBeatInfo.bpl
					variationsWithContent.add(it)
				}
			)

		imageFiles.addAll(imageTags.map { it.filename })
		tags.addAll(tagTags.map { it.tag })
		return true
	}

	override fun getResult(): SongFile {
		val effectiveVariations =
			if (variations.isEmpty()) listOf(BeatPrompter.appResources.getString(R.string.defaultVariationName)) else variations
		val finalVariationSongInfo = effectiveVariations.associateWith { v ->
			VariationSongInfo(
				bpm = variationBpms[v] ?: defaultBpm,
				duration = variationDurations[v] ?: defaultDuration,
				key = (variationKeys[v] ?: defaultKey)?.takeIf { it.isNotBlank() },
				capo = variationCapos[v] ?: defaultCapo,
				transposes = defaultTransposes + (variationTransposes[v] ?: emptyList()),
				audioFiles = variationAudioTags[v]?.map { it.normalizedFilename } ?: emptyList(),
				isMixedMode = hasDefaultBeatStartOrStop || mixedModeVariations.contains(v),
				firstChord = defaultFirstChord ?: variationFirstChords[v],
				totalPauseDuration = defaultTotalPauseDuration + (variationTotalPauseDurations[v] ?: 0L),
				bars = defaultBars + (variationBars[v] ?: 0)
			)
		}
		return if (mTitle.isNullOrBlank())
			throw InvalidBeatPrompterFileException(R.string.noTitleFound, cachedCloudFile.name)
		else
			SongFile(
				cachedCloudFile,
				lines,
				mTitle!!,
				artist ?: "",
				imageFiles,
				tags.toSet(),
				midiProgramChangeTrigger
					?: SongTrigger.DEAD_TRIGGER,
				midiSongSelectTrigger
					?: SongTrigger.DEAD_TRIGGER,
				isFilterOnly,
				rating,
				year,
				icon,
				chords,
				errors,
				finalVariationSongInfo,
				userName
			)
	}
}
