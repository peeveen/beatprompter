package com.stevenfrew.beatprompter

import android.content.res.Configuration.ORIENTATION_LANDSCAPE
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.SongFile
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import com.stevenfrew.beatprompter.cache.parse.SongParser
import com.stevenfrew.beatprompter.graphics.DisplaySettings
import com.stevenfrew.beatprompter.graphics.Rect
import com.stevenfrew.beatprompter.mock.MockGlobalAppResources
import com.stevenfrew.beatprompter.mock.MockPlatformUtils
import com.stevenfrew.beatprompter.mock.MockPreferences
import com.stevenfrew.beatprompter.mock.MockSupportFileResolver
import com.stevenfrew.beatprompter.song.ScrollingMode
import com.stevenfrew.beatprompter.song.Song
import com.stevenfrew.beatprompter.song.event.AudioEvent
import com.stevenfrew.beatprompter.song.event.BaseEvent
import com.stevenfrew.beatprompter.song.event.BeatEvent
import com.stevenfrew.beatprompter.song.event.ClickEvent
import com.stevenfrew.beatprompter.song.event.CommentEvent
import com.stevenfrew.beatprompter.song.event.EndEvent
import com.stevenfrew.beatprompter.song.event.LineEvent
import com.stevenfrew.beatprompter.song.event.LinkedEvent
import com.stevenfrew.beatprompter.song.event.MidiEvent
import com.stevenfrew.beatprompter.song.event.PauseEvent
import com.stevenfrew.beatprompter.song.event.StartEvent
import com.stevenfrew.beatprompter.song.load.SongLoadInfo
import org.junit.jupiter.api.Assertions.assertEquals
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import java.io.StringWriter
import java.nio.file.Paths
import java.util.Date
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import kotlin.io.path.pathString

object TestUtils {
	init {
		BeatPrompter.appResources = MockGlobalAppResources()
		BeatPrompter.preferences = MockPreferences()
		BeatPrompter.platformUtils = MockPlatformUtils()
	}

	fun init() {}

	internal fun getTestFile(subfolder: String, filename: String): File {
		val testFilePath = Paths.get(TEST_DATA_FOLDER_PATH.pathString, subfolder, filename)
		val testFile = File(testFilePath.pathString)
		if (testFile.exists() && testFile.isFile)
			return testFile
		throw UnsupportedOperationException("Requested test file ${testFilePath.pathString} could not found.")
	}

	internal fun parseSong(
		songFile: File,
		scrollingMode: ScrollingMode = ScrollingMode.Beat,
		variation: String? = null,
		customTime: Long = 0L,
		connectedMidiDevices: Set<String> = emptySet(),
		sendMidiClockOverride: Boolean? = null,
		manualClockBpm: Double = 0.0,
		transposeShift: Int = 0,
		songFileValidator: ((SongFile) -> Unit)? = null
	): Pair<Song, List<ContentParsingError>> {
		val cachedFile =
			CachedFile(
				songFile,
				songFile.path,
				songFile.name,
				Date(songFile.lastModified()),
				"testContentHash",
				listOf(songFile.parent ?: "")
			)
		val songFileInfoParser = SongInfoParser(cachedFile)
		val parsedSongFile = songFileInfoParser.parse()
		songFileValidator?.invoke(parsedSongFile)
		val songLoadInfo = SongLoadInfo(
			parsedSongFile,
			variation ?: parsedSongFile.variations.first(),
			scrollingMode,
			TestDisplaySettings,
			TestDisplaySettings,
			transposeShift = transposeShift,
			customTime = customTime,
			sendMidiClockOverride = sendMidiClockOverride,
			manualClockBpm = manualClockBpm
		)
		val songParser = SongParser(
			songLoadInfo,
			MockSupportFileResolver(TEST_DATA_FOLDER_PATH.pathString),
			connectedMidiDevices = connectedMidiDevices
		)
		val song = songParser.parse()
		return song to songParser.errors
	}

