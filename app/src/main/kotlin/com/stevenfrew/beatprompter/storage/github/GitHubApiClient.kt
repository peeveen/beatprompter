package com.stevenfrew.beatprompter.storage.github

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

open class GitHubApiException(message: String) : Exception(message)

class GitHubUnauthorizedException(message: String) : GitHubApiException(message)

class GitHubNotFoundException(message: String) : GitHubApiException(message)

data class GitHubPath(val owner: String, val repo: String, val relativePath: String)

data class DeviceCodeResponse(
	@SerializedName("device_code") val deviceCode: String = "",
	@SerializedName("user_code") val userCode: String = "",
	@SerializedName("verification_uri") val verificationUri: String = "",
	@SerializedName("expires_in") val expiresIn: Int = 900,
	@SerializedName("interval") val interval: Int = 5,
	@SerializedName("error") val error: String? = null,
	@SerializedName("error_description") val errorDescription: String? = null
)

sealed class DeviceTokenPollResult {
	data class Authorized(val accessToken: String) : DeviceTokenPollResult()
	object Pending : DeviceTokenPollResult()
	data class SlowDown(val newIntervalSeconds: Int?) : DeviceTokenPollResult()
	object Expired : DeviceTokenPollResult()
	object AccessDenied : DeviceTokenPollResult()
	data class Error(val error: String, val description: String?) : DeviceTokenPollResult()
}

private data class DeviceTokenResponse(
	@SerializedName("access_token") val accessToken: String? = null,
	@SerializedName("error") val error: String? = null,
	@SerializedName("error_description") val errorDescription: String? = null,
	@SerializedName("interval") val interval: Int? = null
)

data class GitHubRepo(
	@SerializedName("name") val name: String = "",
	@SerializedName("full_name") val fullName: String = "",
	@SerializedName("default_branch") val defaultBranch: String = "main",
	@SerializedName("private") val isPrivate: Boolean = false
)

data class GitHubContentItem(
	@SerializedName("name") val name: String = "",
	@SerializedName("path") val path: String = "",
	@SerializedName("sha") val sha: String = "",
	@SerializedName("type") val type: String = ""
)

data class GitHubTreeEntry(
	@SerializedName("path") val path: String = "",
	@SerializedName("type") val type: String = "",
	@SerializedName("sha") val sha: String = ""
)

data class GitHubTreeResponse(
	@SerializedName("sha") val sha: String = "",
	@SerializedName("tree") val tree: List<GitHubTreeEntry> = emptyList(),
	@SerializedName("truncated") val truncated: Boolean = false
)

sealed class RawDownloadResult {
	object NotModified : RawDownloadResult()
	data class Downloaded(val blobSha: String) : RawDownloadResult()
}

class GitHubHttpResponse(
	val code: Int,
	val body: ByteArray,
	val headers: Map<String, String> = emptyMap()
) {
	val bodyText: String
		get() = body.toString(Charsets.UTF_8)

	fun header(name: String): String? =
		headers.entries.firstOrNull { [key, _] -> key.equals(name, ignoreCase = true) }?.value
}

interface GitHubHttpTransport {
	fun execute(
		method: String,
		url: String,
		headers: Map<String, String>,
		body: String? = null
	): GitHubHttpResponse

	fun downloadToFile(
		url: String,
		headers: Map<String, String>,
		targetFile: File
	): GitHubHttpResponse {
		val response = execute("GET", url, headers, null)
		if (response.code in 200..299)
			targetFile.writeBytes(response.body)
		return response
	}
}

object HttpUrlConnectionTransport : GitHubHttpTransport {
	private const val CONNECT_TIMEOUT_MS = 15_000
	private const val READ_TIMEOUT_MS = 30_000

