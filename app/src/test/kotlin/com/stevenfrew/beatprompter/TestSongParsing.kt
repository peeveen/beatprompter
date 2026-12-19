package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.cache.parse.InvalidBeatPrompterFileException
import com.stevenfrew.beatprompter.song.ScrollingMode
import com.stevenfrew.beatprompter.util.bestScrollingMode
import org.junit.jupiter.api.assertThrows
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestSongParsing {
	init {
		TestUtils.init()
	}

	@Test
	fun testNoLines() {
		val songFile = TestUtils.getTestFile("songs", "001-NoLines.txt")
		val exception = assertThrows<InvalidBeatPrompterFileException> { TestUtils.parseSong(songFile) }
		assertEquals(R.string.no_lines_in_song_file.toString(), exception.message)
	}

	@Test
	fun testBarsAndCommasOnSameLine() =
		TestUtils.testSongFileEvents("002-BarsAndCommasSameLine.txt")

	@Test
	fun testTimingTrickery() =
		TestUtils.testSongFileEvents("003-TimingTrickery.txt")

	@Test
	fun testScrollbeatWithBPBChange() =
		TestUtils.testSongFileEvents("004-Scrollbeat&BPBChange.txt")

	@Test
	fun testBPBChange1() =
		TestUtils.testSongFileEvents("005-BPBChange1.txt")

	@Test
	fun testBPBChange2() =
		TestUtils.testSongFileEvents("006-BPBChange2.txt")

	@Test
	fun testScrollbeat() =
		TestUtils.testSongFileEvents("007-Scrollbeat.txt")

	@Test
	fun testBPBReductionWithScrollbeatAdjustments() =
		TestUtils.testSongFileEvents("008-BPBReductionWithScrollbeatAdjustments.txt")

	@Test
	fun testNoTitle() {
		val songFile = TestUtils.getTestFile("songs", "009-NoTitle.txt")
		val exception = assertThrows<InvalidBeatPrompterFileException> { TestUtils.parseSong(songFile) }
		assertEquals("${R.string.noTitleFound} 009-NoTitle.txt", exception.message)
	}

	@Test
	fun testSmoothScrolling() {
		TestUtils.testSongFileEvents("010-SmoothScrolling.txt", ScrollingMode.Smooth) {
			assertTrue(it.isSmoothScrollable)
		}
	}

	@Test
	fun testCustomTimeSmoothScrolling() {
		val songFile = TestUtils.getTestFile("songs", "002-BarsAndCommasSameLine.txt")
		val customTimeNano = com.stevenfrew.beatprompter.util.Utils.milliToNano(120000L)
		val parseResult = TestUtils.parseSong(
			songFile,
			ScrollingMode.Smooth,
			customTime = customTimeNano
		)
		val song = parseResult.first
		val errors = parseResult.second
		assertTrue(errors.isEmpty())
		assertTrue(song.smoothMode)
	}

	@Test
	fun testTitleTag() {
		val titleTag = com.stevenfrew.beatprompter.cache.parse.tag.song.TitleTag(
			"title",
			1,
			0,
			"Song Title, with a comma"
		)
		assertEquals("Song Title, with a comma", titleTag.title)
	}

	@Test
	fun testPlaceholderPreprocessing() {
		val tempFile = java.io.File.createTempFile("test_placeholders", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: My Main Title}
				{var: symtitle, My Sym Title}
				Line 1: [[title]]
				Line 2: [[symtitle]]
				Line 3: [[TITLE]] and [[SYMTITLE]]
				""".trimIndent()
			)
		}
		val [song, errors] = TestUtils.parseSong(tempFile)
		assertTrue(errors.isEmpty())
		assertEquals("My Main Title", song.songInfo.title)
		val textLines = song.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TextLine>()
		assertEquals(
			listOf(
				"Line 1: My Main Title",
				"Line 2: My Sym Title",
				"Line 3: My Main Title and My Sym Title"
			),
			textLines.map { it.text }
		)

		// {title} does not redefine a preceding {var: symtitle, ...}
		val precedeFile = java.io.File.createTempFile("test_symtitle_precedes_title", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{var: symtitle, ABC}
				{title: DEF}
				Line 1: [[title]] / [[symtitle]]
				""".trimIndent()
			)
		}
		val [precedeSong, precedeErrors] = TestUtils.parseSong(precedeFile)
		assertTrue(precedeErrors.isEmpty(), "Unexpected errors: $precedeErrors")
		val precedeLines = precedeSong.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TextLine>()
		assertEquals(listOf("Line 1: DEF / ABC"), precedeLines.map { it.text })

		// Built-in variables title, user, and variation cannot be redefined via {var}
		val reservedFile = java.io.File.createTempFile("test_reserved_vars", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Reserved Var Test}
				{var: title, Fake Title}
				{var: TITLE, Fake Title 2}
				{var: user, Fake User}
				{var: variation, Fake Var}
				Line 1: [[title]]
				""".trimIndent()
			)
		}
		val [reservedSong, reservedErrors] = TestUtils.parseSong(reservedFile)
		assertEquals(4, reservedErrors.distinct().size, "Expected 4 reserved-variable errors, got: $reservedErrors")
		val reservedLines = reservedSong.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TextLine>()
		assertEquals(listOf("Line 1: Reserved Var Test"), reservedLines.map { it.text })
	}

	@Test
	fun testDefaultSymbolicTitle() {
		val tempFile = java.io.File.createTempFile("test_default_symtitle", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Is You Is, Or Is You Ain't My Baby?}
				Line 1: [[symtitle]]
				""".trimIndent()
			)
		}
		val [song, errors] = TestUtils.parseSong(tempFile)
		assertTrue(errors.isEmpty())
		val textLines = song.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TextLine>()
		assertEquals(listOf("Line 1: IsYouIs,OrIsYouAin'tMyBaby"), textLines.map { it.text })
	}

	@Test
	fun testVariableTagAndPlaceholders() {
		val varSongText = """
			{var: myvar, Hello World}
			{variable: numvar, 123}
			{title: Variable Test}
			Line 1: [[myvar]]
			Line 2: [[numvar]]
			Line 3: [[missing_optional?]]
			{var: numvar, 456}
			Line 4: [[numvar]]
		""".trimIndent()

		val tempFile = java.io.File.createTempFile("test_var_tag", ".txt").apply {
			deleteOnExit()
			writeText(varSongText)
		}

		val parseResult = TestUtils.parseSong(tempFile)
		val song = parseResult.first
		val errors = parseResult.second
		assertTrue(errors.isEmpty())
		val textLines = song.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TextLine>()
		assertEquals("Line 1: Hello World", textLines[0].text)
		assertEquals("Line 2: 123", textLines[1].text)
		assertEquals("Line 3:", textLines[2].text)
		assertEquals("Line 4: 456", textLines[3].text)

		val badNameFile1 = java.io.File.createTempFile("test_var_bad1", ".txt").apply {
			deleteOnExit()
			writeText("{title: Test}\n{var: 123bad, val}\nLine 1")
		}
		val badResult1 = TestUtils.parseSong(badNameFile1)
		assertTrue(badResult1.second.isNotEmpty())

		val badNameFile2 = java.io.File.createTempFile("test_var_bad2", ".txt").apply {
			deleteOnExit()
			writeText("{title: Test}\n{var: badvar?, val}\nLine 1")
		}
		val badResult2 = TestUtils.parseSong(badNameFile2)
		assertTrue(badResult2.second.isNotEmpty())

		val badValueFile = java.io.File.createTempFile("test_var_bad_val", ".txt").apply {
			deleteOnExit()
			writeText("{title: Test}\n{var: badval, {include:Intro}}\nLine 1")
		}
		val badValueResult = TestUtils.parseSong(badValueFile)
		assertTrue(badValueResult.second.isNotEmpty())

		val missingReqFile = java.io.File.createTempFile("test_var_missing_req", ".txt").apply {
			deleteOnExit()
			writeText("{title: Test}\nLine 1: [[undefined_var]]")
		}
		val missingReqResult = TestUtils.parseSong(missingReqFile)
		assertTrue(missingReqResult.second.isNotEmpty())
	}

	@Test
	fun testCrlfErrorLineNumbers() {
		val crlfSongText = "{t:Error Line Number Bug}\r\n" +
			"{st:Google Drive}\r\n" +
			"{variation:Unaccompanied}\r\n" +
			"{bpm:120}\r\n" +
			"\r\n" +
			"{bpl:2}\r\n" +
			",[COUNT-IN]\r\n" +
			"{audio:DoesNotExist.mp3}\r\n" +
			"Oh something something something"

		val crlfFile = java.io.File.createTempFile("test_crlf_err", ".txt").apply {
			deleteOnExit()
			writeText(crlfSongText)
		}

		val emptyResolver = object : com.stevenfrew.beatprompter.cache.parse.SupportFileResolver {
			override fun getMappedAudioFiles(filename: String) =
				emptyList<com.stevenfrew.beatprompter.cache.AudioFile>()

			override fun getMappedImageFiles(filename: String) =
				emptyList<com.stevenfrew.beatprompter.cache.ImageFile>()
		}

		val cachedFile = com.stevenfrew.beatprompter.cache.CachedFile(
			crlfFile, "id", crlfFile.name, java.util.Date(), "hash", emptyList()
		)
		val songInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(cachedFile).parse()
		val loadInfo = com.stevenfrew.beatprompter.song.load.SongLoadInfo(
			songInfo, "Default", com.stevenfrew.beatprompter.song.ScrollingMode.Beat,
			com.stevenfrew.beatprompter.graphics.DisplaySettings(
				1,
				8.0f,
				80.0f,
				com.stevenfrew.beatprompter.graphics.Rect(0, 0, 1000, 1000)
			),
			com.stevenfrew.beatprompter.graphics.DisplaySettings(
				1,
				8.0f,
				80.0f,
				com.stevenfrew.beatprompter.graphics.Rect(0, 0, 1000, 1000)
			)
		)
		val parser = com.stevenfrew.beatprompter.cache.parse.SongParser(loadInfo, emptyResolver)
		parser.parse()
		val errors = parser.errors

		val err3 = errors.first { it.lineNumber == 3 }
		assertEquals(3, err3.lineNumber)
	}

	@Test
	fun testAudioAndImageInOptionalVariationSection() {
		val songText = """
			{title: Optional Section Audio Test}
			{variations: Default}
			{varstart: NonExistent?}
			{audio: missing_audio.wav}
			{image: missing_image.png}
			{varend}
			Verse 1
		""".trimIndent()

		val songTempFile = java.io.File.createTempFile("test_opt_section_audio", ".txt").apply {
			deleteOnExit()
			writeText(songText)
		}

		val emptyResolver = object : com.stevenfrew.beatprompter.cache.parse.SupportFileResolver {
			override fun getMappedAudioFiles(filename: String) =
				emptyList<com.stevenfrew.beatprompter.cache.AudioFile>()

			override fun getMappedImageFiles(filename: String) =
				emptyList<com.stevenfrew.beatprompter.cache.ImageFile>()
		}

		val cachedFile = com.stevenfrew.beatprompter.cache.CachedFile(
			songTempFile, "id", songTempFile.name, java.util.Date(), "hash", emptyList()
		)
		val songInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(cachedFile).parse()
		val loadInfo = com.stevenfrew.beatprompter.song.load.SongLoadInfo(
			songInfo, "Default", com.stevenfrew.beatprompter.song.ScrollingMode.Beat,
			com.stevenfrew.beatprompter.graphics.DisplaySettings(
				1,
				8.0f,
				80.0f,
				com.stevenfrew.beatprompter.graphics.Rect(0, 0, 1000, 1000)
			),
			com.stevenfrew.beatprompter.graphics.DisplaySettings(
				1,
				8.0f,
				80.0f,
				com.stevenfrew.beatprompter.graphics.Rect(0, 0, 1000, 1000)
			)
		)
		val parser = com.stevenfrew.beatprompter.cache.parse.SongParser(loadInfo, emptyResolver)
		parser.parse()
		assertTrue(parser.errors.isEmpty())
	}

	@Test
	fun testOptionalImageTag() {
		val tag = com.stevenfrew.beatprompter.cache.parse.tag.song.ImageTag("image", 1, 0, "chart.png?")
		assertTrue(tag.isOptional)
		assertEquals("chart.png", tag.filename)

		val emptyResolver = object : com.stevenfrew.beatprompter.cache.parse.SupportFileResolver {
			override fun getMappedAudioFiles(filename: String) =
				emptyList<com.stevenfrew.beatprompter.cache.AudioFile>()

			override fun getMappedImageFiles(filename: String) =
				emptyList<com.stevenfrew.beatprompter.cache.ImageFile>()
		}

		val optImageFile = java.io.File.createTempFile("test_opt_image", ".txt").apply {
			deleteOnExit()
			writeText("{title: Opt Image}\n{image: missing_chart.png?}")
		}
		val cachedFile = com.stevenfrew.beatprompter.cache.CachedFile(
			optImageFile, "id", optImageFile.name, java.util.Date(), "hash", emptyList()
		)
		val songInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(cachedFile).parse()
		val loadInfo = com.stevenfrew.beatprompter.song.load.SongLoadInfo(
			songInfo, "Default", com.stevenfrew.beatprompter.song.ScrollingMode.Beat,
			com.stevenfrew.beatprompter.graphics.DisplaySettings(
				1,
				8.0f,
				80.0f,
				com.stevenfrew.beatprompter.graphics.Rect(0, 0, 1000, 1000)
			),
			com.stevenfrew.beatprompter.graphics.DisplaySettings(
				1,
				8.0f,
				80.0f,
				com.stevenfrew.beatprompter.graphics.Rect(0, 0, 1000, 1000)
			)
		)
		val parserOpt = com.stevenfrew.beatprompter.cache.parse.SongParser(loadInfo, emptyResolver)
		parserOpt.parse()
		assertTrue(parserOpt.errors.isEmpty())

		val reqImageFile = java.io.File.createTempFile("test_req_image", ".txt").apply {
			deleteOnExit()
			writeText("{title: Req Image}\n{image: missing_chart.png}")
		}
		val reqCachedFile = com.stevenfrew.beatprompter.cache.CachedFile(
			reqImageFile, "id2", reqImageFile.name, java.util.Date(), "hash", emptyList()
		)
		val reqSongInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(reqCachedFile).parse()
		val reqLoadInfo = com.stevenfrew.beatprompter.song.load.SongLoadInfo(
			reqSongInfo, "Default", com.stevenfrew.beatprompter.song.ScrollingMode.Beat,
			com.stevenfrew.beatprompter.graphics.DisplaySettings(
				1,
				8.0f,
				80.0f,
				com.stevenfrew.beatprompter.graphics.Rect(0, 0, 1000, 1000)
			),
			com.stevenfrew.beatprompter.graphics.DisplaySettings(
				1,
				8.0f,
				80.0f,
				com.stevenfrew.beatprompter.graphics.Rect(0, 0, 1000, 1000)
			)
		)
		val parserReq = com.stevenfrew.beatprompter.cache.parse.SongParser(reqLoadInfo, emptyResolver)
		parserReq.parse()
		assertTrue(parserReq.errors.isNotEmpty())
	}

	@Test
	fun testImageTagInBeatMode() {
		val tag = com.stevenfrew.beatprompter.cache.parse.tag.song.ImageTag("image", 1, 0, "chart.png")
		assertEquals("chart.png", tag.filename)
	}

	@Test
	fun testPlaceholderError() {
		val errorTempFile = java.io.File.createTempFile("test_placeholders_error", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				Line 1: [[title]]
				{title: Late Title}
				""".trimIndent()
			)
		}
		val errorParseResult = TestUtils.parseSong(errorTempFile)
		val errorList = errorParseResult.second
		assertTrue(errorList.isNotEmpty())
	}

	@Test
	fun testAudioLatencyTag() {
		val tempFile = java.io.File.createTempFile("test_audio_latency", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Test Audio Latency}
				{audiolatency: 250}
				Some song text
				""".trimIndent()
			)
		}
		val parseResult = TestUtils.parseSong(tempFile)
		val song = parseResult.first
		val errors = parseResult.second
		assertTrue(errors.isEmpty())
		assertEquals(250, song.audioLatency)

		val badFile = java.io.File.createTempFile("test_audio_latency_bad", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Test Audio Latency Bad}
				{audiolatency: invalid}
				Some song text
				""".trimIndent()
			)
		}
		val badParseResult = TestUtils.parseSong(badFile)
		assertTrue(badParseResult.second.isNotEmpty())
	}

	@Test
	fun testOptionalAudioTagParsing() {
		val tag =
			com.stevenfrew.beatprompter.cache.parse.tag.song.AudioTag("audio", 1, 0, "my_track.mp3?")
		assertTrue(tag.isOptional)
		assertEquals("my_track.mp3", tag.filename)

		val reqTag =
			com.stevenfrew.beatprompter.cache.parse.tag.song.AudioTag("audio", 1, 0, "my_track.mp3")
		kotlin.test.assertFalse(reqTag.isOptional)
		assertEquals("my_track.mp3", reqTag.filename)

		val emptyResolver = object : com.stevenfrew.beatprompter.cache.parse.SupportFileResolver {
			override fun getMappedAudioFiles(filename: String) =
				emptyList<com.stevenfrew.beatprompter.cache.AudioFile>()

			override fun getMappedImageFiles(filename: String) =
				emptyList<com.stevenfrew.beatprompter.cache.ImageFile>()
		}

		val songFile = java.io.File.createTempFile("test_opt_audio", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Optional Audio Test}
				{variations: Default}
				{audio: missing_track.mp3?}
				Verse 1
				""".trimIndent()
			)
		}

		val cachedFile = com.stevenfrew.beatprompter.cache.CachedFile(
			songFile, "id", songFile.name, java.util.Date(), "hash", emptyList()
		)
		val songInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(cachedFile).parse()
		val loadInfo = com.stevenfrew.beatprompter.song.load.SongLoadInfo(
			songInfo, "Default", com.stevenfrew.beatprompter.song.ScrollingMode.Beat,
			com.stevenfrew.beatprompter.graphics.DisplaySettings(
				1,
				8.0f,
				80.0f,
				com.stevenfrew.beatprompter.graphics.Rect(0, 0, 1000, 1000)
			),
			com.stevenfrew.beatprompter.graphics.DisplaySettings(
				1,
				8.0f,
				80.0f,
				com.stevenfrew.beatprompter.graphics.Rect(0, 0, 1000, 1000)
			)
		)
		val parserOpt = com.stevenfrew.beatprompter.cache.parse.SongParser(loadInfo, emptyResolver)
		parserOpt.parse()
		assertTrue(parserOpt.errors.isEmpty())

		val reqSongFile = java.io.File.createTempFile("test_req_audio", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Required Audio Test}
				{variations: Default}
				{audio: missing_track.mp3}
				Verse 1
				""".trimIndent()
			)
		}
		val reqCachedFile = com.stevenfrew.beatprompter.cache.CachedFile(
			reqSongFile, "id2", reqSongFile.name, java.util.Date(), "hash", emptyList()
		)
		val reqSongInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(reqCachedFile).parse()
		val reqLoadInfo = com.stevenfrew.beatprompter.song.load.SongLoadInfo(
			reqSongInfo, "Default", com.stevenfrew.beatprompter.song.ScrollingMode.Beat,
			com.stevenfrew.beatprompter.graphics.DisplaySettings(
				1,
				8.0f,
				80.0f,
				com.stevenfrew.beatprompter.graphics.Rect(0, 0, 1000, 1000)
			),
			com.stevenfrew.beatprompter.graphics.DisplaySettings(
				1,
				8.0f,
				80.0f,
				com.stevenfrew.beatprompter.graphics.Rect(0, 0, 1000, 1000)
			)
		)
		val parserReq = com.stevenfrew.beatprompter.cache.parse.SongParser(reqLoadInfo, emptyResolver)
		parserReq.parse()
		assertTrue(parserReq.errors.isNotEmpty())
	}

	@Test
	fun testOptionalVariationTags() {
		val badVariationsFile = java.io.File.createTempFile("test_bad_variations", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Bad Variations}
				{variations: Normal, Acoustic?}
				Verse 1
				""".trimIndent()
			)
		}
		val badVarResult = TestUtils.parseSong(badVariationsFile)
		assertTrue(badVarResult.second.isNotEmpty())

		val optionalVarStartFile = java.io.File.createTempFile("test_opt_varstart", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Optional Varstart}
				{varstart: NonExistent?}
				Optional Section
				{varend}
				Normal Section
				""".trimIndent()
			)
		}
		val optStartResult = TestUtils.parseSong(optionalVarStartFile)
		assertTrue(optStartResult.second.isEmpty())

		val optionalVarXStartFile = java.io.File.createTempFile("test_opt_varxstart", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Optional Varxstart}
				{varxstart: NonExistent?}
				Included Section
				{varxend}
				Normal Section
				""".trimIndent()
			)
		}
		val optXStartResult = TestUtils.parseSong(optionalVarXStartFile)
		assertTrue(optXStartResult.second.isEmpty())

		val reqVarStartFile = java.io.File.createTempFile("test_req_varstart", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Required Varstart}
				{varstart: NonExistent}
				Some Section
				{varend}
				""".trimIndent()
			)
		}
		val reqStartResult = TestUtils.parseSong(reqVarStartFile)
		assertTrue(reqStartResult.second.isNotEmpty())
	}

	@Test
	fun testTimeTrack() {
		TestUtils.testSongFileEvents("011-TimeTrack.txt", ScrollingMode.Smooth) {
			assertTrue(it.isSmoothScrollable)
		}
	}

	@Test
	fun testBeatStartStopScrollBeat() {
		TestUtils.testSongFileEvents("012-BeatStartStopScrollBeat.txt")
	}

	@Test
	fun testAudioNone() {
		val songFile = TestUtils.getTestFile("songs", "013-AudioNone.txt")
		val parseResult = TestUtils.parseSong(songFile, ScrollingMode.Beat, variation = "Var2")
		val songVar2 = parseResult.first
		val errors = parseResult.second
		assertTrue(errors.isEmpty())
		assertEquals(listOf("mock_audio.mp3"), songVar2.songInfo.getAudioFiles("Var1"))
		assertEquals(listOf("none"), songVar2.songInfo.getAudioFiles("Var2"))
		assertEquals(listOf("mock_audio.mp3"), songVar2.songInfo.getAudioFiles("Var3"))
		assertTrue(songVar2.audioEvents.isEmpty())
	}

	@Test
	fun testBeatStartOwnLine() {
		TestUtils.testSongFileEvents("014-BeatStartOwnLine.txt")
	}

	@Test
	fun testBeatStopOwnLine() {
		TestUtils.testSongFileEvents("015-BeatStopOwnLine.txt")
	}

	@Test
	fun testShortManualSectionScrollEndPixel() {
		val songFile = java.io.File.createTempFile("test_short_manual", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Short Manual Section Song}
				{bpm: 120}{bpl: 1}
				,{beatstart}Verse 1
				,{beatstop}
				Manual Line 1
				Manual Line 2
				""".trimIndent()
			)
		}

		val parseResult = TestUtils.parseSong(songFile)
		val song = parseResult.first
		val errors = parseResult.second
		assertTrue(errors.isEmpty())

		val lastBeatLine =
			song.lines.last { it.scrollMode === com.stevenfrew.beatprompter.song.ScrollingMode.Beat }
		val firstManualLine = lastBeatLine.nextLine!!
		assertEquals(com.stevenfrew.beatprompter.song.ScrollingMode.Manual, firstManualLine.scrollMode)
		assertEquals(firstManualLine.songPixelPosition, song.scrollEndPixel)
	}

	@Test
	fun testUltimateGuitarAlwaysShowsCapoOnTitleScreen() {
		assertEquals(false, com.stevenfrew.beatprompter.BeatPrompter.preferences.showCapo)
		val expectedCapoString =
			com.stevenfrew.beatprompter.BeatPrompter.appResources.getString(R.string.capoPrefix) + " 3"

		// Regular song file respects showCapo == false
		val regularSongFile = java.io.File.createTempFile("test_regular_capo", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Regular Capo Song}
				{capo: 3}
				[G]Hello world
				""".trimIndent()
			)
		}
		val [regularSong, regularErrors] = TestUtils.parseSong(regularSongFile)
		assertTrue(regularErrors.isEmpty())
		assertTrue(regularSong.startScreenStrings.none { it.text == expectedCapoString })

		val displaySettings = com.stevenfrew.beatprompter.graphics.DisplaySettings(
			1,
			8.0f,
			80.0f,
			com.stevenfrew.beatprompter.graphics.Rect(0, 0, 1000, 1000)
		)

		fun parseUgSong(songTitle: String, songCapo: Int): com.stevenfrew.beatprompter.song.Song {
			val tabInfo = io.mockk.mockk<com.github.peeveen.ultimateguitar.TabInfo>(relaxed = true) {
				io.mockk.every { songName } returns songTitle
				io.mockk.every { artistName } returns "UG Artist"
				io.mockk.every { key } returns ""
			}
			val ugSongInfo =
				io.mockk.spyk(com.stevenfrew.beatprompter.song.UltimateGuitarSongInfo(tabInfo))
			io.mockk.every { ugSongInfo.capo } returns songCapo
			io.mockk.every { ugSongInfo.songContentProvider } returns object :
				com.stevenfrew.beatprompter.cache.parse.TextContentProvider {
				override fun getContent(): String = "{title: $songTitle}\n[G]Hello world"
			}
			val loadInfo = com.stevenfrew.beatprompter.song.load.SongLoadInfo(
				ugSongInfo,
				"Default",
				com.stevenfrew.beatprompter.song.ScrollingMode.Manual,
				displaySettings,
				displaySettings
			)
			return com.stevenfrew.beatprompter.cache.parse.SongParser(
				loadInfo,
				com.stevenfrew.beatprompter.mock.MockSupportFileResolver("")
			).parse()
		}

		// Ultimate Guitar song ignores showCapo == false when capo != 0
		val ugSong = parseUgSong("UG Capo Song", 3)
		assertTrue(ugSong.startScreenStrings.any { it.text == expectedCapoString })

		// Ultimate Guitar song with capo == 0 does not show capo
		val ugNoCapoSong = parseUgSong("UG No Capo Song", 0)
		val capoPrefix =
			com.stevenfrew.beatprompter.BeatPrompter.appResources.getString(R.string.capoPrefix)
		assertTrue(ugNoCapoSong.startScreenStrings.none { it.text.startsWith(capoPrefix) })
	}

	@Test
	fun testPerVariationBpmWithVarxstartAndFragments() {
		val previousCollection = com.stevenfrew.beatprompter.cache.Cache.cachedCloudItems
		try {
			val globalFragFile = java.io.File.createTempFile("test_global_var_bpm", ".txt").apply {
				deleteOnExit()
				writeText(
					"""
					{fragment:Global}
					{var:Guitaraoke,Guitaraoke}
					{var:Minimal,Minimal}
					{var:Drums,Drums}
					{var:Unaccompanied,Unaccompanied}
					{var:AudioFragment,RepertoireAudio}
					{var:DrumMachine,BOSS BOSS_RC-10R}
					{with_midi_device:[[DrumMachine]]}
					{mute}
					{end_with_midi_device}
					""".trimIndent()
				)
			}
			val audioFragFile = java.io.File.createTempFile("test_audio_var_bpm", ".txt").apply {
				deleteOnExit()
				writeText(
					"""
					{fragment:RepertoireAudio}
					{varstart:[[Guitaraoke]]?}
					{audio:[[symtitle]]_[[Guitaraoke]][[%1?]].wav}
					{varend}
					{varstart:[[Drums]]?}
					{audio:[[symtitle]]_[[Drums]][[%1?]].wav}
					{varend}
					{varstart:[[Unaccompanied]]?}
					{audio:none}
					{varend}
					""".trimIndent()
				)
			}
			val globalFragment = com.stevenfrew.beatprompter.cache.parse.FragmentFileParser(
				com.stevenfrew.beatprompter.cache.CachedFile(
					globalFragFile,
					"global_var_bpm",
					globalFragFile.name,
					java.util.Date(),
					"hash1",
					emptyList()
				)
			).parse()
			val audioFragment = com.stevenfrew.beatprompter.cache.parse.FragmentFileParser(
				com.stevenfrew.beatprompter.cache.CachedFile(
					audioFragFile, "audio_var_bpm", audioFragFile.name, java.util.Date(), "hash2", emptyList()
				)
			).parse()

			com.stevenfrew.beatprompter.cache.Cache.cachedCloudItems =
				com.stevenfrew.beatprompter.cache.CachedCloudCollection().apply {
					add(globalFragment)
					add(audioFragment)
				}

			val songFile = java.io.File.createTempFile("test_varxstart_bpm", ".txt").apply {
				deleteOnExit()
				writeText(
					"""
					{t:Is You Is Or Is You Ain't My Baby?}
					{st:Louis Jordan}
					{variations:[[Drums]],[[Unaccompanied]]}
					{include:[[AudioFragment]]}
					{capo:3}{year:1944}
					#RC-10R = Jazz, BrushSwg, 120bpm
					{varxstart:[[Unaccompanied]]}
					{bpm:120}{bpl:2}
					{varxend}

					,[COUNT-IN]
					[Am] [G] [F] [E7]
					[Am] [G] [F] [E7]
					""".trimIndent()
				)
			}

			val cachedFile = com.stevenfrew.beatprompter.cache.CachedFile(
				songFile, "song_varxstart_bpm", songFile.name, java.util.Date(), "hash3", emptyList()
			)
			val songInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(cachedFile).parse()

			assertEquals(listOf("Drums", "Unaccompanied"), songInfo.variations)
			assertTrue(songInfo.isBeatScrollable)
			assertTrue(songInfo.isBeatScrollable("Drums"))
			assertEquals(120.0, songInfo.getBpm("Drums"))
			assertEquals(ScrollingMode.Beat, songInfo.bestScrollingMode("Drums"))

			kotlin.test.assertFalse(songInfo.isBeatScrollable("Unaccompanied"))
			assertEquals(0.0, songInfo.getBpm("Unaccompanied"))
			assertEquals(ScrollingMode.Manual, songInfo.bestScrollingMode("Unaccompanied"))

			// Also verify variation-scoped audio files didn't leak across variations
			assertEquals(listOf("isyouisorisyouain'tmybaby_drums.wav"), songInfo.getAudioFiles("Drums"))
			assertEquals(listOf("none"), songInfo.getAudioFiles("Unaccompanied"))
			assertTrue(songInfo.hasAudio("Drums"))
			kotlin.test.assertFalse(songInfo.hasAudio("Unaccompanied"))

			// Parsing Unaccompanied using its bestScrollingMode produces Manual mode with bpm 0.0 and no BPM on title screen
			val [unaccompaniedSong, unaccompaniedErrors] = TestUtils.parseSong(
				songFile,
				songInfo.bestScrollingMode("Unaccompanied"),
				variation = "Unaccompanied"
			)
			assertTrue(unaccompaniedErrors.isEmpty())
			assertTrue(unaccompaniedSong.manualMode)
			assertEquals(0.0, unaccompaniedSong.bpm)
			val bpmPrefix =
				com.stevenfrew.beatprompter.BeatPrompter.appResources.getString(R.string.bpmPrefix)
			assertTrue(unaccompaniedSong.startScreenStrings.none { it.text.startsWith(bpmPrefix) })

			// Parsing Drums using its bestScrollingMode produces Beat mode with bpm 120.0
			val [drumsSong, _] = TestUtils.parseSong(
				songFile,
				songInfo.bestScrollingMode("Drums"),
				variation = "Drums"
			)
			kotlin.test.assertFalse(drumsSong.manualMode)
			assertEquals(120.0, drumsSong.bpm)

			// Verify XML persistence round-trip preserves variationBpms
			val docBuilder = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
			val doc = docBuilder.newDocument()
			val elem = doc.createElement("song")
			songInfo.writeToXML(doc, elem)
			val loadedFromXml =
				com.stevenfrew.beatprompter.cache.SongFile.readSongInfoFromAttributes(elem, cachedFile)
			kotlin.test.assertNotNull(loadedFromXml)
			assertEquals(120.0, loadedFromXml.getBpm("Drums"))
			assertTrue(loadedFromXml.isBeatScrollable("Drums"))
			assertEquals(0.0, loadedFromXml.getBpm("Unaccompanied"))
			kotlin.test.assertFalse(loadedFromXml.isBeatScrollable("Unaccompanied"))

			// Verify legacy XML without variationInfo returns null to trigger re-parse
			val variationElements = elem.getElementsByTagName("variationInfo")
			while (variationElements.length > 0)
				elem.removeChild(variationElements.item(0))
			kotlin.test.assertNull(
				com.stevenfrew.beatprompter.cache.SongFile.readSongInfoFromAttributes(elem, cachedFile)
			)
		} finally {
			com.stevenfrew.beatprompter.cache.Cache.cachedCloudItems = previousCollection
		}
	}

	@Test
	fun testPerVariationBpmEdgeCases() {
		// 1. Multi-line varxstart / varstart with BPM
		val singleLineFile = java.io.File.createTempFile("test_var_bpm", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{t:Var BPM}
				{variations:Drums,Unaccompanied,Fast}
				{varxstart:Unaccompanied}
				{bpm:120}
				{varxend}
				{varstart:Fast}
				{bpm:145}
				{varend}
				{varstart:Drums}
				{beatstop}
				{varend}
				[C]Hello
				""".trimIndent()
			)
		}
		val singleLineInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(
			com.stevenfrew.beatprompter.cache.CachedFile(
				singleLineFile, "sl1", singleLineFile.name, java.util.Date(), "h1", emptyList()
			)
		).parse()
		assertEquals(120.0, singleLineInfo.getBpm("Drums"))
		assertEquals(0.0, singleLineInfo.getBpm("Unaccompanied"))
		assertEquals(145.0, singleLineInfo.getBpm("Fast"))
		assertTrue(singleLineInfo.isMixedMode("Drums"))
		kotlin.test.assertFalse(singleLineInfo.isMixedMode("Unaccompanied"))
		kotlin.test.assertFalse(singleLineInfo.isMixedMode("Fast"))

		// 2. BPM defined before {variations:...}, with one variation overriding it
		val beforeVariationsFile = java.io.File.createTempFile("test_bpm_before_vars", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{t:BPM Before Variations}
				{bpm:110}
				{variations:Normal,Fast}
				{varstart:Fast}
				{bpm:130}
				{varend}
				[C]Hello
				""".trimIndent()
			)
		}
		val beforeVarsInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(
			com.stevenfrew.beatprompter.cache.CachedFile(
				beforeVariationsFile, "bv1", beforeVariationsFile.name, java.util.Date(), "h2", emptyList()
			)
		).parse()
		assertEquals(110.0, beforeVarsInfo.getBpm("Normal"))
		assertEquals(130.0, beforeVarsInfo.getBpm("Fast"))

		// 3. BPM inside optional {varstart:NonExistent?} with no {variations} tag
		val noVarsOptionalFile = java.io.File.createTempFile("test_novars_opt_bpm", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{t:No Vars Optional BPM}
				{varstart:NonExistent?}
				{bpm:120}
				{varend}
				[C]Hello
				""".trimIndent()
			)
		}
		val noVarsInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(
			com.stevenfrew.beatprompter.cache.CachedFile(
				noVarsOptionalFile, "nv1", noVarsOptionalFile.name, java.util.Date(), "h3", emptyList()
			)
		).parse()
		kotlin.test.assertFalse(noVarsInfo.isBeatScrollable)
		kotlin.test.assertFalse(noVarsInfo.isBeatScrollable(noVarsInfo.defaultVariation))
	}

	@Test
	fun testPerVariationDurationAndSmoothScrollability() {
		// 1. {time:...} excluded for Unaccompanied
		val songFile = java.io.File.createTempFile("test_var_time", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{t:Per Variation Smooth}
				{variations:Drums,Unaccompanied}
				{varxstart:Unaccompanied}
				{time:3:00}
				{varxend}
				[C]Hello
				""".trimIndent()
			)
		}
		val cachedFile = com.stevenfrew.beatprompter.cache.CachedFile(
			songFile, "vt1", songFile.name, java.util.Date(), "h1", emptyList()
		)
		val songInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(cachedFile).parse()

		assertTrue(songInfo.isSmoothScrollable)
		assertTrue(songInfo.isSmoothScrollable("Drums"))
		assertEquals(
			com.stevenfrew.beatprompter.util.Utils.milliToNano(180_000L),
			songInfo.getDuration("Drums")
		)
		assertEquals(ScrollingMode.Smooth, songInfo.bestScrollingMode("Drums"))

		kotlin.test.assertFalse(songInfo.isSmoothScrollable("Unaccompanied"))
		assertEquals(0L, songInfo.getDuration("Unaccompanied"))
		assertEquals(ScrollingMode.Manual, songInfo.bestScrollingMode("Unaccompanied"))

		// XML round-trip preserves variationDurations
		val docBuilder = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
		val doc = docBuilder.newDocument()
		val elem = doc.createElement("song")
		songInfo.writeToXML(doc, elem)
		val loadedFromXml =
			com.stevenfrew.beatprompter.cache.SongFile.readSongInfoFromAttributes(elem, cachedFile)
		kotlin.test.assertNotNull(loadedFromXml)
		assertTrue(loadedFromXml.isSmoothScrollable("Drums"))
		assertEquals(
			com.stevenfrew.beatprompter.util.Utils.milliToNano(180_000L),
			loadedFromXml.getDuration("Drums")
		)
		kotlin.test.assertFalse(loadedFromXml.isSmoothScrollable("Unaccompanied"))
		assertEquals(0L, loadedFromXml.getDuration("Unaccompanied"))

		// Legacy XML without variationInfo returns null to trigger re-parse
		val variationElements = elem.getElementsByTagName("variationInfo")
		while (variationElements.length > 0)
			elem.removeChild(variationElements.item(0))
		kotlin.test.assertNull(
			com.stevenfrew.beatprompter.cache.SongFile.readSongInfoFromAttributes(elem, cachedFile)
		)

		// 2. {time:track} is only smooth-scrollable on variations that actually have audio
		val timeTrackFile = java.io.File.createTempFile("test_var_time_track", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{t:Per Variation Time Track}
				{variations:Drums,Unaccompanied}
				{time:track}
				{varstart:Drums}
				{audio:drums.wav}
				{varend}
				{varstart:Unaccompanied}
				{audio:none}
				{varend}
				[C]Hello
				""".trimIndent()
			)
		}
		val timeTrackInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(
			com.stevenfrew.beatprompter.cache.CachedFile(
				timeTrackFile, "vt2", timeTrackFile.name, java.util.Date(), "h2", emptyList()
			)
		).parse()
		assertTrue(timeTrackInfo.isSmoothScrollable("Drums"))
		assertEquals(ScrollingMode.Smooth, timeTrackInfo.bestScrollingMode("Drums"))
		kotlin.test.assertFalse(timeTrackInfo.isSmoothScrollable("Unaccompanied"))
		assertEquals(ScrollingMode.Manual, timeTrackInfo.bestScrollingMode("Unaccompanied"))

		// 3. {time:...} before {variations:...} overridden by {varstart}
		val beforeVarsFile = java.io.File.createTempFile("test_time_before_vars", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{t:Time Before Variations}
				{time:3:00}
				{variations:Normal,Extended}
				{varstart:Extended}
				{time:4:30}
				{varend}
				[C]Hello
				""".trimIndent()
			)
		}
		val beforeVarsInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(
			com.stevenfrew.beatprompter.cache.CachedFile(
				beforeVarsFile, "vt3", beforeVarsFile.name, java.util.Date(), "h3", emptyList()
			)
		).parse()
		assertEquals(
			com.stevenfrew.beatprompter.util.Utils.milliToNano(180_000L),
			beforeVarsInfo.getDuration("Normal")
		)
		assertEquals(
			com.stevenfrew.beatprompter.util.Utils.milliToNano(270_000L),
			beforeVarsInfo.getDuration("Extended")
		)
	}

	@Test
	fun testMidiAliasApostropheNormalization() {
		val previousCollection = com.stevenfrew.beatprompter.cache.Cache.cachedCloudItems
		try {
			val aliasFile = java.io.File.createTempFile("test_apostrophe_aliases", ".txt").apply {
				deleteOnExit()
				writeText(
					"""
					{midi_aliases:SongPresets}
					{midi_alias:Base’Preset}
					{midi_send:0xC_, ?1}
					{midi_alias:IsYouIsOrIsYouAin’tMyBaby}
					{Base'Preset:5}
					""".trimIndent()
				)
			}
			val parsedAliasFile = com.stevenfrew.beatprompter.cache.parse.MidiAliasFileParser(
				com.stevenfrew.beatprompter.cache.CachedFile(
					aliasFile, "alias_apos", aliasFile.name, java.util.Date(), "h1", emptyList()
				)
			).parse()
			assertTrue(parsedAliasFile.errors.isEmpty())

			com.stevenfrew.beatprompter.cache.Cache.cachedCloudItems =
				com.stevenfrew.beatprompter.cache.CachedCloudCollection().apply {
					add(parsedAliasFile)
				}

			val songFile = java.io.File.createTempFile("test_apostrophe_song", ".txt").apply {
				deleteOnExit()
				writeText(
					"""
					{title:Is You Is Or Is You Ain't My Baby?}
					{[[symtitle]]}
					[Am]Hello
					""".trimIndent()
				)
			}

			val [song, errors] = TestUtils.parseSong(songFile)
			assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
			assertTrue(song.initialMidiMessages.isNotEmpty())
		} finally {
			com.stevenfrew.beatprompter.cache.Cache.cachedCloudItems = previousCollection
		}
	}

	@Test
	fun testPerVariationKeyAndCapo() {
		// 1. Mutually exclusive {key} and {capo} per variation + XML round-trip
		val songFile = java.io.File.createTempFile("test_var_key_capo", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{t:Per Variation Key And Capo}
				{variations:Band,Solo}
				{varstart:Band}
				{key:G}
				{capo:2}
				{varend}
				{varstart:Solo}
				{key:D}
				{capo:0}
				{varend}
				[G]Hello
				""".trimIndent()
			)
		}
		val cachedFile = com.stevenfrew.beatprompter.cache.CachedFile(
			songFile, "vkc1", songFile.name, java.util.Date(), "h1", emptyList()
		)
		val songInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(cachedFile).parse()
		assertTrue(songInfo.errors.isEmpty(), "Unexpected SongInfo errors: ${songInfo.errors}")
		assertEquals("G", songInfo.getKey("Band"))
		assertEquals("D", songInfo.getKey("Solo"))
		assertEquals("G", songInfo.getKeySignature("Band"))
		assertEquals("D", songInfo.getKeySignature("Solo"))
		assertEquals(2, songInfo.getCapo("Band"))
		assertEquals(0, songInfo.getCapo("Solo"))

		// Start screen reflects each variation's key & capo
		val previousPreferences = com.stevenfrew.beatprompter.BeatPrompter.preferences
		try {
			com.stevenfrew.beatprompter.BeatPrompter.preferences =
				com.stevenfrew.beatprompter.mock.MockPreferences(showKey = true, showCapo = true)
			val keyPrefix =
				com.stevenfrew.beatprompter.BeatPrompter.appResources.getString(R.string.keyPrefix)
			val capoPrefix =
				com.stevenfrew.beatprompter.BeatPrompter.appResources.getString(R.string.capoPrefix)

			val [bandSong, bandErrors] = TestUtils.parseSong(songFile, variation = "Band")
			assertTrue(bandErrors.isEmpty(), "Unexpected Band errors: $bandErrors")
			assertTrue(bandSong.startScreenStrings.any { it.text == "$keyPrefix: G" })
			assertTrue(bandSong.startScreenStrings.any { it.text == "$capoPrefix 2" })

			val [soloSong, soloErrors] = TestUtils.parseSong(songFile, variation = "Solo")
			assertTrue(soloErrors.isEmpty(), "Unexpected Solo errors: $soloErrors")
			assertTrue(soloSong.startScreenStrings.any { it.text == "$keyPrefix: D" })
			assertTrue(soloSong.startScreenStrings.none { it.text.startsWith(capoPrefix) })
		} finally {
			com.stevenfrew.beatprompter.BeatPrompter.preferences = previousPreferences
		}

		// XML round-trip preserves variationKeys and variationCapos
		val docBuilder = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
		val doc = docBuilder.newDocument()
		val elem = doc.createElement("song")
		songInfo.writeToXML(doc, elem)
		val loadedFromXml =
			com.stevenfrew.beatprompter.cache.SongFile.readSongInfoFromAttributes(elem, cachedFile)
		kotlin.test.assertNotNull(loadedFromXml)
		assertEquals("G", loadedFromXml.getKey("Band"))
		assertEquals("D", loadedFromXml.getKey("Solo"))
		assertEquals(2, loadedFromXml.getCapo("Band"))
		assertEquals(0, loadedFromXml.getCapo("Solo"))

		// Legacy XML without variationInfo returns null to trigger re-parse
		val variationElements = elem.getElementsByTagName("variationInfo")
		while (variationElements.length > 0)
			elem.removeChild(variationElements.item(0))
		kotlin.test.assertNull(
			com.stevenfrew.beatprompter.cache.SongFile.readSongInfoFromAttributes(elem, cachedFile)
		)

		// 2. Default {key}/{capo} before {variations}, overridden by one variation (and inferred key from capo)
		val inferredFile = java.io.File.createTempFile("test_var_capo_inferred", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{t:Capo Inferred Key}
				{capo:2}
				{variations:Capoed,Open}
				{varstart:Open}
				{capo:0}
				{varend}
				[G]Hello
				""".trimIndent()
			)
		}
		val inferredInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(
			com.stevenfrew.beatprompter.cache.CachedFile(
				inferredFile, "vkc2", inferredFile.name, java.util.Date(), "h2", emptyList()
			)
		).parse()
		assertTrue(inferredInfo.errors.isEmpty(), "Unexpected errors: ${inferredInfo.errors}")
		assertEquals(2, inferredInfo.getCapo("Capoed"))
		assertEquals(0, inferredInfo.getCapo("Open"))
		assertEquals("A", inferredInfo.getKeySignature("Capoed"))
		assertEquals("G", inferredInfo.getKeySignature("Open"))

		// 3. Duplicate unconditional {key} outside conditional sections still reports OncePerFile error
		val dupKeyFile = java.io.File.createTempFile("test_dup_uncond_key", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{t:Duplicate Key}
				{key:G}
				{key:D}
				[G]Hello
				""".trimIndent()
			)
		}
		val dupKeyInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(
			com.stevenfrew.beatprompter.cache.CachedFile(
				dupKeyFile, "vkc3", dupKeyFile.name, java.util.Date(), "h3", emptyList()
			)
		).parse()
		assertTrue(
			dupKeyInfo.errors.any { it.message.contains("${R.string.tag_used_multiple_times_in_file}") },
			"Expected OncePerFile error for duplicate unconditional {key}, got: ${dupKeyInfo.errors}"
		)
	}

	@Test
	fun testTransposeAffectsKeySignature() {
		// 1. Per-variation semitone and target-key {transpose}, no double-transpose in SongParser, XML round-trip
		val songFile = java.io.File.createTempFile("test_var_transpose", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{t:Per Variation Transpose}
				{variations:Band,Solo,Original}
				{key:G}
				{varstart:Band}
				{transpose:+2}
				{varend}
				{varstart:Solo}
				{transpose:D}
				{varend}
				[G]Hello
				""".trimIndent()
			)
		}
		val cachedFile = com.stevenfrew.beatprompter.cache.CachedFile(
			songFile, "vt1", songFile.name, java.util.Date(), "h1", emptyList()
		)
		val songInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(cachedFile).parse()
		assertTrue(songInfo.errors.isEmpty(), "Unexpected SongInfo errors: ${songInfo.errors}")
		assertEquals("A", songInfo.getKeySignature("Band"))
		assertEquals("D", songInfo.getKeySignature("Solo"))
		assertEquals("G", songInfo.getKeySignature("Original"))
		assertEquals("G", songInfo.getBaseKeySignature("Band"))
		assertEquals("G", songInfo.getBaseKeySignature("Solo"))

		val previousPreferences = com.stevenfrew.beatprompter.BeatPrompter.preferences
		try {
			com.stevenfrew.beatprompter.BeatPrompter.preferences =
				com.stevenfrew.beatprompter.mock.MockPreferences(showKey = true, showCapo = true)
			val keyPrefix =
				com.stevenfrew.beatprompter.BeatPrompter.appResources.getString(R.string.keyPrefix)

			val [bandSong, bandErrors] = TestUtils.parseSong(songFile, variation = "Band")
			assertTrue(bandErrors.isEmpty(), "Unexpected Band errors: $bandErrors")
			assertTrue(bandSong.startScreenStrings.any { it.text == "$keyPrefix: A" })
			val bandLine = bandSong.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TextLine>().first()
			assertEquals("A", bandLine.chordMap?.getChordDisplayString("G"))

			val [soloSong, soloErrors] = TestUtils.parseSong(songFile, variation = "Solo")
			assertTrue(soloErrors.isEmpty(), "Unexpected Solo errors: $soloErrors")
			assertTrue(soloSong.startScreenStrings.any { it.text == "$keyPrefix: D" })
			val soloLine = soloSong.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TextLine>().first()
			assertEquals("D", soloLine.chordMap?.getChordDisplayString("G"))

			val [origSong, origErrors] = TestUtils.parseSong(songFile, variation = "Original")
			assertTrue(origErrors.isEmpty(), "Unexpected Original errors: $origErrors")
			assertTrue(origSong.startScreenStrings.any { it.text == "$keyPrefix: G" })
			val origLine = origSong.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TextLine>().first()
			assertEquals("G", origLine.chordMap?.getChordDisplayString("G"))
		} finally {
			com.stevenfrew.beatprompter.BeatPrompter.preferences = previousPreferences
		}

		val docBuilder = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
		val doc = docBuilder.newDocument()
		val elem = doc.createElement("song")
		songInfo.writeToXML(doc, elem)
		val loadedFromXml =
			com.stevenfrew.beatprompter.cache.SongFile.readSongInfoFromAttributes(elem, cachedFile)
		kotlin.test.assertNotNull(loadedFromXml)
		assertEquals("A", loadedFromXml.getKeySignature("Band"))
		assertEquals("D", loadedFromXml.getKeySignature("Solo"))
		assertEquals("G", loadedFromXml.getKeySignature("Original"))

		// 2. {capo:2} + {transpose:-2} with no {key}: chords played in G, sounding key A
		val capoTransposeFile = java.io.File.createTempFile("test_capo_transpose", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{t:Capo Plus Transpose}
				{capo:2}
				{transpose:-2}
				[A]Hello
				""".trimIndent()
			)
		}
		val capoTransposeInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(
			com.stevenfrew.beatprompter.cache.CachedFile(
				capoTransposeFile, "vt2", capoTransposeFile.name, java.util.Date(), "h2", emptyList()
			)
		).parse()
		assertTrue(capoTransposeInfo.errors.isEmpty(), "Unexpected errors: ${capoTransposeInfo.errors}")
		assertEquals("A", capoTransposeInfo.keySignature)
		val [capoSong, capoErrors] = TestUtils.parseSong(capoTransposeFile)
		assertTrue(capoErrors.isEmpty(), "Unexpected errors: $capoErrors")
		val capoLine = capoSong.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TextLine>().first()
		assertEquals("G", capoLine.chordMap?.getChordDisplayString("A"))

		// 3. Mid-song {transpose} after content does not change opening key
		val midSongFile = java.io.File.createTempFile("test_midsong_transpose", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{t:Mid Song Modulation}
				{key:G}
				[G]Verse 1
				{transpose:+1}
				[G]Verse 2
				""".trimIndent()
			)
		}
		val midSongInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(
			com.stevenfrew.beatprompter.cache.CachedFile(
				midSongFile, "vt3", midSongFile.name, java.util.Date(), "h3", emptyList()
			)
		).parse()
		assertTrue(midSongInfo.errors.isEmpty(), "Unexpected errors: ${midSongInfo.errors}")
		assertEquals("G", midSongInfo.keySignature)

		// 4. {transpose} on the very first content line DOES affect opening key
		val firstLineFile = java.io.File.createTempFile("test_firstline_transpose", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{t:First Line Transpose}
				{key:G}
				{transpose:+2}[G]Verse 1
				""".trimIndent()
			)
		}
		val firstLineInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(
			com.stevenfrew.beatprompter.cache.CachedFile(
				firstLineFile, "vt4", firstLineFile.name, java.util.Date(), "h4", emptyList()
			)
		).parse()
		assertTrue(firstLineInfo.errors.isEmpty(), "Unexpected errors: ${firstLineInfo.errors}")
		assertEquals("A", firstLineInfo.keySignature)

		// 5. Variation-specific intro in one variation does not block header {transpose} in another
		val introFile = java.io.File.createTempFile("test_var_intro_transpose", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{t:Var Intro Transpose}
				{variations:Band,Solo}
				{key:G}
				{varstart:Band}
				[G]Band intro
				{varend}
				{varstart:Solo}
				{transpose:+2}
				[G]Solo start
				{varend}
				""".trimIndent()
			)
		}
		val introInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(
			com.stevenfrew.beatprompter.cache.CachedFile(
				introFile, "vt5", introFile.name, java.util.Date(), "h5", emptyList()
			)
		).parse()
		assertTrue(introInfo.errors.isEmpty(), "Unexpected errors: ${introInfo.errors}")
		assertEquals("G", introInfo.getKeySignature("Band"))
		assertEquals("A", introInfo.getKeySignature("Solo"))
	}

	@Test
	fun testPerVariationFirstChordPauseAndBars() {
		val songFile = java.io.File.createTempFile("test_var_struct", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{t:Per Variation Structure}
				{variations:Band,Solo}
				{bpl:4}
				{varstart:Band}
				{pause:10}
				[Em]Band intro line 1
				[G]Band intro line 2
				{varend}
				{varstart:Solo}
				{pause:3}
				[C]Solo intro line
				{varend}
				[Am]Shared verse line
				""".trimIndent()
			)
		}
		val cachedFile = com.stevenfrew.beatprompter.cache.CachedFile(
			songFile, "vs1", songFile.name, java.util.Date(), "h1", emptyList()
		)
		val songInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(cachedFile).parse()
		assertTrue(songInfo.errors.isEmpty(), "Unexpected errors: ${songInfo.errors}")

		assertEquals("Em", songInfo.getFirstChord("Band"))
		assertEquals("C", songInfo.getFirstChord("Solo"))
		assertEquals("Em", songInfo.getKeySignature("Band"))
		assertEquals("C", songInfo.getKeySignature("Solo"))
		assertEquals(com.stevenfrew.beatprompter.util.Utils.milliToNano(10_000L), songInfo.getTotalPauseDuration("Band"))
		assertEquals(com.stevenfrew.beatprompter.util.Utils.milliToNano(3_000L), songInfo.getTotalPauseDuration("Solo"))
		assertEquals(12, songInfo.getBars("Band"))
		assertEquals(8, songInfo.getBars("Solo"))

		// XML round-trip preserves firstChord, totalPauseDuration, and bars per variation
		val docBuilder = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
		val doc = docBuilder.newDocument()
		val elem = doc.createElement("song")
		songInfo.writeToXML(doc, elem)
		val loadedFromXml =
			com.stevenfrew.beatprompter.cache.SongFile.readSongInfoFromAttributes(elem, cachedFile)
		kotlin.test.assertNotNull(loadedFromXml)
		assertEquals("Em", loadedFromXml.getFirstChord("Band"))
		assertEquals("C", loadedFromXml.getFirstChord("Solo"))
		assertEquals(com.stevenfrew.beatprompter.util.Utils.milliToNano(10_000L), loadedFromXml.getTotalPauseDuration("Band"))
		assertEquals(com.stevenfrew.beatprompter.util.Utils.milliToNano(3_000L), loadedFromXml.getTotalPauseDuration("Solo"))
		assertEquals(12, loadedFromXml.getBars("Band"))
		assertEquals(8, loadedFromXml.getBars("Solo"))
	}

	@Test
	fun testSongFileXmlRoundTripPreservesErrors() {
		val tempDir = kotlin.io.path.createTempDirectory("song_error_xml_test").toFile()
		try {
			val fragFile = java.io.File(tempDir, "broken_frag.txt").apply {
				writeText("{fragment:BrokenFrag}\n{bpm:notanumber}\n")
			}
			val cachedFrag = com.stevenfrew.beatprompter.cache.CachedFile(
				fragFile, "frag1", fragFile.name, java.util.Date(), "hf1", emptyList()
			)
			val parsedFrag = com.stevenfrew.beatprompter.cache.parse.FragmentFileParser(cachedFrag).parse()
			com.stevenfrew.beatprompter.cache.Cache.cachedCloudItems.clear()
			com.stevenfrew.beatprompter.cache.Cache.cachedCloudItems.add(parsedFrag)

			val songDiskFile = java.io.File(tempDir, "broken_song.txt").apply {
				writeText(
					"""
					{title:Broken Song}
					{artist:Tester}
					{rating:99}
					{include:BrokenFrag}
					Hello world
					""".trimIndent()
				)
			}
			val cachedSong = com.stevenfrew.beatprompter.cache.CachedFile(
				songDiskFile, "song1", songDiskFile.name, java.util.Date(), "hs1", emptyList()
			)
			val parsedSong = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(cachedSong).parse()
			assertEquals(2, parsedSong.errors.size, "Expected song + fragment error: ${parsedSong.errors}")
			assertTrue(parsedSong.errors.any { it.sourceFile == null && it.lineNumber == 3 })
			assertTrue(parsedSong.errors.any { it.sourceFile == "BrokenFrag" && it.lineNumber == 2 })

			val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
			val elem = doc.createElement("song")
			parsedSong.writeToXML(doc, elem)
			val loadedFromXml =
				com.stevenfrew.beatprompter.cache.SongFile.readSongInfoFromAttributes(elem, cachedSong)
			kotlin.test.assertNotNull(loadedFromXml)
			assertEquals(parsedSong.errors, loadedFromXml.errors)
		} finally {
			com.stevenfrew.beatprompter.cache.Cache.cachedCloudItems.clear()
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun testVariationSongInfoBpmUsesFirstBeatDrivenLine() {
		val tempDir = kotlin.io.path.createTempDirectory("starting_bpm_test").toFile()
		try {
			// 1. Mid-song tempo change: uses first beat-driven line's BPM, not the last {bpm}
			val tempoChangeFile = java.io.File(tempDir, "tempo_change.txt").apply {
				writeText(
					"""
					{title:Tempo Change}
					{bpm:110}
					{bpm:120}
					{pause:5}Intro pause
					[C]First beat line
					{bpm:150}
					[G]Faster chorus
					{bpm:90}
					[Am]Slow outro
					""".trimIndent()
				)
			}
			val tempoChangeInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(
				com.stevenfrew.beatprompter.cache.CachedFile(
					tempoChangeFile, "tc1", tempoChangeFile.name, java.util.Date(), "h1", emptyList()
				)
			).parse()
			assertEquals(120.0, tempoChangeInfo.bpm)

			// 2. Mixed-mode song: ignores BPM during manual intro before {beatstart} and ignores later changes
			val mixedModeFile = java.io.File(tempDir, "mixed_mode_bpm.txt").apply {
				writeText(
					"""
					{title:Mixed Mode BPM}
					{bpm:100}
					[C]Manual intro line
					{bpm:128}
					{beatstart}
					[G]First beat-driven line
					{bpm:160}
					[D]Faster beat line
					{beatstop}
					""".trimIndent()
				)
			}
			val mixedModeInfo = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(
				com.stevenfrew.beatprompter.cache.CachedFile(
					mixedModeFile, "mm1", mixedModeFile.name, java.util.Date(), "h2", emptyList()
				)
			).parse()
			assertTrue(mixedModeInfo.isMixedMode(mixedModeInfo.defaultVariation))
			assertEquals(128.0, mixedModeInfo.bpm)
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun testBracesDisallowedInTagValues() {
		val tempDir = kotlin.io.path.createTempDirectory("braces_in_tags_test").toFile()
		try {
			val badTagsFile = java.io.File(tempDir, "braces_in_tags.txt").apply {
				writeText(
					"""
					{title: Valid Title}
					{artist: Open { Only}
					{c: Play {softly} here}
					{var: a, {foo}}
					[C]Hello world
					""".trimIndent()
				)
			}
			val info = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(
				com.stevenfrew.beatprompter.cache.CachedFile(
					badTagsFile, "bt1", badTagsFile.name, java.util.Date(), "h1", emptyList()
				)
			).parse()
			// SongInfoParser parses {artist} and {var} (ignores {c}) -> 2 errors
			assertEquals(2, info.errors.size, "Expected 2 info errors, got: ${info.errors}")

			val [_, songErrors] = TestUtils.parseSong(badTagsFile)
			// SongParser parses {artist}, {c}, {var} -> 3 distinct errors
			assertEquals(3, songErrors.distinct().size, "Expected 3 distinct errors, got: $songErrors")

			val badTitleFile = java.io.File(tempDir, "braces_in_title.txt").apply {
				writeText(
					"""
					{title: Song {Remix}}
					[C]Hello world
					""".trimIndent()
				)
			}
			kotlin.test.assertFailsWith<com.stevenfrew.beatprompter.cache.parse.InvalidBeatPrompterFileException> {
				com.stevenfrew.beatprompter.cache.parse.SongInfoParser(
					com.stevenfrew.beatprompter.cache.CachedFile(
						badTitleFile, "bt2", badTitleFile.name, java.util.Date(), "h2", emptyList()
					)
				).parse()
			}
		} finally {
			tempDir.deleteRecursively()
		}
	}
}