	internal fun testSongFileEvents(
		filename: String,
		scrollingMode: ScrollingMode = ScrollingMode.Beat,
		songFileValidator: ((SongFile) -> Unit)? = null
	) {
		val songFile = getTestFile("songs", filename)
		val [song, errors] = parseSong(songFile, scrollingMode, songFileValidator = songFileValidator)
		checkExpectedSongEvents(songFile, song, errors)
	}

	private fun checkExpectedSongEvents(
		songFile: File,
		song: Song,
		errors: List<ContentParsingError>
	) {
		val nameWithoutExtension = songFile.nameWithoutExtension
		val songEvents = getSongEvents(song)
		val expectedEventsPath =
			Paths.get(songFile.parent, "${nameWithoutExtension}.expectedEvents.xml").pathString
		val parsedEventsPath =
			Paths.get(songFile.parent, "${nameWithoutExtension}.parsedEvents.xml").pathString
		val expectedErrorsPath =
			Paths.get(songFile.parent, "${nameWithoutExtension}.expectedErrors.txt").pathString
		val expectedEventsXml = readEventListXml(expectedEventsPath)
		val expectedErrors = readErrorList(expectedErrorsPath)
		assertEquals(expectedErrors, errors)
		val eventsXml = getEventListAsXml(songEvents)
		File(parsedEventsPath).writeText(eventsXml)
		if (expectedEventsXml != null)
			assertEquals(
				expectedEventsXml,
				eventsXml,
				"$nameWithoutExtension did not parse correctly. Compare output XML files for details."
			)
		else
			File(expectedEventsPath).writeText(eventsXml)
	}

	private val TestScreenSize = Rect(0, 0, 2000, 1000)
	private val TestDisplaySettings =
		DisplaySettings(ORIENTATION_LANDSCAPE, 8.0f, 80.0f, TestScreenSize)

	private val PROJECT_DIR_ABSOLUTE_PATH = Paths.get("").toAbsolutePath().toString()
	private val TEST_DATA_FOLDER_PATH = Paths.get(PROJECT_DIR_ABSOLUTE_PATH, "src/test/data")

	private fun getSongEvents(song: Song): List<BaseEvent> {
		val events = mutableListOf<BaseEvent>()
		var event: LinkedEvent? = song.currentEvent
		while (event != null) {
			events.add(event.event)
			event = event.nextEvent
		}
		return events
	}

	private fun readErrorList(filename: String): List<String> {
		val errorListFile = File(filename)
		if (errorListFile.exists() && errorListFile.isFile)
			return errorListFile.readLines()
		return listOf()
	}

	private fun readEventListXml(filename: String): String? {
		val eventListFile = File(filename)
		if (eventListFile.exists() && eventListFile.isFile)
			return eventListFile.readText()
		return null
	}

	private fun getEventListAsXml(events: List<BaseEvent>): String {
		val docBuilder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
		val document = docBuilder.newDocument()
		val root = document.createElement("events")
		document.appendChild(root)
		events.forEach {
			val eventElement = writeEventToXml(it, document)
			eventElement.setAttribute(TIME_ATTRIBUTE, it.eventTime.toString())
			root.appendChild(eventElement)
		}
		val transformer = TransformerFactory.newInstance().newTransformer()
		transformer.setOutputProperty(OutputKeys.INDENT, "yes")
		val stringWriter = StringWriter()
		val output = StreamResult(stringWriter)
		val input = DOMSource(document)
		transformer.transform(input, output)
		return stringWriter.toString()
	}

	private fun writeEventToXml(event: BaseEvent, document: Document): Element =
		when (event) {
			is AudioEvent -> writeAudioEventToXml(event, document)
			is BeatEvent -> writeBeatEventToXml(event, document)
			is ClickEvent -> writeClickEventToXml(document)
			is CommentEvent -> writeCommentEventToXml(event, document)
			is EndEvent -> writeEndEventToXml(document)
			is LineEvent -> writeLineEventToXml(event, document)
			is MidiEvent -> writeMidiEventToXml(event, document)
			is PauseEvent -> writePauseEventToXml(event, document)
			is StartEvent -> writeStartEventToXml(document)
			else -> throw UnsupportedOperationException("Don't know how to handle this event type.")
		}