	override fun execute(
		method: String,
		url: String,
		headers: Map<String, String>,
		body: String?
	): GitHubHttpResponse {
		val connection = openConnection(method, url, headers, body)
		return try {
			val code = connection.responseCode
			val responseStream = if (code in 200..299) connection.inputStream else connection.errorStream
			val bytes = responseStream?.use { input ->
				val out = ByteArrayOutputStream()
				input.copyTo(out)
				out.toByteArray()
			} ?: ByteArray(0)
			GitHubHttpResponse(code, bytes, extractHeaders(connection))
		} finally {
			connection.disconnect()
		}
	}

	override fun downloadToFile(
		url: String,
		headers: Map<String, String>,
		targetFile: File
	): GitHubHttpResponse {
		val connection = openConnection("GET", url, headers, null)
		try {
			val code = connection.responseCode
			val responseHeaders = extractHeaders(connection)
			if (code in 200..299) {
				targetFile.parentFile?.mkdirs()
				val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
				try {
					connection.inputStream.use { input ->
						FileOutputStream(tempFile).use { output ->
							input.copyTo(output)
						}
					}
					if (targetFile.exists())
						targetFile.delete()
					if (!tempFile.renameTo(targetFile)) {
						tempFile.copyTo(targetFile, overwrite = true)
						tempFile.delete()
					}
				} catch (t: Throwable) {
					tempFile.delete()
					throw t
				}
				return GitHubHttpResponse(code, ByteArray(0), responseHeaders)
			}
			val errorBytes = connection.errorStream?.use { it.readBytes() } ?: ByteArray(0)
			return GitHubHttpResponse(code, errorBytes, responseHeaders)
		} finally {
			connection.disconnect()
		}
	}

	private fun openConnection(
		method: String,
		url: String,
		headers: Map<String, String>,
		body: String?
	): HttpURLConnection =
		(URL(url).openConnection() as HttpURLConnection).apply {
			requestMethod = method
			connectTimeout = CONNECT_TIMEOUT_MS
			readTimeout = READ_TIMEOUT_MS
			instanceFollowRedirects = true
			headers.forEach { (key, value) -> setRequestProperty(key, value) }
			if (body != null) {
				doOutput = true
				outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
			}
		}

	private fun extractHeaders(connection: HttpURLConnection): Map<String, String> =
		connection.headerFields
			.filterKeys { it != null }
			.mapValues { [_, values] -> values.joinToString(", ") }
}

/**
 * Lightweight GitHub REST & OAuth Device Flow client.
 */
class GitHubApiClient(private val transport: GitHubHttpTransport = HttpUrlConnectionTransport) {
	private val gson = Gson()

	fun requestDeviceCode(clientId: String, scope: String = "repo"): DeviceCodeResponse {
		val body = "client_id=${formEncode(clientId)}&scope=${formEncode(scope)}"
		val response = transport.execute("POST", DEVICE_CODE_URL, oauthHeaders(), body)
		if (response.code !in 200..299)
			throw GitHubApiException(extractErrorMessage(response))
		val parsed = gson.fromJson(response.bodyText, DeviceCodeResponse::class.java)
			?: throw GitHubApiException("Empty response from GitHub device code endpoint.")
		if (!parsed.error.isNullOrBlank())
			throw GitHubApiException(
				parsed.errorDescription?.takeIf { it.isNotBlank() } ?: parsed.error
			)
		if (parsed.deviceCode.isBlank() || parsed.userCode.isBlank())
			throw GitHubApiException("Invalid device code response from GitHub.")
		return parsed
	}

