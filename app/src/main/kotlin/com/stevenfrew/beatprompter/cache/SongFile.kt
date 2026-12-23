package com.stevenfrew.beatprompter.cache

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.cache.parse.TextContentProvider
import com.stevenfrew.beatprompter.chord.KeySignatureDefinition
import com.stevenfrew.beatprompter.midi.MidiTrigger
import com.stevenfrew.beatprompter.midi.SongTrigger
import com.stevenfrew.beatprompter.midi.TriggerType
import com.stevenfrew.beatprompter.song.SongInfo
import com.stevenfrew.beatprompter.song.VariationSongInfo
import com.stevenfrew.beatprompter.util.Utils.sortableString
import com.stevenfrew.beatprompter.util.normalize
import org.w3c.dom.Document
import org.w3c.dom.Element

@CacheXmlTag("song")
/**
 * A song file in the cache.
 */
class SongFile(
	cachedFile: CachedFile,
	override val lines: Int,
	override val title: String,
	override val artist: String,
	val imageFiles: List<String>,
	override val programChangeTrigger: MidiTrigger,
	override val songSelectTrigger: MidiTrigger,
	val isFilterOnly: Boolean,
	override val rating: Int,
	override val year: Int?,
	override val icon: String?,
	override val chords: List<String>,
	errors: List<ContentParsingError>,
	override val variationSongInfo: Map<String, VariationSongInfo> = emptyMap(),
	val parsedForUser: String = "",
) : CachedTextFile(cachedFile, errors), SongInfo {
	override val normalizedArtist = artist.normalize()
	override val normalizedTitle = title.normalize()
	override val sortableArtist = sortableString(artist)
	override val sortableTitle = sortableString(title)
	override val votes = 0

	override fun matchesTrigger(trigger: SongTrigger): Boolean =
		(songSelectTrigger == trigger) || (programChangeTrigger == trigger)

	override val defaultVariation: String
		get() =
			BeatPrompter.preferences.preferredVariation.let {
				if (variations.contains(it)) it else variations.firstOrNull() ?: ""
			}
	override val songContentProvider: TextContentProvider = cachedFile

	override fun writeToXML(doc: Document, element: Element) {
		super.writeToXML(doc, element)
		element.setAttribute(TITLE_ATTRIBUTE, title)
		element.setAttribute(ARTIST_ATTRIBUTE, artist)
		element.setAttribute(LINES_ATTRIBUTE, lines.toString())
		element.setAttribute(FILTER_ONLY_ATTRIBUTE, isFilterOnly.toString())
		element.setAttribute(RATING_ATTRIBUTE, rating.toString())
		year?.also { element.setAttribute(YEAR_ATTRIBUTE, year.toString()) }
		icon?.also { element.setAttribute(ICON_ATTRIBUTE, icon) }
		if (parsedForUser.isNotBlank())
			element.setAttribute(PARSED_FOR_USER_ATTRIBUTE, parsedForUser)

		writeStringsToElement(doc, element, IMAGE_FILES_TAG, imageFiles)
		writeStringsToElement(doc, element, CHORDS_TAG, chords.toSet())
		writeErrorsToElement(doc, element, errors)
		writeVariationSongInfoToElement(doc, element, variationSongInfo)

		if (!songSelectTrigger.isDeadTrigger)
			writeTriggerToElement(doc, element, SONG_SELECT_TRIGGER_TAG, songSelectTrigger)
		if (!programChangeTrigger.isDeadTrigger)
			writeTriggerToElement(doc, element, PROGRAM_CHANGE_TRIGGER_TAG, programChangeTrigger)
	}

	override fun getBaseKeySignature(variation: String): String? =
		KeySignatureDefinition.getKeySignature(getKey(variation), getFirstChord(variation), getCapo(variation))
			?.getDisplayString(BeatPrompter.preferences.displayUnicodeAccidentals)

	override fun getKeySignature(variation: String): String? =
		KeySignatureDefinition.getKeySignature(
			getKey(variation),
			getFirstChord(variation),
			getCapo(variation),
			getTransposes(variation),
		)?.getDisplayString(BeatPrompter.preferences.displayUnicodeAccidentals)

	companion object {
		private const val TITLE_ATTRIBUTE = "title"
		private const val ARTIST_ATTRIBUTE = "artist"
		private const val LINES_ATTRIBUTE = "lines"
		private const val BARS_ATTRIBUTE = "bars"
		private const val KEY_ATTRIBUTE = "key"
		private const val BPM_ATTRIBUTE = "bpm"
		private const val DURATION_ATTRIBUTE = "duration"
		private const val TOTAL_PAUSES_ATTRIBUTE = "totalPauses"
		private const val FILTER_ONLY_ATTRIBUTE = "filterOnly"
		private const val RATING_ATTRIBUTE = "rating"
		private const val YEAR_ATTRIBUTE = "year"
		private const val ICON_ATTRIBUTE = "icon"
		private const val CAPO_ATTRIBUTE = "capo"
		private const val FIRST_CHORD_ATTRIBUTE = "firstChord"
		private const val MIXED_MODE_ATTRIBUTE = "mixedMode"
		private const val AUTO_SYNC_ATTRIBUTE = "autoSync"
		private const val SEND_MIDI_CLOCK_ATTRIBUTE = "sendMidiClock"
		private const val PARSED_FOR_USER_ATTRIBUTE = "parsedForUser"

		private const val IMAGE_FILES_TAG = "imageFiles"
		private const val CHORDS_TAG = "chords"
		private const val LEGACY_TAGS_TAG = "tags"
		private const val VARIATION_INFO_TAG = "variationInfo"
		private const val VARIATION_ATTRIBUTE = "variation"
		private const val AUDIO_FILE_TAG = "audioFile"
		private const val TRANSPOSE_TAG = "transpose"
		private const val TAG_TAG = "tag"
		private const val ERROR_TAG = "error"
		private const val ERROR_LINE_NUMBER_ATTRIBUTE = "lineNumber"
		private const val ERROR_SOURCE_FILE_ATTRIBUTE = "sourceFile"
		private const val ERROR_BLOCKS_AUTO_SYNC_ATTRIBUTE = "blocksAutoSync"

		private const val PROGRAM_CHANGE_TRIGGER_TAG = "programChangeTrigger"
		private const val SONG_SELECT_TRIGGER_TAG = "songSelectTrigger"

		fun readSongInfoFromAttributes(element: Element?, cachedFile: CachedFile): SongFile? =
			if ((element?.hasAttribute(TITLE_ATTRIBUTE) == true) && element.hasAttribute(ARTIST_ATTRIBUTE)) {
				if (element.hasAttribute(BARS_ATTRIBUTE) || element.getElementsByTagName(LEGACY_TAGS_TAG).length > 0)
					return null
				val parsedForUser = element.getAttribute(PARSED_FOR_USER_ATTRIBUTE)
				if (!parsedForUser.equals(BeatPrompter.preferences.userName.trim(), ignoreCase = true))
					return null
				val title = element.getAttribute(TITLE_ATTRIBUTE)
				val artist = element.getAttribute(ARTIST_ATTRIBUTE)
				val linesString = element.getAttribute(LINES_ATTRIBUTE)
				val filterOnlyString = element.getAttribute(FILTER_ONLY_ATTRIBUTE)
				val ratingString = element.getAttribute(RATING_ATTRIBUTE)
				val yearString = element.getAttribute(YEAR_ATTRIBUTE).takeIf { it.isNotBlank() }
				val icon = element.getAttribute(ICON_ATTRIBUTE).takeIf { it.isNotBlank() }
				try {
					val lines = linesString.toInt()
					val filterOnly = filterOnlyString.toBoolean()
					val rating = ratingString.toInt()
					val year = yearString?.toInt()

					val imageFiles = getStringsFromElement(element, IMAGE_FILES_TAG)
					val chords = getStringsFromElement(element, CHORDS_TAG)
					val errors = getErrorsFromElement(element)

					val variationSongInfo = getVariationSongInfoFromElement(element)
					if (variationSongInfo.isEmpty())
						return null

					val programChangeTrigger = getSongTriggerFromElement(
						element,
						PROGRAM_CHANGE_TRIGGER_TAG,
						TriggerType.ProgramChange
					) ?: SongTrigger.DEAD_TRIGGER
					val songSelectTrigger =
						getSongTriggerFromElement(element, SONG_SELECT_TRIGGER_TAG, TriggerType.SongSelect)
							?: SongTrigger.DEAD_TRIGGER

					SongFile(
						cachedFile,
						lines,
						title,
						artist,
						imageFiles,
						programChangeTrigger,
						songSelectTrigger,
						filterOnly,
						rating,
						year,
						icon,
						chords,
						errors,
						variationSongInfo,
						parsedForUser
					)
				} catch (_: NumberFormatException) {
					// Attribute is garbage, we'll need to actually examine the file.
					null
				}
			} else null

		private fun getVariationSongInfoFromElement(element: Element): Map<String, VariationSongInfo> =
			linkedMapOf<String, VariationSongInfo>().apply {
				element.getElementsByTagName(VARIATION_INFO_TAG).also {
					repeat(it.length) { index ->
						val tagElement = it.item(index) as Element
						val variationName = tagElement.getAttribute(VARIATION_ATTRIBUTE)
						val bpm = tagElement.getAttribute(BPM_ATTRIBUTE).takeIf { s -> s.isNotBlank() }?.toDouble() ?: 0.0
						val duration = tagElement.getAttribute(DURATION_ATTRIBUTE).takeIf { s -> s.isNotBlank() }?.toLong() ?: 0L
						val key = tagElement.getAttribute(KEY_ATTRIBUTE).takeIf { s -> s.isNotBlank() }
						val capo = tagElement.getAttribute(CAPO_ATTRIBUTE).takeIf { s -> s.isNotBlank() }?.toInt() ?: 0
						val isMixedMode = tagElement.getAttribute(MIXED_MODE_ATTRIBUTE).toBoolean()
						val autoSync = tagElement.getAttribute(AUTO_SYNC_ATTRIBUTE).toBoolean()
						val sendMidiClock = tagElement.getAttribute(SEND_MIDI_CLOCK_ATTRIBUTE).takeIf { s -> s.isNotBlank() }?.toBooleanStrictOrNull()
						val firstChord = tagElement.getAttribute(FIRST_CHORD_ATTRIBUTE).takeIf { s -> s.isNotBlank() }
						val totalPauseDuration = tagElement.getAttribute(TOTAL_PAUSES_ATTRIBUTE).takeIf { s -> s.isNotBlank() }?.toLong() ?: 0L
						val bars = tagElement.getAttribute(BARS_ATTRIBUTE).takeIf { s -> s.isNotBlank() }?.toInt() ?: 0
						val audioFiles = getStringsFromElement(tagElement, AUDIO_FILE_TAG)
						val transposes = getStringsFromElement(tagElement, TRANSPOSE_TAG)
						val tags = getStringsFromElement(tagElement, TAG_TAG).toSet()
						this[variationName] = VariationSongInfo(
							bpm,
							duration,
							key,
							capo,
							transposes,
							audioFiles,
							isMixedMode,
							firstChord,
							totalPauseDuration,
							bars,
							autoSync,
							sendMidiClock,
							tags
						)
					}
				}
			}

		private fun getSongTriggerFromElement(
			element: Element,
			tag: String,
			type: TriggerType
		): SongTrigger? =
			element.getElementsByTagName(tag).takeIf { it.length > 0 }?.let {
				val tagElement = it.item(0) as Element
				return SongTrigger.readFromXml(tagElement, type)
			}

		private fun getStringsFromElement(element: Element, tag: String): List<String> =
			mutableListOf<String>().apply {
				element.getElementsByTagName(tag).run {
					repeat(length) {
						val tagElement = item(it)
						add(tagElement.textContent)
					}
				}
			}

		private fun getErrorsFromElement(element: Element): List<ContentParsingError> =
			mutableListOf<ContentParsingError>().apply {
				element.getElementsByTagName(ERROR_TAG).run {
					repeat(length) {
						val tagElement = item(it) as Element
						val lineNumber =
							tagElement.getAttribute(ERROR_LINE_NUMBER_ATTRIBUTE).takeIf(String::isNotBlank)?.toIntOrNull() ?: -1
						val sourceFile =
							tagElement.getAttribute(ERROR_SOURCE_FILE_ATTRIBUTE).takeIf(String::isNotBlank)
						val blocksAutoSync =
							tagElement.getAttribute(ERROR_BLOCKS_AUTO_SYNC_ATTRIBUTE).takeIf(String::isNotBlank)?.toBoolean() ?: true
						add(ContentParsingError(lineNumber, sourceFile, tagElement.textContent, blocksAutoSync))
					}
				}
			}

		private fun writeErrorsToElement(
			doc: Document,
			element: Element,
			errors: Iterable<ContentParsingError>
		) = errors.forEach { error ->
			doc.createElement(ERROR_TAG).apply {
				if (error.lineNumber != -1)
					setAttribute(ERROR_LINE_NUMBER_ATTRIBUTE, error.lineNumber.toString())
				error.sourceFile?.also { setAttribute(ERROR_SOURCE_FILE_ATTRIBUTE, it) }
				if (!error.blocksAutoSync)
					setAttribute(ERROR_BLOCKS_AUTO_SYNC_ATTRIBUTE, "false")
				textContent = error.message
				element.appendChild(this)
			}
		}

		private fun writeStringsToElement(
			doc: Document,
			element: Element,
			tag: String,
			values: Iterable<String>
		) = values.forEach {
			doc.createElement(tag).apply {
				textContent = it
				element.appendChild(this)
			}
		}

		private fun writeVariationSongInfoToElement(
			doc: Document,
			element: Element,
			variationSongInfo: Map<String, VariationSongInfo>
		) = variationSongInfo.forEach { [variationName, info] ->
			doc.createElement(VARIATION_INFO_TAG).apply {
				setAttribute(VARIATION_ATTRIBUTE, variationName)
				if (info.bpm != 0.0)
					setAttribute(BPM_ATTRIBUTE, info.bpm.toString())
				if (info.duration != 0L)
					setAttribute(DURATION_ATTRIBUTE, info.duration.toString())
				info.key?.takeIf { it.isNotBlank() }?.also { setAttribute(KEY_ATTRIBUTE, it) }
				if (info.capo != 0)
					setAttribute(CAPO_ATTRIBUTE, info.capo.toString())
				if (info.isMixedMode)
					setAttribute(MIXED_MODE_ATTRIBUTE, "true")
				if (info.autoSync)
					setAttribute(AUTO_SYNC_ATTRIBUTE, "true")
				info.sendMidiClock?.also { setAttribute(SEND_MIDI_CLOCK_ATTRIBUTE, it.toString()) }
				info.firstChord?.takeIf { it.isNotBlank() }?.also { setAttribute(FIRST_CHORD_ATTRIBUTE, it) }
				if (info.totalPauseDuration != 0L)
					setAttribute(TOTAL_PAUSES_ATTRIBUTE, info.totalPauseDuration.toString())
				if (info.bars != 0)
					setAttribute(BARS_ATTRIBUTE, info.bars.toString())
				writeStringsToElement(doc, this, AUDIO_FILE_TAG, info.audioFiles)
				writeStringsToElement(doc, this, TRANSPOSE_TAG, info.transposes)
				writeStringsToElement(doc, this, TAG_TAG, info.tags)
				element.appendChild(this)
			}
		}

		private fun writeTriggerToElement(
			doc: Document,
			element: Element,
			tag: String,
			trigger: MidiTrigger
		) = doc.createElement(tag).run {
			trigger.writeToXML(this)
			element.appendChild(this)
		}
	}
}
