package com.stevenfrew.beatprompter.storage.onedrive

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName
import com.stevenfrew.beatprompter.util.Utils
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.OffsetDateTime
import java.util.Date

class GraphItemNotFoundException(itemId: String) : IOException("OneDrive item not found: $itemId")

data class GraphDriveItem(
	val id: String = "",
	val name: String = "",
	val lastModifiedDateTime: String? = null,
	val file: GraphFileFacet? = null,
	val folder: JsonObject? = null,
	val audio: JsonObject? = null,
	val image: JsonObject? = null
) {
	val lastModifiedDate: Date
		get() = lastModifiedDateTime?.takeIf { it.isNotBlank() }?.let {
			Date.from(OffsetDateTime.parse(it).toInstant())
		} ?: Date(0)

	val sha1Hash: String?
		get() = file?.hashes?.sha1Hash
}

data class GraphFileFacet(val hashes: GraphHashes? = null)

data class GraphHashes(val sha1Hash: String? = null)

data class GraphChildrenResponse(
	val value: List<GraphDriveItem> = emptyList(),
	@SerializedName("@odata.nextLink")
	val nextLink: String? = null
)

class OneDriveGraphClient(
	private val accessToken: String,
	private val baseUrl: String = GRAPH_BASE_URL
) {
	fun getRootFolderId(): String =
		getJson("$baseUrl/me/drive/root?\$select=id", GraphDriveItem::class.java).id

	fun listChildren(folderId: String, onPage: (List<GraphDriveItem>) -> Boolean) {
		var nextUrl: String? =
			"$baseUrl/me/drive/items/${encodePathSegment(folderId)}/children?\$select=$ITEM_SELECT_FIELDS"
		while (nextUrl != null) {
			val page = getJson(nextUrl, GraphChildrenResponse::class.java)
			if (!onPage(page.value))
				break
			nextUrl = page.nextLink
		}
	}

	fun getItem(itemId: String): GraphDriveItem? =
		try {
			getJson(
				"$baseUrl/me/drive/items/${encodePathSegment(itemId)}?\$select=$ITEM_SELECT_FIELDS",
				GraphDriveItem::class.java
			)
		} catch (_: GraphItemNotFoundException) {
			null
		}

	fun downloadItemContent(itemId: String, targetFile: File) {
		val url = "$baseUrl/me/drive/items/${encodePathSegment(itemId)}/content"
		val connection = openConnection(url, includeAuth = true, followRedirects = false)
		try {
			when (val status = connection.responseCode) {
				HttpURLConnection.HTTP_OK -> writeStreamToFile(connection, targetFile)
				HttpURLConnection.HTTP_MOVED_PERM,
				HttpURLConnection.HTTP_MOVED_TEMP,
				HttpURLConnection.HTTP_SEE_OTHER,
				HTTP_TEMPORARY_REDIRECT,
				HTTP_PERMANENT_REDIRECT -> {
					val location = connection.getHeaderField("Location")
						?: throw IOException("Microsoft Graph redirect missing Location header for item $itemId")
					downloadFromUrl(location, targetFile)
				}
				HttpURLConnection.HTTP_NOT_FOUND -> throw GraphItemNotFoundException(itemId)
				else -> throw buildHttpException(connection, status)
			}
		} finally {
			connection.disconnect()
		}
	}

	private fun downloadFromUrl(url: String, targetFile: File) {
		val connection = openConnection(url, includeAuth = false, followRedirects = true)
		try {
			val status = connection.responseCode
			if (status !in 200..299)
				throw buildHttpException(connection, status)
			writeStreamToFile(connection, targetFile)
		} finally {
			connection.disconnect()
		}
	}

	private fun writeStreamToFile(connection: HttpURLConnection, targetFile: File) =
		connection.inputStream.use { inStream ->
			FileOutputStream(targetFile).use { outStream ->
				Utils.streamToStream(inStream, outStream)
			}
		}

	private fun <T> getJson(url: String, clazz: Class<T>): T {
		val connection = openConnection(url, includeAuth = true, followRedirects = true)
		return try {
			val status = connection.responseCode
			if (status == HttpURLConnection.HTTP_NOT_FOUND)
				throw GraphItemNotFoundException(url)
			if (status !in 200..299)
				throw buildHttpException(connection, status)
			connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use {
				gson.fromJson(it, clazz)
			} ?: throw IOException("Empty JSON response from Microsoft Graph: $url")
		} finally {
			connection.disconnect()
		}
	}

	private fun openConnection(
		url: String,
		includeAuth: Boolean,
		followRedirects: Boolean
	): HttpURLConnection =
		(URI(url).toURL().openConnection() as HttpURLConnection).apply {
			requestMethod = "GET"
			connectTimeout = CONNECT_TIMEOUT_MS
			readTimeout = READ_TIMEOUT_MS
			instanceFollowRedirects = followRedirects
			if (includeAuth)
				setRequestProperty("Authorization", "Bearer $accessToken")
			setRequestProperty("Accept", "application/json")
		}

	private fun buildHttpException(connection: HttpURLConnection, status: Int): IOException {
		val errorBody = try {
			connection.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() } ?: ""
		} catch (_: IOException) {
			""
		}
		return IOException("Microsoft Graph HTTP $status: $errorBody")
	}

	private fun encodePathSegment(segment: String): String =
		URLEncoder.encode(segment, StandardCharsets.UTF_8.name()).replace("+", "%20")

	companion object {
		private const val GRAPH_BASE_URL = "https://graph.microsoft.com/v1.0"
		private const val ITEM_SELECT_FIELDS = "id,name,lastModifiedDateTime,file,folder,audio,image"
		private const val CONNECT_TIMEOUT_MS = 30_000
		private const val READ_TIMEOUT_MS = 60_000
		private const val HTTP_TEMPORARY_REDIRECT = 307
		private const val HTTP_PERMANENT_REDIRECT = 308
		private val gson = Gson()
	}
}
