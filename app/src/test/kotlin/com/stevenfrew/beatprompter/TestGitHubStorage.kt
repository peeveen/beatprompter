package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.cache.CacheComparisonResult
import com.stevenfrew.beatprompter.cache.CachedCloudCollection
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.storage.FileInfo
import com.stevenfrew.beatprompter.storage.FolderInfo
import com.stevenfrew.beatprompter.storage.github.DeviceTokenPollResult
import com.stevenfrew.beatprompter.storage.github.GitHubApiClient
import com.stevenfrew.beatprompter.storage.github.GitHubApiException
import com.stevenfrew.beatprompter.storage.github.GitHubHttpResponse
import com.stevenfrew.beatprompter.storage.github.GitHubHttpTransport
import com.stevenfrew.beatprompter.storage.github.GitHubNotFoundException
import com.stevenfrew.beatprompter.storage.github.GitHubPath
import com.stevenfrew.beatprompter.storage.github.GitHubStorage
import com.stevenfrew.beatprompter.storage.github.GitHubTreeEntry
import com.stevenfrew.beatprompter.storage.github.GitHubUnauthorizedException
import com.stevenfrew.beatprompter.storage.github.RawDownloadResult
import java.io.File
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TestGitHubStorage {
	init {
		TestUtils.init()
	}

	private class FakeTransport(
		private val handler: (method: String, url: String, headers: Map<String, String>, body: String?) -> GitHubHttpResponse
	) : GitHubHttpTransport {
		val calls = mutableListOf<Triple<String, String, Map<String, String>>>()

		override fun execute(
			method: String,
			url: String,
			headers: Map<String, String>,
			body: String?
		): GitHubHttpResponse {
			calls.add(Triple(method, url, headers))
			return handler(method, url, headers, body)
		}
	}

	@Test
	fun testParseGitHubPath() {
		assertNull(GitHubApiClient.parseGitHubPath(""))
		assertNull(GitHubApiClient.parseGitHubPath("/"))
		assertNull(GitHubApiClient.parseGitHubPath("onlyowner"))
		assertEquals(GitHubPath("alice", "songs", ""), GitHubApiClient.parseGitHubPath("alice/songs"))
		assertEquals(GitHubPath("alice", "songs", ""), GitHubApiClient.parseGitHubPath("/alice/songs/"))
		assertEquals(
			GitHubPath("alice", "songs", "set 1/rock"),
			GitHubApiClient.parseGitHubPath("alice/songs/set 1/rock")
		)
	}

	@Test
	fun testEncodeGitHubPath() {
		assertEquals("My%20Songs/Don%27t%20Stop%20%231.txt", GitHubApiClient.encodeGitHubPath("My Songs/Don't Stop #1.txt"))
		assertEquals("a/b/c.txt", GitHubApiClient.encodeGitHubPath("/a//b/c.txt/"))
		assertEquals("Caf%C3%A9.txt", GitHubApiClient.encodeGitHubPath("Café.txt"))
	}

	@Test
	fun testParseNextLink() {
		assertNull(GitHubApiClient.parseNextLink(null))
		assertNull(GitHubApiClient.parseNextLink("""<https://api.github.com/user/repos?page=1>; rel="prev""""))
		assertEquals(
			"https://api.github.com/user/repos?affiliation=owner&per_page=100&page=2",
			GitHubApiClient.parseNextLink(
				"""<https://api.github.com/user/repos?affiliation=owner&per_page=100&page=2>; rel="next", <https://api.github.com/user/repos?affiliation=owner&per_page=100&page=4>; rel="last""""
			)
		)
	}

	@Test
	fun testComputeGitBlobSha() {
		val emptyFile = File.createTempFile("git_blob_empty", ".txt").apply { deleteOnExit() }
		assertEquals("e69de29bb2d1d6434b8b29ae775ad8c2e48c5391", GitHubApiClient.computeGitBlobSha(emptyFile))

		val helloFile = File.createTempFile("git_blob_hello", ".txt").apply {
			deleteOnExit()
			writeBytes("hello world\n".toByteArray(Charsets.UTF_8))
		}
		assertEquals("3b18e512dba79e4c8300dd08aeb37f8e728b8dad", GitHubApiClient.computeGitBlobSha(helloFile))
	}

	@Test
	fun testBuildEditUrl() {
		assertEquals(
			"https://github.com/alice/my-songs/edit/main/Rock/My%20Song.txt",
			GitHubApiClient.buildEditUrl("alice/my-songs/Rock/My Song.txt", "main")
		)
		assertEquals(
			"https://github.com/alice/my-songs/edit/HEAD/Song.txt",
			GitHubApiClient.buildEditUrl("alice/my-songs/Song.txt", "")
		)
		assertNull(GitHubApiClient.buildEditUrl("alice/my-songs", "main"))
		assertNull(GitHubApiClient.buildEditUrl("", "main"))
	}

	@Test
	fun testDeviceFlowRequestAndPolling() {
		var pollCount = 0
		val transport = FakeTransport { _, url, _, _ ->
			when {
				url.endsWith("/login/device/code") -> GitHubHttpResponse(
					200,
					"""{"device_code":"dev123","user_code":"ABCD-1234","verification_uri":"https://github.com/login/device","expires_in":900,"interval":5}""".toByteArray()
				)
				url.endsWith("/login/oauth/access_token") -> {
					val json = when (pollCount++) {
						0 -> """{"error":"authorization_pending"}"""
						1 -> """{"error":"slow_down","interval":10}"""
						2 -> """{"access_token":"gho_secret_token","token_type":"bearer","scope":"repo"}"""
						3 -> """{"error":"expired_token"}"""
						else -> """{"error":"access_denied"}"""
					}
					GitHubHttpResponse(200, json.toByteArray())
				}
				else -> error("Unexpected URL: $url")
			}
		}

		val client = GitHubApiClient(transport)
		val code = client.requestDeviceCode("client123", "repo")
		assertEquals("dev123", code.deviceCode)
		assertEquals("ABCD-1234", code.userCode)
		assertEquals("https://github.com/login/device", code.verificationUri)
		assertEquals(5, code.interval)

		assertIs<DeviceTokenPollResult.Pending>(client.pollDeviceAccessToken("client123", "dev123"))
		val slowDown = assertIs<DeviceTokenPollResult.SlowDown>(client.pollDeviceAccessToken("client123", "dev123"))
		assertEquals(10, slowDown.newIntervalSeconds)
		val authorized = assertIs<DeviceTokenPollResult.Authorized>(client.pollDeviceAccessToken("client123", "dev123"))
		assertEquals("gho_secret_token", authorized.accessToken)
		assertIs<DeviceTokenPollResult.Expired>(client.pollDeviceAccessToken("client123", "dev123"))
		assertIs<DeviceTokenPollResult.AccessDenied>(client.pollDeviceAccessToken("client123", "dev123"))
	}

	@Test
	fun testDeviceFlowDisabledThrowsError() {
		val transport = FakeTransport { _, _, _, _ ->
			GitHubHttpResponse(
				200,
				"""{"error":"device_flow_disabled","error_description":"Device flow is not enabled for this app."}""".toByteArray()
			)
		}
		val ex = assertFailsWith<GitHubApiException> {
			GitHubApiClient(transport).requestDeviceCode("client123", "repo")
		}
		assertTrue(ex.message!!.contains("Device flow is not enabled"))
	}

	@Test
	fun testListOwnedReposPaginationAndAuthHeader() {
		val transport = FakeTransport { _, url, headers, _ ->
			assertEquals("Bearer tok_abc", headers["Authorization"])
			if (url.contains("page=2"))
				GitHubHttpResponse(
					200,
					"""[{"name":"private-charts","full_name":"alice/private-charts","default_branch":"master","private":true}]""".toByteArray()
				)
			else {
				assertTrue(url.contains("affiliation=owner"))
				GitHubHttpResponse(
					200,
					"""[{"name":"band-songs","full_name":"alice/band-songs","default_branch":"main","private":false}]""".toByteArray(),
					mapOf("Link" to """<https://api.github.com/user/repos?affiliation=owner&per_page=100&page=2>; rel="next"""")
				)
			}
		}

		val repos = GitHubApiClient(transport).listOwnedRepos("tok_abc")
		assertEquals(2, repos.size)
		assertEquals("alice/band-songs", repos[0].fullName)
		assertEquals("main", repos[0].defaultBranch)
		assertFalse(repos[0].isPrivate)
		assertEquals("alice/private-charts", repos[1].fullName)
		assertEquals("master", repos[1].defaultBranch)
		assertTrue(repos[1].isPrivate)
	}

	@Test
	fun testListContentsAndErrorHandling() {
		val transport = FakeTransport { _, url, _, _ ->
			when {
				url.endsWith("/repos/alice/empty/contents") -> GitHubHttpResponse(404, """{"message":"This repository is empty."}""".toByteArray())
				url.endsWith("/repos/alice/songs/contents/missing") -> GitHubHttpResponse(404, """{"message":"Not Found"}""".toByteArray())
				url.endsWith("/repos/alice/unauth/contents") -> GitHubHttpResponse(401, """{"message":"Bad credentials"}""".toByteArray())
				else -> GitHubHttpResponse(
					200,
					"""[{"name":"Rock","path":"Rock","sha":"dirsha","type":"dir"},{"name":"Song.txt","path":"Song.txt","sha":"filesha","type":"file"}]""".toByteArray()
				)
			}
		}

		val client = GitHubApiClient(transport)
		assertTrue(client.listContents("tok", "alice", "empty", "").isEmpty())
		assertFailsWith<GitHubNotFoundException> {
			client.listContents("tok", "alice", "songs", "missing")
		}
		assertFailsWith<GitHubUnauthorizedException> {
			client.listContents("tok", "alice", "unauth", "")
		}
		val items = client.listContents("tok", "alice", "songs", "")
		assertEquals(2, items.size)
		assertEquals("dir", items[0].type)
		assertEquals("filesha", items[1].sha)
	}

	@Test
	fun testDownloadRawFileAndConditionalNotModified() {
		val content = "{title:Test Song}\nHello\n".toByteArray(Charsets.UTF_8)
		val tempFile = File.createTempFile("gh_download_test", ".txt").apply { deleteOnExit() }
		var lastIfNoneMatch: String? = null
		val transport = FakeTransport { _, url, headers, _ ->
			assertEquals("application/vnd.github.raw", headers["Accept"])
			lastIfNoneMatch = headers["If-None-Match"]
			when {
				url.endsWith("/missing.txt") -> GitHubHttpResponse(404, """{"message":"Not Found"}""".toByteArray())
				headers["If-None-Match"] != null -> GitHubHttpResponse(304, ByteArray(0))
				else -> GitHubHttpResponse(200, content)
			}
		}

		val client = GitHubApiClient(transport)
		val downloaded = assertIs<RawDownloadResult.Downloaded>(
			client.downloadRawFile("tok", "alice", "songs", "My Song.txt", tempFile, null)
		)
		assertEquals(content.toString(Charsets.UTF_8), tempFile.readText())
		assertEquals(GitHubApiClient.computeGitBlobSha(tempFile), downloaded.blobSha)

		val notModified = client.downloadRawFile("tok", "alice", "songs", "My Song.txt", tempFile, downloaded.blobSha)
		assertIs<RawDownloadResult.NotModified>(notModified)
		assertEquals("\"${downloaded.blobSha}\"", lastIfNoneMatch)

		assertFailsWith<GitHubNotFoundException> {
			client.downloadRawFile("tok", "alice", "songs", "missing.txt", tempFile, null)
		}
	}

	@Test
	fun testExtractTreeItemsFromRepoRootAndSubfolder() {
		val tree = listOf(
			GitHubTreeEntry("README.md", "blob", "sha_readme"),
			GitHubTreeEntry("Intro.txt", "blob", "sha_intro"),
			GitHubTreeEntry("Rock", "tree", "sha_rock_dir"),
			GitHubTreeEntry("Rock/Classics", "tree", "sha_classics_dir"),
			GitHubTreeEntry("Rock/Anthem.txt", "blob", "sha_anthem"),
			GitHubTreeEntry("Rock/Classics/Track.mp3", "blob", "sha_track"),
			GitHubTreeEntry("Jazz", "tree", "sha_jazz_dir"),
			GitHubTreeEntry("Jazz/Blue.txt", "blob", "sha_blue")
		)

		val repoRoot = FolderInfo("alice/songs")
		val rootItems = GitHubStorage.extractTreeItems(repoRoot, GitHubPath("alice", "songs", ""), tree)
		val rootFolders = rootItems.filterIsInstance<FolderInfo>()
		val rootFiles = rootItems.filterIsInstance<FileInfo>()
		assertEquals(listOf("Rock", "Jazz", "Classics"), rootFolders.map { it.name })
		assertEquals(listOf("Intro.txt", "Anthem.txt", "Track.mp3", "Blue.txt"), rootFiles.map { it.name })
		assertEquals(listOf(""), rootFiles.first { it.name == "Intro.txt" }.subfolderIds)
		assertEquals(listOf("alice/songs/Rock"), rootFiles.first { it.name == "Anthem.txt" }.subfolderIds)
		assertEquals(listOf("alice/songs/Rock/Classics"), rootFiles.first { it.name == "Track.mp3" }.subfolderIds)

		val rockRoot = FolderInfo("alice/songs/Rock")
		val subItems = GitHubStorage.extractTreeItems(rockRoot, GitHubPath("alice", "songs", "Rock"), tree)
		val subFolders = subItems.filterIsInstance<FolderInfo>()
		val subFiles = subItems.filterIsInstance<FileInfo>()
		assertEquals(listOf("Classics"), subFolders.map { it.name })
		assertEquals(listOf("Anthem.txt", "Track.mp3"), subFiles.map { it.name })
		assertEquals(listOf(""), subFiles.first { it.name == "Anthem.txt" }.subfolderIds)
		assertEquals(listOf("alice/songs/Rock/Classics"), subFiles.first { it.name == "Track.mp3" }.subfolderIds)
	}

	@Test
	fun testMakeCacheFilenameHandlesLongPaths() {
		assertEquals("alice_songs_My Song.txt", GitHubStorage.makeCacheFilename("alice/songs/My Song.txt"))
		val longId = "alice/songs/" + "very_long_folder_name/".repeat(15) + "Song.txt"
		val safe = GitHubStorage.makeCacheFilename(longId)
		assertTrue(safe.length <= 200)
		assertTrue(safe.endsWith("Song.txt"))
	}

	@Test
	fun testCompareWithCacheVersionUsingContentHash() {
		val dummyFile = File.createTempFile("cache_cmp_test", ".txt").apply { deleteOnExit() }
		val collection = CachedCloudCollection().apply {
			add(CachedFile(dummyFile, "alice/songs/Song.txt", "Song.txt", Date(0), "sha_v1", listOf("")))
			add(CachedFile(dummyFile, "local/Song.txt", "Song.txt", Date(1000L), "", listOf("")))
		}

		assertEquals(
			CacheComparisonResult.Same,
			collection.compareWithCacheVersion(FileInfo("alice/songs/Song.txt", "Song.txt", Date(0), "sha_v1", listOf("")))
		)
		assertEquals(
			CacheComparisonResult.Newer,
			collection.compareWithCacheVersion(FileInfo("alice/songs/Song.txt", "Song.txt", Date(0), "sha_v2", listOf("")))
		)
		assertEquals(
			CacheComparisonResult.Relocated,
			collection.compareWithCacheVersion(FileInfo("alice/songs/Song.txt", "Song.txt", Date(0), "sha_v1", listOf("alice/songs/Sub")))
		)
		assertEquals(
			CacheComparisonResult.Same,
			collection.compareWithCacheVersion(FileInfo("local/Song.txt", "Song.txt", Date(1000L), "", listOf("")))
		)
		assertEquals(
			CacheComparisonResult.Newer,
			collection.compareWithCacheVersion(FileInfo("local/Song.txt", "Song.txt", Date(2000L), "", listOf("")))
		)
	}
}
