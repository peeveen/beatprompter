package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.cache.CachedCloudCollection
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.SongFile
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import com.stevenfrew.beatprompter.mock.MockPreferences
import com.stevenfrew.beatprompter.song.line.TextLine
import java.io.File
import java.util.Date
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TestUserSections {
	init {
		TestUtils.init()
	}

	private fun withUserName(userName: String, block: () -> Unit) {
		val previous = BeatPrompter.preferences
		try {
			BeatPrompter.preferences = MockPreferences(userName = userName)
			block()
		} finally {
			BeatPrompter.preferences = previous
		}
	}

	private fun tempSongFile(name: String, content: String): File =
		File.createTempFile(name, ".txt").apply {
			deleteOnExit()
			writeText(content.trimIndent())
		}

	@Test
	fun testUserInclusionAndExclusionSections() {
		val file = tempSongFile(
			"test_user_sections",
			"""
			{title: User Sections Song}
			{variations: Band, Solo}
			{userstart: Steve, Alice}
			{key: G}
			{capo: 2}
			{userend}
			{userstart: Dave}
			{key: D}
			{capo: 0}
			{userend}
			{userxstart: Steve}
			[D]Not for Steve
			{userxend}
			{userstart: Steve}
			[G]Only for Steve
			{userend}
			[C]Shared line
			"""
		)
		val cachedFile = CachedFile(file, "u1", file.name, Date(), "h1", emptyList())

		// Matching user (case-insensitive)
		withUserName("steve") {
			val info = SongInfoParser(cachedFile).parse()
			assertTrue(info.errors.isEmpty(), "Unexpected errors: ${info.errors}")
			assertEquals("G", info.getKey("Band"))
			assertEquals(2, info.getCapo("Band"))
			assertEquals("G", info.getFirstChord("Band"))
			assertEquals(8, info.getBars("Band"))

			val [song, errors] = TestUtils.parseSong(file, variation = "Band")
			assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
			val lineTexts = song.lines.filterIsInstance<TextLine>().map { it.text }
			assertEquals(listOf("Only for Steve", "Shared line"), lineTexts)
		}

		// Different user in comma-separated list
		withUserName("Dave") {
			val info = SongInfoParser(cachedFile).parse()
			assertTrue(info.errors.isEmpty(), "Unexpected errors: ${info.errors}")
			assertEquals("D", info.getKey("Band"))
			assertEquals(0, info.getCapo("Band"))
			assertEquals("D", info.getFirstChord("Band"))

			val [song, errors] = TestUtils.parseSong(file, variation = "Band")
			assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
			val lineTexts = song.lines.filterIsInstance<TextLine>().map { it.text }
			assertEquals(listOf("Not for Steve", "Shared line"), lineTexts)
		}

		// Blank userName: {userstart} excluded, {userxstart} included
		withUserName("") {
			val info = SongInfoParser(cachedFile).parse()
			assertTrue(info.errors.isEmpty(), "Unexpected errors: ${info.errors}")
			assertNull(info.getKey("Band"))
			assertEquals(0, info.getCapo("Band"))
			assertEquals("D", info.getFirstChord("Band"))

			val [song, errors] = TestUtils.parseSong(file, variation = "Band")
			assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
			val lineTexts = song.lines.filterIsInstance<TextLine>().map { it.text }
			assertEquals(listOf("Not for Steve", "Shared line"), lineTexts)
		}
	}

	@Test
	fun testNestedVariationAndUserSections() {
		val file = tempSongFile(
			"test_nested_var_user",
			"""
			{title: Nested Var And User}
			{variations: Band, Solo}
			{varstart: Band}
			{userstart: Steve}
			{transpose: +2}
			{userend}
			{userstart: Dave}
			{transpose: -2}
			{userend}
			{varend}
			{key: G}
			[G]Hello
			"""
		)
		val cachedFile = CachedFile(file, "u2", file.name, Date(), "h2", emptyList())

		withUserName("Steve") {
			val info = SongInfoParser(cachedFile).parse()
			assertTrue(info.errors.isEmpty(), "Unexpected errors: ${info.errors}")
			assertEquals("A", info.getKeySignature("Band"))
			assertEquals("G", info.getKeySignature("Solo"))
		}

		withUserName("Dave") {
			val info = SongInfoParser(cachedFile).parse()
			assertTrue(info.errors.isEmpty(), "Unexpected errors: ${info.errors}")
			assertEquals("F", info.getKeySignature("Band"))
			assertEquals("G", info.getKeySignature("Solo"))
		}
	}

	@Test
	fun testUserPlaceholder() {
		val requiredFile = tempSongFile(
			"test_user_placeholder",
			"""
			{title: User Placeholder Song}
			Hello [[user]]
			"""
		)
		val optionalFile = tempSongFile(
			"test_user_optional_placeholder",
			"""
			{title: Optional User Placeholder}
			{audio:track[[user?]].wav}
			Hello [[user?]]
			"""
		)

		withUserName("Steve") {
			val [song, errors] = TestUtils.parseSong(requiredFile)
			assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
			val lineTexts = song.lines.filterIsInstance<TextLine>().map { it.text }
			assertEquals(listOf("Hello Steve"), lineTexts)

			val optInfo = SongInfoParser(CachedFile(optionalFile, "u3", optionalFile.name, Date(), "h3", emptyList())).parse()
			assertTrue(optInfo.errors.isEmpty(), "Unexpected errors: ${optInfo.errors}")
			assertEquals(listOf("tracksteve.wav"), optInfo.getAudioFiles(optInfo.defaultVariation))
		}

		withUserName("") {
			val [_, reqErrors] = TestUtils.parseSong(requiredFile)
			assertTrue(
				reqErrors.any { it.message.contains("${R.string.placeholder_not_yet_available}") },
				"Expected placeholder error when userName is blank, got: $reqErrors"
			)

			val optInfo = SongInfoParser(CachedFile(optionalFile, "u4", optionalFile.name, Date(), "h4", emptyList())).parse()
			assertTrue(optInfo.errors.isEmpty(), "Unexpected errors: ${optInfo.errors}")
			assertEquals(listOf("track.wav"), optInfo.getAudioFiles(optInfo.defaultVariation))
		}
	}

	@Test
	fun testUnconditionalTagsRejectedInUserSections() {
		val file = tempSongFile(
			"test_unconditional_user",
			"""
			{title: Base Title}
			{userstart: Dave}
			{artist: Illegal Artist}
			{userend}
			{userxstart: Steve}
			{year: 2020}
			{userxend}
			[G]Verse
			"""
		)

		withUserName("Steve") {
			val [_, errors] = TestUtils.parseSong(file)
			val conditionalErrors = errors.filter {
				it.message.contains("${R.string.tag_not_allowed_in_conditional_section}")
			}
			assertEquals(2, conditionalErrors.size, "Expected 2 conditional errors, got: $errors")
		}
	}

	@Test
	fun testXmlCacheInvalidatesAndReparsesWhenUserChanges() {
		val file = tempSongFile(
			"test_user_cache",
			"""
			{title: User Cache Test}
			{userstart: Steve}
			{capo: 3}
			{userend}
			{userstart: Dave}
			{capo: 1}
			{userend}
			[G]Verse
			"""
		)
		val cachedFile = CachedFile(file, "u5", file.name, Date(), "h5", emptyList())

		val docBuilder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
		val doc = docBuilder.newDocument()
		val elem = doc.createElement("song")

		val collection = CachedCloudCollection()
		withUserName("Steve") {
			val steveInfo = SongInfoParser(cachedFile).parse()
			assertEquals(3, steveInfo.capo)
			assertEquals("Steve", steveInfo.parsedForUser)
			steveInfo.writeToXML(doc, elem)
			collection.add(steveInfo)

			// Same user (case-insensitive) loads from XML
			val loadedSameUser = SongFile.readSongInfoFromAttributes(elem, cachedFile)
			assertNotNull(loadedSameUser)
			assertEquals(3, loadedSameUser.capo)
		}

		// Different user invalidates XML cache and reparseSongFiles updates collection
		withUserName("Dave") {
			assertNull(SongFile.readSongInfoFromAttributes(elem, cachedFile))
			collection.reparseSongFiles()
			val daveInfo = collection["u5"] as SongFile
			assertEquals(1, daveInfo.capo)
			assertEquals("Dave", daveInfo.parsedForUser)
		}
	}
}
