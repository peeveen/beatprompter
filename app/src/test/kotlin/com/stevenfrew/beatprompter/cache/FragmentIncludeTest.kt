package com.stevenfrew.beatprompter.cache

import com.stevenfrew.beatprompter.TestUtils
import com.stevenfrew.beatprompter.cache.parse.FragmentFileParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FragmentIncludeTest {
	init {
		TestUtils.toString()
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

		val parseResultOpenMic = TestUtils.parseSong(songFile, com.stevenfrew.beatprompter.song.ScrollingMode.Beat, variation = "OpenMic")
		val songOpenMic = parseResultOpenMic.first
		val errorsOpenMic = parseResultOpenMic.second
		assertTrue(errorsOpenMic.isEmpty())

		val parseResultGuitaraoke = TestUtils.parseSong(songFile, com.stevenfrew.beatprompter.song.ScrollingMode.Beat, variation = "Guitaraoke")
		val songGuitaraoke = parseResultGuitaraoke.first
		val errorsGuitaraoke = parseResultGuitaraoke.second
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
		if (errors.isNotEmpty()) {
			throw Exception("ERRORS: " + errors.map { "${it.sourceFile} (${it.lineNumber}): ${it.message}" })
		}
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
}