	private const val AUDIO_EVENT_TAG_NAME = "audio"
	private const val BEAT_EVENT_TAG_NAME = "beat"
	private const val CLICK_EVENT_TAG_NAME = "click"
	private const val COMMENT_EVENT_TAG_NAME = "comment"
	private const val END_EVENT_TAG_NAME = "end"
	private const val LINE_EVENT_TAG_NAME = "line"
	private const val PAUSE_EVENT_TAG_NAME = "pause"
	private const val START_EVENT_TAG_NAME = "start"

	private const val TIME_ATTRIBUTE = "time"
	private const val VOLUME_ATTRIBUTE = "volume"
	private const val DURATION_ATTRIBUTE = "duration"
	private const val IS_BACKING_TRACK_ATTRIBUTE = "isBackingTrack"
	private const val BPM_ATTRIBUTE = "bpm"
	private const val BPB_ATTRIBUTE = "bpb"
	private const val BEAT_ATTRIBUTE = "beat"
	private const val CLICK_ATTRIBUTE = "click"
	private const val WILL_SCROLL_ON_BEAT_ATTRIBUTE = "willScrollOnBeat"
	private const val TEXT_ATTRIBUTE = "text"
	private const val AUDIENCE_ATTRIBUTE = "audience"
	private const val MESSAGES_ATTRIBUTE = "messages"
	private const val OFFSET_AMOUNT_ATTRIBUTE = "offsetAmount"
	private const val OFFSET_TYPE_ATTRIBUTE = "offsetType"
	private const val LINE_NUMBER_ATTRIBUTE = "lineNumber"
	private const val BEATS_ATTRIBUTE = "beats"
	private const val PATH_ATTRIBUTE = "path"
	private const val FILENAME_ATTRIBUTE = "filename"
	private const val ID_ATTRIBUTE = "id"
	private const val IS_IN_CHORUS_SECTION_ATTRIBUTE = "isInChorusSection"
	private const val SCROLLING_MODE_ATTRIBUTE = "scrollingMode"
	private const val SONG_PIXEL_POSITION_ATTRIBUTE = "songPixelPosition"
	private const val Y_START_SCROLL_TIME_ATTRIBUTE = "yStartScrollTime"
	private const val Y_STOP_SCROLL_TIME_ATTRIBUTE = "yStopScrollTime"
	private const val LINES_ATTRIBUTE = "lines"
	private const val WIDTH_ATTRIBUTE = "width"
	private const val HEIGHT_ATTRIBUTE = "height"
	private const val JUMP_SCROLL_INTERVALS_ATTRIBUTE = "jumpScrollIntervals"
	private const val PIXELS_TO_TIMES_ATTRIBUTE = "pixelsToTimes"
	private const val GRAPHIC_HEIGHTS_ATTRIBUTE = "graphicHeights"

	private fun writeAudioEventToXml(event: AudioEvent, document: Document): Element =
		document.createElement(AUDIO_EVENT_TAG_NAME).apply {
			setAttribute(VOLUME_ATTRIBUTE, event.volume.toString())
			setAttribute(DURATION_ATTRIBUTE, event.audioFile.duration.toString())
			setAttribute(IS_BACKING_TRACK_ATTRIBUTE, event.isBackingTrack.toString())
			setAttribute(PATH_ATTRIBUTE, event.audioFile.file.path)
			setAttribute(FILENAME_ATTRIBUTE, event.audioFile.file.name)
			setAttribute(ID_ATTRIBUTE, event.audioFile.id)
		}

