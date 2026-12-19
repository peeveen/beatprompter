package com.stevenfrew.beatprompter.storage.onedrive

import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.time.Instant
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TestOneDriveGraphClient {
	private data class HttpRequest(val path: String, val headers: Map<String, String>)
	private data class HttpResponse(
		val status: Int,
		val body: String = "",
		val headers: Map<String, String> = emptyMap()
	)

	private fun withTestServer(
		handler: (HttpRequest, String) -> HttpResponse,
		block: (OneDriveGraphClient, String) -> Unit
	) {
		val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
		val baseUrl = "http://127.0.0.1:${server.localPort}"
		val worker = thread(isDaemon = true) {
			while (!server.isClosed) {
				val socket = try {
					server.accept()
				} catch (_: SocketException) {
					break
				}
				socket.use { s ->
					val reader = BufferedReader(InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8))
					val requestLine = reader.readLine() ?: return@use
					val path = requestLine.split(" ").getOrElse(1) { "/" }
					val headers = mutableMapOf<String, String>()
					while (true) {
						val line = reader.readLine() ?: break
						if (line.isEmpty())
							break
						val idx = line.indexOf(':')
						if (idx > 0)
							headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
					}
					val response = handler(HttpRequest(path, headers), baseUrl)
					val bodyBytes = response.body.toByteArray(StandardCharsets.UTF_8)
					val headerBlock = buildString {
						append("HTTP/1.1 ${response.status} OK\r\n")
						append("Content-Length: ${bodyBytes.size}\r\n")
						append("Connection: close\r\n")
						response.headers.forEach { (k, v) -> append("$k: $v\r\n") }
						append("\r\n")
					}
					s.getOutputStream().apply {
						write(headerBlock.toByteArray(StandardCharsets.US_ASCII))
						write(bodyBytes)
						flush()
					}
				}
			}
		}
		try {
			block(OneDriveGraphClient("test-token", baseUrl), baseUrl)
		} finally {
			server.close()
			worker.join(2_000)
		}
	}

	@Test
	fun testGetRootFolderId() =
		withTestServer(
			handler = { req, _ ->
				assertTrue(req.path.startsWith("/me/drive/root"))
				assertEquals("Bearer test-token", req.headers["authorization"])
				HttpResponse(200, """{"id":"ROOT_ID_123"}""")
			}
		) { client, _ ->
			assertEquals("ROOT_ID_123", client.getRootFolderId())
		}

	@Test
	fun testListChildrenPaginatesAndParsesMetadata() =
		withTestServer(
			handler = { req, baseUrl ->
				assertEquals("Bearer test-token", req.headers["authorization"])
				if (!req.path.contains("page=2"))
					HttpResponse(
						200,
						"""
						{
							"value": [
								{
									"id": "FILE_1",
									"name": "song.txt",
									"lastModifiedDateTime": "2025-04-01T12:30:45.123Z",
									"file": { "hashes": { "sha1Hash": "AABBCC" } }
								},
								{
									"id": "SUB_1",
									"name": "Subfolder",
									"folder": { "childCount": 2 }
								}
							],
							"@odata.nextLink": "$baseUrl/me/drive/items/FOLDER%211/children?page=2"
						}
						""".trimIndent()
					)
				else
					HttpResponse(
						200,
						"""
						{
							"value": [
								{
									"id": "AUDIO_1",
									"name": "track.mp3",
									"lastModifiedDateTime": "2025-04-02T08:00:00Z",
									"file": {},
									"audio": {}
								}
							]
						}
						""".trimIndent()
					)
			}
		) { client, _ ->
			val items = mutableListOf<GraphDriveItem>()
			client.listChildren("FOLDER!1") { page ->
				items.addAll(page)
				true
			}
			assertEquals(3, items.size)
			assertEquals("FILE_1", items[0].id)
			assertEquals("song.txt", items[0].name)
			assertEquals("AABBCC", items[0].sha1Hash)
			assertEquals(Instant.parse("2025-04-01T12:30:45.123Z"), items[0].lastModifiedDate.toInstant())
			assertNotNull(items[0].file)
			assertNull(items[0].folder)

			assertEquals("SUB_1", items[1].id)
			assertNotNull(items[1].folder)
			assertNull(items[1].file)

			assertEquals("AUDIO_1", items[2].id)
			assertNotNull(items[2].audio)
			assertNull(items[2].sha1Hash)
		}

	@Test
	fun testGetItemReturnsNullOn404() =
		withTestServer(
			handler = { _, _ -> HttpResponse(404) }
		) { client, _ ->
			assertNull(client.getItem("MISSING"))
		}

	@Test
	fun testDownloadItemContentFollowsRedirectWithoutAuthHeader() {
		val tempDir = createTempDirectory("onedrive-test").toFile()
		try {
			val targetFile = File(tempDir, "downloaded.txt")
			val expectedPayload = "BeatPrompter song lyrics\nLine 2\n"
			var authHeaderOnBlob: String? = "UNSET"
			withTestServer(
				handler = { req, baseUrl ->
					when (req.path) {
						"/me/drive/items/ITEM_1/content" -> {
							assertEquals("Bearer test-token", req.headers["authorization"])
							HttpResponse(302, headers = mapOf("Location" to "$baseUrl/blob/signed-download"))
						}
						"/blob/signed-download" -> {
							authHeaderOnBlob = req.headers["authorization"]
							HttpResponse(200, expectedPayload)
						}
						else -> HttpResponse(404)
					}
				}
			) { client, _ ->
				client.downloadItemContent("ITEM_1", targetFile)
				assertNull(authHeaderOnBlob)
				assertTrue(targetFile.exists())
				assertEquals(expectedPayload, targetFile.readText(StandardCharsets.UTF_8))
			}
		} finally {
			tempDir.deleteRecursively()
		}
	}

	@Test
	fun testDownloadItemContentThrowsNotFoundOn404WithoutCreatingFile() {
		val tempDir = createTempDirectory("onedrive-test-404").toFile()
		try {
			val targetFile = File(tempDir, "missing.txt")
			withTestServer(
				handler = { _, _ -> HttpResponse(404) }
			) { client, _ ->
				assertFailsWith<GraphItemNotFoundException> {
					client.downloadItemContent("GONE", targetFile)
				}
				assertFalse(targetFile.exists())
			}
		} finally {
			tempDir.deleteRecursively()
		}
	}
}
