package com.stevenfrew.beatprompter.cache

import com.stevenfrew.beatprompter.TestUtils
import com.stevenfrew.beatprompter.cache.parse.FragmentFileParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FragmentIncludeTest {
	init {
		TestUtils.init()
	}

	@Test
	fun testFragmentFileParsing() {
		val tempFile = java.io.File.createTempFile("test_fragment", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{fragment: chorus}
				[C]Line 1
				[G]Line 2
				""".trimIndent()
			)
		}
		val cachedFile = CachedFile(tempFile, "frag1", tempFile.name, java.util.Date(), "hash", emptyList())
		val fragmentFile = FragmentFileParser(cachedFile).parse()
		assertEquals("chorus", fragmentFile.fragmentName)
		assertEquals("[C]Line 1\n[G]Line 2", fragmentFile.getRawContent())
	}

	@Test
	fun testFragmentFileWithBomAndComments() {
		val tempFile = java.io.File.createTempFile("test_fragment_bom", ".txt").apply {
			deleteOnExit()
			writeText(
				"\uFEFF# Comment line\n{fragment: RepertoireAudio}\n{audio: test.wav}"
			)
		}
		val cachedFile = CachedFile(tempFile, "frag_bom", tempFile.name, java.util.Date(), "hash", emptyList())
		val fragmentFile = FragmentFileParser(cachedFile).parse()
		assertEquals("RepertoireAudio", fragmentFile.fragmentName)
		assertTrue(fragmentFile.getRawContent().contains("{audio: test.wav}"))
	}

	@Test
	fun testFragmentFileXmlPersistence() {
		val tempFile = java.io.File.createTempFile("test_frag_xml", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{fragment: RepertoireAudio}
				{audio: test.wav}
				""".trimIndent()
			)
		}
		val cachedFile = CachedFile(tempFile, "frag_xml_id", tempFile.name, java.util.Date(), "hash", emptyList())
		val fragmentFile = FragmentFileParser(cachedFile).parse()

		val docBuilder = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
		val doc = docBuilder.newDocument()
		val root = doc.createElement("beatprompterDatabase")
		doc.appendChild(root)

		val collection = CachedCloudCollection()
		collection.add(fragmentFile)
		collection.writeToXML(doc, root)

		val fragElements = root.getElementsByTagName("fragment")
		assertEquals(1, fragElements.length)

		val element = fragElements.item(0) as org.w3c.dom.Element
		val readFragFile = FragmentFileParser(cachedFile).parse(element)
		assertEquals("RepertoireAudio", readFragFile.fragmentName)
	}

	@Test
	fun testFragmentExpansion() {
		val fragFile = java.io.File.createTempFile("test_frag_chorus", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{fragment: chorus}
				[C]Chorus Line 1
				[G]Chorus Line 2
				""".trimIndent()
			)
		}
		val fragCachedFile = CachedFile(fragFile, "frag_chorus_id", fragFile.name, java.util.Date(), "hash", emptyList())
		val fragmentFile = FragmentFileParser(fragCachedFile).parse()

		val collection = CachedCloudCollection().apply {
			add(fragmentFile)
		}
		Cache.cachedCloudItems = collection

		val songTempFile = java.io.File.createTempFile("test_song_inc", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Include Test}
				Verse 1
				{  include :  chorus }
				Verse 2
				""".trimIndent()
			)
		}

		val songParseResult = TestUtils.parseSong(songTempFile)
		val song = songParseResult.first
		val errors = songParseResult.second

		assertTrue(errors.isEmpty())
		val songContent = song.songInfo.songContentProvider.getContent()
		assertTrue(songContent.contains("[C]Chorus Line 1"))
		assertTrue(songContent.contains("[G]Chorus Line 2"))
	}

	@Test
	fun testParameterizedFragments() {
		val fragFile = java.io.File.createTempFile("test_frag_param", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{fragment: param_chorus}
				[C]Welcome to [[%1]]
				[G]We love [[%2]] extra [[%3?]]
				""".trimIndent()
			)
		}
		val fragCachedFile = CachedFile(fragFile, "frag_param_id", fragFile.name, java.util.Date(), "hash", emptyList())
		val fragmentFile = FragmentFileParser(fragCachedFile).parse()

		val collection = CachedCloudCollection().apply {
			add(fragmentFile)
		}
		Cache.cachedCloudItems = collection

		val songTempFile = java.io.File.createTempFile("test_song_param_inc", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Param Include Test}
				Verse 1
				{include: param_chorus, New York, Music}
				Verse 2
				""".trimIndent()
			)
		}

		val songParseResult = TestUtils.parseSong(songTempFile)
		val song = songParseResult.first
		val errors = songParseResult.second

		assertTrue(errors.isEmpty())
		val songContent = song.songInfo.songContentProvider.getContent()
		assertTrue(songContent.contains("[C]Welcome to New York"))
		assertTrue(songContent.contains("[G]We love Music extra "))
	}

	@Test
	fun testUnsuppliedRequiredParameterError() {
		val fragFile = java.io.File.createTempFile("test_frag_req_param", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{fragment: req_param_chorus}
				[C]Welcome to [[%1]] and [[%2]]
				""".trimIndent()
			)
		}
		val fragCachedFile = CachedFile(fragFile, "frag_req_param_id", fragFile.name, java.util.Date(), "hash", emptyList())
		val fragmentFile = FragmentFileParser(fragCachedFile).parse()

		val collection = CachedCloudCollection().apply {
			add(fragmentFile)
		}
		Cache.cachedCloudItems = collection

		val songTempFile = java.io.File.createTempFile("test_song_req_param", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Req Param Test}
				Verse 1
				{include: req_param_chorus, New York}
				Verse 2
				""".trimIndent()
			)
		}

		val songParseResult = TestUtils.parseSong(songTempFile)
		val errors = songParseResult.second
		assertTrue(errors.isNotEmpty())
	}

	@Test
	fun testSourceLineAndFileTrackingInErrors() {
		val fragFile = java.io.File.createTempFile("test_frag_err", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{fragment: frag_err_test}
				{unknown_tag_in_frag}
				[C]Line 2 of frag
				""".trimIndent()
			)
		}
		val fragCachedFile = CachedFile(fragFile, "frag_err_id", fragFile.name, java.util.Date(), "hash", emptyList())
		val fragmentFile = FragmentFileParser(fragCachedFile).parse()

		val collection = CachedCloudCollection().apply {
			add(fragmentFile)
		}
		Cache.cachedCloudItems = collection

		val songTempFile = java.io.File.createTempFile("test_song_line_err", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Source Line Error Test}
				{include: frag_err_test}
				{unknown_tag_in_song}
				Verse 1
				""".trimIndent()
			)
		}

		val songParseResult = TestUtils.parseSong(songTempFile)
		val errors = songParseResult.second

		assertEquals(2, errors.size)
		val fragError = errors.first { it.sourceFile == "frag_err_test" }
		assertEquals(2, fragError.lineNumber)
		assertTrue(fragError.toString().startsWith("frag_err_test (2):"))

		val songError = errors.first { it.sourceFile == null }
		assertEquals(3, songError.lineNumber)
		assertTrue(songError.toString().startsWith("3:"))
	}

	@Test
	fun testCircularIncludeError() {
		val fragAFile = java.io.File.createTempFile("test_frag_a", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{fragment: fragA}
				{include: fragB}
				""".trimIndent()
			)
		}
		val fragBFile = java.io.File.createTempFile("test_frag_b", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{fragment: fragB}
				{include: fragA}
				""".trimIndent()
			)
		}

		val fragACached = FragmentFileParser(CachedFile(fragAFile, "fragA_id", fragAFile.name, java.util.Date(), "hash", emptyList())).parse()
		val fragBCached = FragmentFileParser(CachedFile(fragBFile, "fragB_id", fragBFile.name, java.util.Date(), "hash", emptyList())).parse()

		val collection = CachedCloudCollection().apply {
			add(fragACached)
			add(fragBCached)
		}
		Cache.cachedCloudItems = collection

		val songFile = java.io.File.createTempFile("test_song_cycle", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Cycle Test}
				{include: fragA}
				Verse 1
				""".trimIndent()
			)
		}

		val parseResult = TestUtils.parseSong(songFile)
		val errors = parseResult.second
		assertTrue(errors.isNotEmpty())
	}

	@Test
	fun testMissingFragmentError() {
		Cache.cachedCloudItems = CachedCloudCollection()

		val songFile = java.io.File.createTempFile("test_song_missing_frag", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Missing Frag Test}
				{include: non_existent_fragment}
				Verse 1
				""".trimIndent()
			)
		}

		val parseResult = TestUtils.parseSong(songFile)
		val errors = parseResult.second
		assertTrue(errors.isNotEmpty())
		val err = errors.first { it.message.contains("non_existent_fragment") }
		assertEquals(2, err.lineNumber)
		assertEquals(null, err.sourceFile)
		assertTrue(err.toString().startsWith("2:"))
	}

	@Test
	fun testFragmentTagInSongError() {
		val songFile = java.io.File.createTempFile("test_song_frag_tag", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Invalid Fragment Tag Test}
				{fragment: invalid_in_song}
				Verse 1
				""".trimIndent()
			)
		}

		val parseResult = TestUtils.parseSong(songFile)
		val errors = parseResult.second
		assertTrue(errors.isNotEmpty())
	}

	@Test
	fun testSongDependenciesIncludeFragmentFiles() {
		val globalFragFile = java.io.File.createTempFile("test_global_dep", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{fragment: Global}
				{var: g, 1}
				""".trimIndent()
			)
		}
		val fragAFile = java.io.File.createTempFile("test_frag_a_dep", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{fragment: FragA}
				{include: FragB}
				""".trimIndent()
			)
		}
		val fragBFile = java.io.File.createTempFile("test_frag_b_dep", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{fragment: FragB}
				[C]Line from FragB
				""".trimIndent()
			)
		}

		val globalCached = FragmentFileParser(CachedFile(globalFragFile, "global_dep_id", globalFragFile.name, java.util.Date(), "hash", emptyList())).parse()
		val fragACached = FragmentFileParser(CachedFile(fragAFile, "fragA_dep_id", fragAFile.name, java.util.Date(), "hash", emptyList())).parse()
		val fragBCached = FragmentFileParser(CachedFile(fragBFile, "fragB_dep_id", fragBFile.name, java.util.Date(), "hash", emptyList())).parse()

		val songFile = java.io.File.createTempFile("test_song_dep", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Song Dep Test}
				{include: FragA}
				Verse 1
				""".trimIndent()
			)
		}

		val songCachedFile = CachedFile(songFile, "song_dep_id", songFile.name, java.util.Date(), "hash", emptyList())
		val parsedSong = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(songCachedFile).parse()

		val collection = CachedCloudCollection().apply {
			add(globalCached)
			add(fragACached)
			add(fragBCached)
			add(parsedSong)
		}

		val refreshList = collection.getFilesToRefresh(parsedSong, includeDependencies = true)
		assertTrue(refreshList.contains(parsedSong))
		assertTrue(refreshList.contains(globalCached))
		assertTrue(refreshList.contains(fragACached))
		assertTrue(refreshList.contains(fragBCached))
	}

	@Test
	fun testInlineIncludeExpansion() {
		val fragFile = java.io.File.createTempFile("test_inline_frag", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{fragment: RepertoireAudio}
				{varstart: Guitaraoke?}
				{audio: [[symtitle]]_Guitaraoke[[%1?]].wav}
				{varend}
				{varstart: OpenMic?}
				{audio: [[symtitle]]_OpenMic[[%1?]].wav}
				{varend}
				{varstart: Unaccompanied?}
				{audio: none}
				{varend}
				""".trimIndent()
			)
		}
		val fragCachedFile = CachedFile(fragFile, "inline_frag_id", fragFile.name, java.util.Date(), "hash", emptyList())
		val fragmentFile = FragmentFileParser(fragCachedFile).parse()

		val collection = CachedCloudCollection().apply {
			add(fragmentFile)
		}
		Cache.cachedCloudItems = collection

		val songFile = java.io.File.createTempFile("test_inline_song", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Inline Include Test}
				{variations: Guitaraoke, OpenMic}
				{beatstart}{bpm:123.213}{bpl:2}{include: RepertoireAudio, Part1}
				,As they [F]ask her to focus on
				""".trimIndent()
			)
		}

		val [_, errorsInline] = TestUtils.parseSong(songFile, com.stevenfrew.beatprompter.song.ScrollingMode.Beat, variation = "OpenMic")
		assertTrue(errorsInline.any { it.message.contains("${com.stevenfrew.beatprompter.R.string.tag_must_be_on_own_line}") })

		val standaloneSongFile = java.io.File.createTempFile("test_standalone_song", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Standalone Include Test}
				{variations: Guitaraoke, OpenMic}
				{beatstart}{bpm:123.213}{bpl:2}
				{include: RepertoireAudio, Part1}
				,As they [F]ask her to focus on
				""".trimIndent()
			)
		}

		val [_, errorsOpenMic] = TestUtils.parseSong(standaloneSongFile, com.stevenfrew.beatprompter.song.ScrollingMode.Beat, variation = "OpenMic")
		assertTrue(errorsOpenMic.isEmpty())

		val [_, errorsGuitaraoke] = TestUtils.parseSong(standaloneSongFile, com.stevenfrew.beatprompter.song.ScrollingMode.Beat, variation = "Guitaraoke")
		assertTrue(errorsGuitaraoke.isEmpty())
	}

	@Test
	fun testOptionalFragmentInclude() {
		Cache.cachedCloudItems = CachedCloudCollection()

		val songFileOpt = java.io.File.createTempFile("test_song_opt_inc", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Optional Include Test}
				{include: non_existent_fragment?}
				Verse 1
				""".trimIndent()
			)
		}
		val parseResultOpt = TestUtils.parseSong(songFileOpt)
		assertTrue(parseResultOpt.second.isEmpty())

		val songFileReq = java.io.File.createTempFile("test_song_req_inc", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Required Include Test}
				{include: non_existent_fragment}
				Verse 1
				""".trimIndent()
			)
		}
		val parseResultReq = TestUtils.parseSong(songFileReq)
		assertTrue(parseResultReq.second.isNotEmpty())
	}

	@Test
	fun testGlobalFragmentAutoInclude() {
		val globalFragFile = java.io.File.createTempFile("test_global_frag", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{fragment: Global}
				{var: global_var, GlobalValue}
				""".trimIndent()
			)
		}
		val fragCachedFile = CachedFile(globalFragFile, "global_frag_id", globalFragFile.name, java.util.Date(), "hash", emptyList())
		val globalFragmentFile = FragmentFileParser(fragCachedFile).parse()

		val collection = CachedCloudCollection().apply {
			add(globalFragmentFile)
		}
		Cache.cachedCloudItems = collection

		val songFile = java.io.File.createTempFile("test_song_global_inc", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Global Test}
				Line 1: [[global_var]]
				""".trimIndent()
			)
		}

		val parseResult = TestUtils.parseSong(songFile)
		val song = parseResult.first
		val errors = parseResult.second
		if (errors.isNotEmpty())
			throw Exception("ERRORS: " + errors.map { "${it.sourceFile} (${it.lineNumber}): ${it.message}" })
		val textLines = song.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TextLine>()
		assertEquals("Line 1: GlobalValue", textLines[0].text)
	}

	@Test
	fun testGlobalFragmentLineNumberIntegrity() {
		val globalFragFile = java.io.File.createTempFile("test_global_frag_lines", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{fragment: Global}
				{var: global_var, GlobalValue}
				""".trimIndent()
			)
		}
		val fragCachedFile = CachedFile(globalFragFile, "global_frag_line_id", globalFragFile.name, java.util.Date(), "hash", emptyList())
		val globalFragmentFile = FragmentFileParser(fragCachedFile).parse()

		val collection = CachedCloudCollection().apply {
			add(globalFragmentFile)
		}
		Cache.cachedCloudItems = collection

		val songFile = java.io.File.createTempFile("test_song_global_err_line", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Global Error Line Test}
				{unknown_tag_in_main_song}
				Verse 1
				""".trimIndent()
			)
		}

		val parseResult = TestUtils.parseSong(songFile)
		val errors = parseResult.second
		assertTrue(errors.isNotEmpty())
		val err = errors.first { it.sourceFile == null }
		assertEquals(2, err.lineNumber)
		assertTrue(err.toString().startsWith("2:"))
	}

	@Test
	fun testCacheRebuildParsesFragmentFilesBeforeSongFiles() {
		val fragFile = java.io.File.createTempFile("test_rebuild_frag", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{fragment: RepertoireAudio}
				{audio: repertoire.wav}
				""".trimIndent()
			)
		}
		val songFile = java.io.File.createTempFile("test_rebuild_song", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Rebuild Test}
				{include: RepertoireAudio}
				Verse 1
				""".trimIndent()
			)
		}

		val fragCachedFile = CachedFile(fragFile, "rebuild_frag_id", fragFile.name, java.util.Date(), "hash", emptyList())
		val songCachedFile = CachedFile(songFile, "rebuild_song_id", songFile.name, java.util.Date(), "hash", emptyList())

		val fragFileObj = FragmentFileParser(fragCachedFile).parse()

		val docBuilder = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
		val doc = docBuilder.newDocument()
		val root = doc.createElement("beatprompterDatabase")
		doc.appendChild(root)

		val initialCollection = CachedCloudCollection().apply {
			add(fragFileObj)
			Cache.cachedCloudItems = this
			add(com.stevenfrew.beatprompter.cache.parse.SongInfoParser(songCachedFile).parse())
		}
		initialCollection.writeToXML(doc, root)

		val rebuildCollection = CachedCloudCollection()
		Cache.cachedCloudItems = rebuildCollection

		val fragElements = root.getElementsByTagName("fragment")
		assertEquals(1, fragElements.length)
		val fragElem = fragElements.item(0) as org.w3c.dom.Element
		rebuildCollection.add(FragmentFileParser(fragCachedFile).parse(fragElem))

		val songElements = root.getElementsByTagName("song")
		assertEquals(1, songElements.length)
		val songElem = songElements.item(0) as org.w3c.dom.Element
		val rebuiltSong = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(songCachedFile).parse(songElem)
		rebuildCollection.add(rebuiltSong)

		assertTrue(rebuiltSong.errors.isEmpty())
	}

	private fun createFragment(name: String, body: String): FragmentFile {
		val tempFile = java.io.File.createTempFile("test_frag_$name", ".txt").apply {
			deleteOnExit()
			writeText("{fragment: $name}\n$body")
		}
		val cachedFile =
			CachedFile(tempFile, "id_$name", tempFile.name, java.util.Date(), "hash", emptyList())
		return FragmentFileParser(cachedFile).parse()
	}

	@Test
	fun testPlaceholderInIncludeTagDefinedEarlierInSong() {
		val frag = createFragment("TargetAudio", "Hello [[%1]]")
		Cache.cachedCloudItems = CachedCloudCollection().apply { add(frag) }

		val songFile = java.io.File.createTempFile("test_placeholder_inc", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Placeholder Include Test}
				{var: AudioFragment, TargetAudio}
				{var: TargetName, World}
				{include: [[AudioFragment]], [[TargetName]]}
				""".trimIndent()
			)
		}

		val [song, errors] = TestUtils.parseSong(songFile)
		assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
		val textLines = song.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TextLine>()
		assertEquals(listOf("Hello World"), textLines.map { it.text })
	}

	@Test
	fun testPlaceholderInIncludeTagDefinedInEarlierInclude() {
		val globalFrag = createFragment("Global", "{var: GlobalAudioFrag, AudioFromGlobal}")
		val setupFrag = createFragment("Setup", "{var: SetupAudioFrag, AudioFromSetup}")
		val audioFromGlobal = createFragment("AudioFromGlobal", "Line from Global choice")
		val audioFromSetup = createFragment("AudioFromSetup", "Line from Setup choice")
		Cache.cachedCloudItems = CachedCloudCollection().apply {
			add(globalFrag)
			add(setupFrag)
			add(audioFromGlobal)
			add(audioFromSetup)
		}

		val songFile = java.io.File.createTempFile("test_placeholder_inc_earlier", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Earlier Include Var Test}
				{include: Setup}
				{include: [[GlobalAudioFrag]]}
				{include: [[SetupAudioFrag]]}
				""".trimIndent()
			)
		}

		val [song, errors] = TestUtils.parseSong(songFile)
		assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
		val textLines = song.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TextLine>()
		assertEquals(
			listOf("Line from Global choice", "Line from Setup choice"),
			textLines.map { it.text }
		)
	}

	@Test
	fun testPlaceholderInIncludeTagWithConditionalMidiDevice() {
		val globalFrag = createFragment(
			"Global",
			"""
			{var: AudioFragment, DefaultAudio}
			{with_midi_device: Helix}
			{var: AudioFragment, HelixAudio}
			{end_with_midi_device}
			""".trimIndent()
		)
		val defaultAudio = createFragment("DefaultAudio", "Using Default Audio")
		val helixAudio = createFragment("HelixAudio", "Using Helix Audio")
		Cache.cachedCloudItems = CachedCloudCollection().apply {
			add(globalFrag)
			add(defaultAudio)
			add(helixAudio)
		}

		val songFile = java.io.File.createTempFile("test_placeholder_midi_inc", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Conditional MIDI Include Test}
				{include: [[AudioFragment]]}
				""".trimIndent()
			)
		}

		val [songDisconnected, errDisconnected] = TestUtils.parseSong(
			songFile,
			connectedMidiDevices = emptySet()
		)
		assertTrue(errDisconnected.isEmpty(), "Unexpected errors: $errDisconnected")
		assertEquals(
			listOf("Using Default Audio"),
			songDisconnected.lines
				.filterIsInstance<com.stevenfrew.beatprompter.song.line.TextLine>()
				.map { it.text }
		)

		val [songConnected, errConnected] = TestUtils.parseSong(
			songFile,
			connectedMidiDevices = setOf("Helix")
		)
		assertTrue(errConnected.isEmpty(), "Unexpected errors: $errConnected")
		assertEquals(
			listOf("Using Helix Audio"),
			songConnected.lines
				.filterIsInstance<com.stevenfrew.beatprompter.song.line.TextLine>()
				.map { it.text }
		)
	}

	@Test
	fun testBuiltInSymtitlePlaceholderInIncludeTag() {
		val extrasFrag = createFragment("MySong_Extras", "Extra line for MySong")
		Cache.cachedCloudItems = CachedCloudCollection().apply { add(extrasFrag) }

		val songFile = java.io.File.createTempFile("test_symtitle_inc", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: My Song}
				{include: [[symtitle]]_Extras}
				""".trimIndent()
			)
		}

		val [song, errors] = TestUtils.parseSong(songFile)
		assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
		assertEquals(
			listOf("Extra line for MySong"),
			song.lines
				.filterIsInstance<com.stevenfrew.beatprompter.song.line.TextLine>()
				.map { it.text }
		)
	}

	@Test
	fun testOptionalPlaceholderAndUndefinedPlaceholderInIncludeTag() {
		Cache.cachedCloudItems = CachedCloudCollection()

		val optSongFile = java.io.File.createTempFile("test_opt_placeholder_inc", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Optional Placeholder Include Test}
				{include: [[AudioFragment?]]?}
				Verse 1
				""".trimIndent()
			)
		}
		val [_, optErrors] = TestUtils.parseSong(optSongFile)
		assertTrue(optErrors.isEmpty(), "Unexpected errors: $optErrors")

		val undefSongFile = java.io.File.createTempFile("test_undef_placeholder_inc", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Undefined Placeholder Include Test}
				{include: [[UndefinedAudioFragment]]}
				Verse 1
				""".trimIndent()
			)
		}
		val [_, undefErrors] = TestUtils.parseSong(undefSongFile)
		// Should report only the unresolved placeholder error, not a duplicate missing fragment error
		val uniqueUndefErrors = undefErrors.distinct()
		assertEquals(1, uniqueUndefErrors.size)
		assertEquals(2, uniqueUndefErrors[0].lineNumber)
	}

	@Test
	fun testCircularIncludeThroughPlaceholder() {
		val fragA = createFragment(
			"DynFragA",
			"""
			{var: NextFrag, DynFragB}
			{include: [[NextFrag]]}
			""".trimIndent()
		)
		val fragB = createFragment("DynFragB", "{include: DynFragA}")
		Cache.cachedCloudItems = CachedCloudCollection().apply {
			add(fragA)
			add(fragB)
		}

		val songFile = java.io.File.createTempFile("test_dyn_cycle", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Dynamic Cycle Test}
				{include: DynFragA}
				Verse 1
				""".trimIndent()
			)
		}

		val [_, errors] = TestUtils.parseSong(songFile)
		assertTrue(errors.isNotEmpty())
	}

	@Test
	fun testMultipleIncludesOfSameFragmentOnSameLineRejected() {
		val wordFrag = createFragment("WordFrag", "Hello")
		Cache.cachedCloudItems = CachedCloudCollection().apply { add(wordFrag) }

		val songFile = java.io.File.createTempFile("test_multi_same_line_inc", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Same Line Include Test}
				{include: WordFrag} {include: WordFrag}
				Verse 1
				""".trimIndent()
			)
		}

		val [_, errors] = TestUtils.parseSong(songFile)
		assertTrue(
			errors.any { it.message.contains("${com.stevenfrew.beatprompter.R.string.tag_must_be_on_own_line}") },
			"Expected standalone line error, got: $errors"
		)

		val multiLineSongFile = java.io.File.createTempFile("test_multi_line_inc", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Multi Line Include Test}
				{include: WordFrag}
				{include: WordFrag}
				""".trimIndent()
			)
		}

		val [song, multiErrors] = TestUtils.parseSong(multiLineSongFile)
		assertTrue(multiErrors.isEmpty(), "Unexpected errors: $multiErrors")
		assertEquals(
			listOf("Hello", "Hello"),
			song.lines
				.filterIsInstance<com.stevenfrew.beatprompter.song.line.TextLine>()
				.map { it.text }
		)
	}

	@Test
	fun testSongDependenciesIncludePlaceholderReferencedFragments() {
		val globalFrag = createFragment(
			"Global",
			"""
			{var: AudioFragment, DefaultAudio}
			{with_midi_device: Helix}
			{var: AudioFragment, HelixAudio}
			{end_with_midi_device}
			""".trimIndent()
		)
		val defaultAudio = createFragment("DefaultAudio", "Default")
		val helixAudio = createFragment("HelixAudio", "Helix")

		val collection = CachedCloudCollection().apply {
			add(globalFrag)
			add(defaultAudio)
			add(helixAudio)
		}
		Cache.cachedCloudItems = collection

		val songFile = java.io.File.createTempFile("test_song_dyn_dep", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Dynamic Dep Test}
				{include: [[AudioFragment]]}
				Verse 1
				""".trimIndent()
			)
		}
		val songCachedFile =
			CachedFile(songFile, "song_dyn_dep_id", songFile.name, java.util.Date(), "hash", emptyList())
		val parsedSong = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(songCachedFile).parse()
		collection.add(parsedSong)

		val refreshList = collection.getFilesToRefresh(parsedSong, includeDependencies = true)
		assertTrue(refreshList.contains(parsedSong))
		assertTrue(refreshList.contains(globalFrag))
		assertTrue(refreshList.contains(defaultAudio))
		assertTrue(refreshList.contains(helixAudio))
	}

	@Test
	fun testGlobalFragmentNotIncludedInMidiAliasesOrSetLists() {
		val previousCollection = Cache.cachedCloudItems
		try {
			val globalFrag = createFragment(
				"Global",
				"""
				{var:DrumMachine,BOSS BOSS_RC-10R}
				{with_midi_device:[[DrumMachine]]}
				{mute}
				{end_with_midi_device}
				""".trimIndent()
			)
			Cache.cachedCloudItems = CachedCloudCollection().apply {
				add(globalFrag)
			}

			val midiAliasFile = java.io.File.createTempFile("test_midi_aliases_no_global", ".txt").apply {
				deleteOnExit()
				writeText(
					"""
					{midi_aliases: TestDevice}
					{midi_alias: StartBeat}
					{midi_send: 0xB_, 1, 127, #1}
					""".trimIndent()
				)
			}
			val midiAliasCached = CachedFile(
				midiAliasFile, "midi_no_global", midiAliasFile.name, java.util.Date(), "hash1", emptyList()
			)
			val parsedMidiAlias =
				com.stevenfrew.beatprompter.cache.parse.MidiAliasFileParser(midiAliasCached).parse()
			assertEquals("TestDevice", parsedMidiAlias.aliasSet.name)
			assertTrue(parsedMidiAlias.errors.isEmpty(), "Unexpected MIDI alias errors: ${parsedMidiAlias.errors}")

			val setListFile = java.io.File.createTempFile("test_setlist_no_global", ".txt").apply {
				deleteOnExit()
				writeText(
					"""
					{set: My Gig Set}
					Song One - Artist One
					Song Two - Artist Two
					""".trimIndent()
				)
			}
			val setListCached = CachedFile(
				setListFile, "set_no_global", setListFile.name, java.util.Date(), "hash2", emptyList()
			)
			val parsedSetList =
				com.stevenfrew.beatprompter.cache.parse.SetListFileParser(setListCached).parse()
			assertEquals("My Gig Set", parsedSetList.setTitle)
			assertEquals(2, parsedSetList.setListEntries.size)
			assertTrue(parsedSetList.errors.isEmpty(), "Unexpected set list errors: ${parsedSetList.errors}")
		} finally {
			Cache.cachedCloudItems = previousCollection
		}
	}

	@Test
	fun testReparseSongFilesClearsErrorsAfterFragmentUpdate() {
		val previousCollection = Cache.cachedCloudItems
		try {
			val globalFrag = createFragment("Global", "{var:GuitaraokeMinimal,GuitaraokeMinimal}")
			val brokenRepertoire = createFragment(
				"Repertoire",
				"""
				{varstart:[[Minimal]]?}
				{audio:[[symtitle]]_[[Minimal]].wav}
				{varend}
				""".trimIndent()
			)
			val collection = CachedCloudCollection().apply {
				add(globalFrag)
				add(brokenRepertoire)
			}
			Cache.cachedCloudItems = collection

			val songFile = java.io.File.createTempFile("test_song_reparse", ".txt").apply {
				deleteOnExit()
				writeText(
					"""
					{title: Reparse Test}
					{variations:[[GuitaraokeMinimal]]}
					{include:Repertoire}
					Verse 1
					""".trimIndent()
				)
			}
			val songCachedFile =
				CachedFile(songFile, "song_reparse_id", songFile.name, java.util.Date(), "hash", emptyList())
			val initialSong = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(songCachedFile).parse()
			collection.add(initialSong)

			assertTrue(initialSong.errors.isNotEmpty(), "Expected placeholder error before fragment fix")

			val fixedRepertoire = FragmentFile(
				CachedFile(
					java.io.File.createTempFile("test_frag_fixed", ".txt").apply {
						deleteOnExit()
						writeText(
							"""
							{fragment: Repertoire}
							{varstart:[[GuitaraokeMinimal]]?}
							{audio:[[symtitle]]_[[GuitaraokeMinimal]].wav}
							{varend}
							""".trimIndent()
						)
					},
					brokenRepertoire.id,
					brokenRepertoire.name,
					java.util.Date(),
					"hash_fixed",
					emptyList()
				),
				"Repertoire",
				emptyList()
			)
			collection.add(fixedRepertoire)
			collection.reparseSongFiles()

			val updatedSong = collection["song_reparse_id"] as SongFile
			assertTrue(updatedSong.errors.isEmpty(), "Expected errors to clear after reparse: ${updatedSong.errors}")
			assertEquals(
				listOf("reparsetest_guitaraokeminimal.wav"),
				updatedSong.getAudioFiles("GuitaraokeMinimal")
			)
		} finally {
			Cache.cachedCloudItems = previousCollection
		}
	}

	@Test
	fun testGetFilesToRefreshOrdersFragmentsBeforeSong() {
		val previousCollection = Cache.cachedCloudItems
		try {
			val globalFrag = createFragment("Global", "{var:MyVar,Value}")
			val extraFrag = createFragment("ExtraFrag", "{bpm:120}")
			val collection = CachedCloudCollection().apply {
				add(globalFrag)
				add(extraFrag)
			}
			Cache.cachedCloudItems = collection

			val songFile = java.io.File.createTempFile("test_song_order", ".txt").apply {
				deleteOnExit()
				writeText(
					"""
					{title: Order Test}
					{include: ExtraFrag}
					Verse 1
					""".trimIndent()
				)
			}
			val songCachedFile =
				CachedFile(songFile, "song_order_id", songFile.name, java.util.Date(), "hash", emptyList())
			val parsedSong = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(songCachedFile).parse()
			collection.add(parsedSong)

			val refreshList = collection.getFilesToRefresh(parsedSong, includeDependencies = true)
			val songIndex = refreshList.indexOf(parsedSong)
			assertTrue(refreshList.indexOf(globalFrag) in 0 until songIndex)
			assertTrue(refreshList.indexOf(extraFrag) in 0 until songIndex)
		} finally {
			Cache.cachedCloudItems = previousCollection
		}
	}

	@Test
	fun testFragmentErrorSourceFileAttribution() {
		val previousCollection = Cache.cachedCloudItems
		try {
			val badFrag = createFragment(
				"BadFrag",
				"""
				{varxstart:NonExistentVar}
				{title:Duplicate}
				{varxend}
				""".trimIndent()
			)
			Cache.cachedCloudItems = CachedCloudCollection().apply {
				add(badFrag)
			}

			val songFile = java.io.File.createTempFile("test_frag_error_attr", ".txt").apply {
				deleteOnExit()
				writeText(
					"""
					{title: Frag Error Attribution Test}
					{variations:Default}
					{include: BadFrag}
					Verse 1
					""".trimIndent()
				)
			}
			val songCachedFile =
				CachedFile(songFile, "song_frag_err_id", songFile.name, java.util.Date(), "hash", emptyList())
			val parsedSong = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(songCachedFile).parse()

			assertTrue(parsedSong.errors.size >= 2, "Expected errors from BadFrag, got: ${parsedSong.errors}")
			assertTrue(
				parsedSong.errors.all { it.sourceFile == "BadFrag" },
				"Expected all errors to have sourceFile='BadFrag', got: ${parsedSong.errors.map { "${it.sourceFile}: ${it.message}" }}"
			)
		} finally {
			Cache.cachedCloudItems = previousCollection
		}
	}
}