	private fun writeBeatEventToXml(event: BeatEvent, document: Document): Element =
		document.createElement(BEAT_EVENT_TAG_NAME).apply {
			setAttribute(BPM_ATTRIBUTE, event.bpm.toString())
			setAttribute(BPB_ATTRIBUTE, event.bpb.toString())
			setAttribute(BEAT_ATTRIBUTE, event.beat.toString())
			setAttribute(CLICK_ATTRIBUTE, event.click.toString())
			setAttribute(WILL_SCROLL_ON_BEAT_ATTRIBUTE, event.willScrollOnBeat.toString())
		}

	private fun writeClickEventToXml(document: Document): Element =
		document.createElement(CLICK_EVENT_TAG_NAME)

	private fun writeCommentEventToXml(event: CommentEvent, document: Document): Element =
		document.createElement(COMMENT_EVENT_TAG_NAME).apply {
			setAttribute(TEXT_ATTRIBUTE, event.comment.text)
			setAttribute(AUDIENCE_ATTRIBUTE, "")
		}

	private fun writeEndEventToXml(document: Document): Element =
		document.createElement(END_EVENT_TAG_NAME)

	private fun writeLineEventToXml(event: LineEvent, document: Document): Element =
		document.createElement(LINE_EVENT_TAG_NAME).apply {
			setAttribute(DURATION_ATTRIBUTE, event.line.lineDuration.toString())
			setAttribute(IS_IN_CHORUS_SECTION_ATTRIBUTE, event.line.isInChorusSection.toString())
			setAttribute(SCROLLING_MODE_ATTRIBUTE, event.line.scrollMode.toString())
			setAttribute(SONG_PIXEL_POSITION_ATTRIBUTE, event.line.songPixelPosition.toString())
			setAttribute(Y_START_SCROLL_TIME_ATTRIBUTE, event.line.yStartScrollTime.toString())
			setAttribute(Y_STOP_SCROLL_TIME_ATTRIBUTE, event.line.yStopScrollTime.toString())
			setAttribute(LINES_ATTRIBUTE, event.line.measurements.lines.toString())
			setAttribute(WIDTH_ATTRIBUTE, event.line.measurements.lineWidth.toString())
			setAttribute(HEIGHT_ATTRIBUTE, event.line.measurements.lineHeight.toString())
			setAttribute(
				JUMP_SCROLL_INTERVALS_ATTRIBUTE,
				event.line.measurements.jumpScrollIntervals.joinToString(",")
			)
			setAttribute(
				PIXELS_TO_TIMES_ATTRIBUTE,
				event.line.measurements.pixelsToTimes.joinToString(",")
			)
			setAttribute(
				GRAPHIC_HEIGHTS_ATTRIBUTE,
				event.line.measurements.graphicHeights.joinToString(",")
			)
		}

	private fun writeMidiEventToXml(event: MidiEvent, document: Document): Element =
		document.createElement(LINE_EVENT_TAG_NAME).apply {
			setAttribute(OFFSET_AMOUNT_ATTRIBUTE, event.offset.amount.toString())
			setAttribute(OFFSET_TYPE_ATTRIBUTE, event.offset.offsetType.toString())
			setAttribute(LINE_NUMBER_ATTRIBUTE, event.offset.sourceFileLineNumber.toString())
			val messagesString = event.messages.joinToString(",") { message ->
				message.bytes.joinToString(" ") {
					it.toString(16)
				}
			}
			setAttribute(MESSAGES_ATTRIBUTE, messagesString)
		}

	private fun writePauseEventToXml(event: PauseEvent, document: Document): Element =
		document.createElement(PAUSE_EVENT_TAG_NAME).apply {
			setAttribute(BEATS_ATTRIBUTE, event.beats.toString())
			setAttribute(BEAT_ATTRIBUTE, event.beat.toString())
		}

	private fun writeStartEventToXml(document: Document): Element =
		document.createElement(START_EVENT_TAG_NAME)
}