	fun pollDeviceAccessToken(clientId: String, deviceCode: String): DeviceTokenPollResult {
		val body = "client_id=${formEncode(clientId)}&device_code=${formEncode(deviceCode)}" +
			"&grant_type=${formEncode(DEVICE_CODE_GRANT_TYPE)}"
		val response = transport.execute("POST", ACCESS_TOKEN_URL, oauthHeaders(), body)
		if (response.code !in 200..299)
			throw GitHubApiException(extractErrorMessage(response))
		val parsed = gson.fromJson(response.bodyText, DeviceTokenResponse::class.java)
			?: return DeviceTokenPollResult.Error("empty_response", null)
		if (!parsed.accessToken.isNullOrBlank())
			return DeviceTokenPollResult.Authorized(parsed.accessToken)
		return when (parsed.error) {
			"authorization_pending" -> DeviceTokenPollResult.Pending
			"slow_down" -> DeviceTokenPollResult.SlowDown(parsed.interval)
			"expired_token" -> DeviceTokenPollResult.Expired
			"access_denied" -> DeviceTokenPollResult.AccessDenied
			else -> DeviceTokenPollResult.Error(parsed.error ?: "unknown_error", parsed.errorDescription)
		}
	}

	fun listOwnedRepos(token: String): List<GitHubRepo> {
		val repos = mutableListOf<GitHubRepo>()
		var nextUrl: String? = "$API_BASE_URL/user/repos?affiliation=owner&per_page=100&sort=full_name"
		val listType = object : TypeToken<List<GitHubRepo>>() {}.type
		while (nextUrl != null) {
			val response = transport.execute("GET", nextUrl, apiHeaders(token))
			checkResponse(response)
			val page: List<GitHubRepo> = gson.fromJson(response.bodyText, listType) ?: emptyList()
			repos.addAll(page)
			nextUrl = parseNextLink(response.header("Link"))
		}
		return repos
	}

	fun getRepo(token: String, owner: String, repo: String): GitHubRepo {
		val url = "$API_BASE_URL/repos/${encodeSegment(owner)}/${encodeSegment(repo)}"
		val response = transport.execute("GET", url, apiHeaders(token))
		checkResponse(response)
		return gson.fromJson(response.bodyText, GitHubRepo::class.java)
			?: throw GitHubApiException("Empty repository response from GitHub.")
	}

	fun listContents(token: String, owner: String, repo: String, path: String = ""): List<GitHubContentItem> {
		val baseUrl = "$API_BASE_URL/repos/${encodeSegment(owner)}/${encodeSegment(repo)}/contents"
		val url = if (path.isBlank()) baseUrl else "$baseUrl/${encodeGitHubPath(path)}"
		val response = transport.execute("GET", url, apiHeaders(token))
		if (response.code == 404 && path.isBlank())
			return emptyList()
		checkResponse(response)
		val root = JsonParser.parseString(response.bodyText)
		if (!root.isJsonArray)
			return emptyList()
		val listType = object : TypeToken<List<GitHubContentItem>>() {}.type
		return gson.fromJson(root, listType) ?: emptyList()
	}

	fun getRecursiveTree(
		token: String,
		owner: String,
		repo: String,
		ref: String = "HEAD"
	): GitHubTreeResponse {
		val url = "$API_BASE_URL/repos/${encodeSegment(owner)}/${encodeSegment(repo)}/git/trees/${encodeGitHubPath(ref)}?recursive=1"
		val response = transport.execute("GET", url, apiHeaders(token))
		if (response.code == 409 || (response.code == 404 && ref == "HEAD"))
			return GitHubTreeResponse()
		checkResponse(response)
		return gson.fromJson(response.bodyText, GitHubTreeResponse::class.java) ?: GitHubTreeResponse()
	}

	fun downloadRawFile(
		token: String,
		owner: String,
		repo: String,
		path: String,
		targetFile: File,
		ifNoneMatchSha: String? = null
	): RawDownloadResult {
		val url = "$API_BASE_URL/repos/${encodeSegment(owner)}/${encodeSegment(repo)}/contents/${encodeGitHubPath(path)}"
		val headers = LinkedHashMap(apiHeaders(token, accept = "application/vnd.github.raw"))
		if (!ifNoneMatchSha.isNullOrBlank())
			headers["If-None-Match"] = "\"$ifNoneMatchSha\""
		val response = transport.downloadToFile(url, headers, targetFile)
		if (response.code == HttpURLConnection.HTTP_NOT_MODIFIED)
			return RawDownloadResult.NotModified
		checkResponse(response)
		return RawDownloadResult.Downloaded(computeGitBlobSha(targetFile))
	}

