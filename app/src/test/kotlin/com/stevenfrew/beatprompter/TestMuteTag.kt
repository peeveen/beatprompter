package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.mock.MockPreferences
import com.stevenfrew.beatprompter.song.Song
import com.stevenfrew.beatprompter.song.event.AudioEvent
import com.stevenfrew.beatprompter.song.event.BaseEvent
import com.stevenfrew.beatprompter.song.event.BeatEvent
import com.stevenfrew.beatprompter.song.event.ClickEvent
import com.stevenfrew.beatprompter.song.event.LinkedEvent
import com.stevenfrew.beatprompter.ui.pref.MetronomeContext
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TestMuteTag {
	init {
		TestUtils.init()
	}

	private fun collectEvents(song: Song): List<BaseEvent> {
		val events = mutableListOf<BaseEvent>()
		var node: LinkedEvent? = song.currentEvent
		while (node != null) {
			events.add(node.event)
			node = node.nextEvent
		}
		return events
	}

	private fun parseWithMetronome(
		songText: String,
		metronomeContext: MetronomeContext,
		connectedMidiDevices: Set<String> = emptySet()
	): Pair<Song, List<com.stevenfrew.beatprompter.cache.parse.ContentParsingError>> {
		val previousPreferences = BeatPrompter.preferences
		BeatPrompter.preferences = MockPreferences(metronomeContext = metronomeContext)
		return try {
			val tempFile = File.createTempFile("test_mute_tag", ".txt").apply {
				deleteOnExit()
				writeText(songText.trimIndent())
			}
			TestUtils.parseSong(tempFile, connectedMidiDevices = connectedMidiDevices)
		} finally {
			BeatPrompter.preferences = previousPreferences
		}
	}

	@Test
	fun testMuteAtStartSuppressesAudioAndAllClicksIncludingCountIn() {
		val songText = """
			{title: Mute At Start Test}
			{bpm: 120}
			{bpb: 4}
			{bpl: 1}
			{count: 1}
			{mute}
			{audio: mock_audio.mp3}
			Line one
			Line two
		"""

		val [song, errors] = parseWithMetronome(songText, MetronomeContext.On)
		assertTrue(errors.isEmpty(), "Expected no errors, got: ${errors.map { it.message }}")
		assertTrue(song.mutedFromStart)

		val allEvents = collectEvents(song)
		assertTrue(song.audioEvents.isEmpty(), "Expected no audio events on song")
		assertTrue(allEvents.filterIsInstance<AudioEvent>().isEmpty(), "Expected no AudioEvents in event list")
		assertTrue(allEvents.filterIsInstance<ClickEvent>().isEmpty(), "Expected no ClickEvents when muted")

		// 4 count-in beats + 4 beats for line 1 + 4 beats for line 2 = 12 visual BeatEvents
		assertEquals(12, allEvents.filterIsInstance<BeatEvent>().size)
	}

	@Test
	fun testMuteAtStartSuppressesDuringCountInClicks() {
		val songText = """
			{title: Mute Count-In Test}
			{bpm: 120}
			{bpb: 4}
			{bpl: 1}
			{count: 1}
			{mute}
			Line one
		"""

		val [song, errors] = parseWithMetronome(songText, MetronomeContext.DuringCountIn)
		assertTrue(errors.isEmpty(), "Expected no errors, got: ${errors.map { it.message }}")
		assertTrue(song.mutedFromStart)

		val allEvents = collectEvents(song)
		assertTrue(allEvents.filterIsInstance<ClickEvent>().isEmpty(), "Expected no count-in ClickEvents when muted")
		assertEquals(8, allEvents.filterIsInstance<BeatEvent>().size)
	}

	@Test
	fun testMuteAfterHeaderAudioSuppressesPendingAudio() {
		val songText = """
			{title: Mute After Header Audio Test}
			{bpm: 120}
			{bpb: 4}
			{bpl: 1}
			{audio: mock_audio.mp3}
			{mute}
			Line one
		"""

		val [song, errors] = parseWithMetronome(songText, MetronomeContext.On)
		assertTrue(errors.isEmpty(), "Expected no errors, got: ${errors.map { it.message }}")
		assertTrue(song.mutedFromStart)

		val allEvents = collectEvents(song)
		assertTrue(song.audioEvents.isEmpty(), "Expected pending header audio to be suppressed")
		assertTrue(allEvents.filterIsInstance<AudioEvent>().isEmpty())
		assertTrue(allEvents.filterIsInstance<ClickEvent>().isEmpty())
	}

	@Test
	fun testMuteMidSongKeepsEarlierAudioAndClicksAndSuppressesLaterOnes() {
		val songText = """
			{title: Mute Mid Song Test}
			{bpm: 120}
			{bpb: 4}
			{bpl: 1}
			{audio: mock_audio.mp3}Line one<<
			{mute}
			{audio: mock_audio.mp3}Line two
			Line three
		"""

		val [song, errors] = parseWithMetronome(songText, MetronomeContext.On)
		assertTrue(errors.isEmpty(), "Expected no errors, got: ${errors.map { it.message }}")
		assertFalse(song.mutedFromStart)

		val allEvents = collectEvents(song)
		// First line's audio event is preserved (so silence kickstarter still runs in SongView),
		// while the second line's audio event is suppressed.
		assertEquals(1, song.audioEvents.size)
		assertEquals(1, allEvents.filterIsInstance<AudioEvent>().size)

		// Line one scrolled 2 beats early (<<), so line one owns 2 beats, and the remaining 2 rollover beats
		// plus line two (4 beats) plus line three (4 beats) occur at/after {mute}.
		// Only the 2 beats on line one should produce ClickEvents; all 12 BeatEvents remain intact.
		val beatEvents = allEvents.filterIsInstance<BeatEvent>()
		val clickEvents = allEvents.filterIsInstance<ClickEvent>()
		assertEquals(12, beatEvents.size)
		assertEquals(2, clickEvents.size)
	}

	@Test
	fun testMuteInsideConditionalMidiDeviceSection() {
		val songText = """
			{title: Conditional Mute Test}
			{bpm: 120}
			{bpb: 4}
			{bpl: 1}
			{with_midi_device: BackingPlayer}
			{mute}
			{end_with_midi_device}
			{audio: mock_audio.mp3}
			Line one
		"""

		val [unmutedSong, unmutedErrors] = parseWithMetronome(
			songText,
			MetronomeContext.On,
			connectedMidiDevices = emptySet()
		)
		assertTrue(unmutedErrors.isEmpty())
		assertFalse(unmutedSong.mutedFromStart)
		assertEquals(1, unmutedSong.audioEvents.size)
		assertEquals(4, collectEvents(unmutedSong).filterIsInstance<ClickEvent>().size)

		val [mutedSong, mutedErrors] = parseWithMetronome(
			songText,
			MetronomeContext.On,
			connectedMidiDevices = setOf("BackingPlayer")
		)
		assertTrue(mutedErrors.isEmpty())
		assertTrue(mutedSong.mutedFromStart)
		assertTrue(mutedSong.audioEvents.isEmpty())
		assertTrue(collectEvents(mutedSong).filterIsInstance<ClickEvent>().isEmpty())
	}
}