	private fun checkResponse(response: GitHubHttpResponse) {
		when (response.code) {
			in 200..299 -> return
			401 -> throw GitHubUnauthorizedException(extractErrorMessage(response))
			404 -> throw GitHubNotFoundException(extractErrorMessage(response))
			else -> throw GitHubApiException(extractErrorMessage(response))
		}
	}

	private fun extractErrorMessage(response: GitHubHttpResponse): String =
		try {
			val obj = JsonParser.parseString(response.bodyText).asJsonObject
			obj["message"]?.asString
				?: obj["error_description"]?.asString
				?: obj["error"]?.asString
				?: "GitHub HTTP ${response.code}"
		} catch (_: Exception) {
			response.bodyText.trim().ifBlank { "GitHub HTTP ${response.code}" }
		}

	private fun oauthHeaders(): Map<String, String> = mapOf(
		"Accept" to "application/json",
		"Content-Type" to "application/x-www-form-urlencoded",
		"User-Agent" to USER_AGENT
	)

	private fun apiHeaders(token: String, accept: String = "application/vnd.github+json"): Map<String, String> =
		mapOf(
			"Authorization" to "Bearer $token",
			"Accept" to accept,
			"X-GitHub-Api-Version" to API_VERSION,
			"User-Agent" to USER_AGENT
		)

	companion object {
		private const val DEVICE_CODE_URL = "https://github.com/login/device/code"
		private const val ACCESS_TOKEN_URL = "https://github.com/login/oauth/access_token"
		private const val DEVICE_CODE_GRANT_TYPE = "urn:ietf:params:oauth:grant-type:device_code"
		private const val API_BASE_URL = "https://api.github.com"
		private const val API_VERSION = "2022-11-28"
		private const val USER_AGENT = "BeatPrompter"
		private val NEXT_LINK_REGEX = Regex("""<([^>]+)>;\s*rel="next"""")

		fun formEncode(value: String): String = URLEncoder.encode(value, "UTF-8")

		fun encodeSegment(segment: String): String =
			URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

		fun encodeGitHubPath(path: String): String =
			path.split('/').asSequence().filter { it.isNotEmpty() }.joinToString("/") { encodeSegment(it) }

		fun parseGitHubPath(id: String): GitHubPath? {
			val trimmed = id.trim().trim('/')
			if (trimmed.isEmpty())
				return null
			val parts = trimmed.split('/', limit = 3)
			if (parts.size < 2 || parts[0].isBlank() || parts[1].isBlank())
				return null
			return GitHubPath(parts[0], parts[1], parts.getOrElse(2) { "" })
		}

		fun parseNextLink(linkHeader: String?): String? =
			linkHeader?.let { NEXT_LINK_REGEX.find(it)?.groupValues?.get(1) }

		fun buildEditUrl(id: String, branch: String): String? {
			val parsed = parseGitHubPath(id) ?: return null
			if (parsed.relativePath.isBlank())
				return null
			val encodedBranch = encodeGitHubPath(branch.ifBlank { "HEAD" })
			return "https://github.com/${encodeSegment(parsed.owner)}/${encodeSegment(parsed.repo)}/edit/$encodedBranch/${encodeGitHubPath(parsed.relativePath)}"
		}

		fun computeGitBlobSha(file: File): String {
			val digest = MessageDigest.getInstance("SHA-1")
			digest.update("blob ${file.length()}\u0000".toByteArray(Charsets.UTF_8))
			val buffer = ByteArray(8192)
			file.inputStream().use { stream ->
				while (true) {
					val bytesRead = stream.read(buffer)
					if (bytesRead <= 0)
						break
					digest.update(buffer, 0, bytesRead)
				}
			}
			return digest.digest().joinToString("") { "%02x".format(it) }
		}
	}
}
