package com.stevenfrew.beatprompter.storage.github

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri
import androidx.fragment.app.Fragment
import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.Logger
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.storage.DownloadResult
import com.stevenfrew.beatprompter.storage.EditableStorage
import com.stevenfrew.beatprompter.storage.FailedDownloadResult
import com.stevenfrew.beatprompter.storage.FileInfo
import com.stevenfrew.beatprompter.storage.FolderInfo
import com.stevenfrew.beatprompter.storage.ItemInfo
import com.stevenfrew.beatprompter.storage.Storage
import com.stevenfrew.beatprompter.storage.StorageException
import com.stevenfrew.beatprompter.storage.StorageListener
import com.stevenfrew.beatprompter.storage.StorageType
import com.stevenfrew.beatprompter.storage.SuccessfulDownloadResult
import com.stevenfrew.beatprompter.util.CoroutineTask
import com.stevenfrew.beatprompter.util.Utils
import com.stevenfrew.beatprompter.util.execute
import io.reactivex.subjects.PublishSubject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration.Companion.milliseconds

/**
 * GitHub implementation of the storage system using OAuth Device Flow and the GitHub REST API.
 */
class GitHubStorage(
	parentFragment: Fragment,
	private val apiClient: GitHubApiClient = GitHubApiClient()
) : Storage(parentFragment, StorageType.GitHub), EditableStorage {

	private val repoDefaultBranches = ConcurrentHashMap<String, String>()

	override val cloudStorageName: String
		get() = BeatPrompter.appResources.getString(R.string.github_string)

	override val directorySeparator: String
		get() = "/"

	override val cloudIconResourceId: Int
		get() = R.drawable.ic_github

	override fun isSelectableFolder(folder: FolderInfo): Boolean = folder.id.isNotEmpty()

	private fun clearStoredAuth() {
		BeatPrompter.preferences.githubAccessToken = ""
		BeatPrompter.preferences.githubDefaultBranch = ""
	}

	private fun withToken(onConnected: (String) -> Unit, onError: (Throwable) -> Unit) {
		val storedToken = BeatPrompter.preferences.githubAccessToken
		if (storedToken.isNotBlank())
			onConnected(storedToken)
		else
			authenticateWithDeviceFlow(onConnected, onError)
	}

	private fun authenticateWithDeviceFlow(
		onConnected: (String) -> Unit,
		onError: (Throwable) -> Unit
	) {
		val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
		var completed = false
		var dialog: AlertDialog? = null

		var authJob: Job? = null

		fun finishWithError(t: Throwable) {
			if (!completed) {
				completed = true
				authJob?.cancel()
				dialog?.dismiss()
				onError(t)
			}
		}

		fun finishWithToken(token: String) {
			if (!completed) {
				completed = true
				BeatPrompter.preferences.githubAccessToken = token
				dialog?.dismiss()
				onConnected(token)
			}
		}

		authJob = scope.launch {
			try {
				val deviceCode = withContext(Dispatchers.IO) {
					apiClient.requestDeviceCode(CLIENT_ID, OAUTH_SCOPE)
				}

				val activity = parentFragment.activity
				if (activity == null || activity.isFinishing || activity.isDestroyed) {
					finishWithError(
						StorageException(
							BeatPrompter.appResources.getString(R.string.storage_authentication_required)
						)
					)
					return@launch
				}

				val instructions = activity.getString(
					R.string.github_sign_in_instructions,
					deviceCode.verificationUri,
					deviceCode.userCode
				)

				val alertDialog = AlertDialog.Builder(activity)
					.setIcon(R.drawable.ic_github)
					.setTitle(R.string.github_sign_in_title)
					.setMessage(instructions)
					.setPositiveButton(R.string.github_copy_and_open, null)
					.setNegativeButton(android.R.string.cancel) { _, _ ->
						finishWithError(
							StorageException(activity.getString(R.string.github_auth_cancelled))
						)
					}
					.setOnCancelListener {
						finishWithError(
							StorageException(activity.getString(R.string.github_auth_cancelled))
						)
					}
					.create()
				alertDialog.setCanceledOnTouchOutside(false)
				alertDialog.setOnDismissListener {
					if (!completed)
						finishWithError(
							StorageException(activity.getString(R.string.github_auth_cancelled))
						)
				}
				dialog = alertDialog
				alertDialog.show()
				alertDialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
					val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
					clipboard?.setPrimaryClip(ClipData.newPlainText("GitHub Code", deviceCode.userCode))
					Toast.makeText(activity, R.string.github_code_copied, Toast.LENGTH_SHORT).show()
					try {
						activity.startActivity(Intent(Intent.ACTION_VIEW, deviceCode.verificationUri.toUri()))
					} catch (e: Exception) {
						Logger.log({ "Failed to open GitHub verification URL: ${e.message}" })
					}
				}

				var intervalMs = maxOf(deviceCode.interval, MIN_POLL_INTERVAL_SECONDS) * 1000L
				val deadlineMs = System.currentTimeMillis() + deviceCode.expiresIn * 1000L
				var consecutiveIoErrors = 0

				while (isActive && !completed && System.currentTimeMillis() < deadlineMs) {
					delay(intervalMs.milliseconds)
					if (completed)
						return@launch
					val pollResult = try {
						withContext(Dispatchers.IO) {
							apiClient.pollDeviceAccessToken(CLIENT_ID, deviceCode.deviceCode)
						}.also { consecutiveIoErrors = 0 }
					} catch (e: IOException) {
						consecutiveIoErrors += 1
						if (consecutiveIoErrors >= MAX_POLL_IO_ERRORS)
							throw e
						continue
					}

					when (pollResult) {
						is DeviceTokenPollResult.Authorized -> {
							finishWithToken(pollResult.accessToken)
							return@launch
						}
						DeviceTokenPollResult.Pending -> Unit
						is DeviceTokenPollResult.SlowDown ->
							intervalMs = pollResult.newIntervalSeconds?.times(1000L) ?: (intervalMs + 5_000L)
						DeviceTokenPollResult.Expired -> {
							finishWithError(
								StorageException(BeatPrompter.appResources.getString(R.string.github_auth_expired))
							)
							return@launch
						}
						DeviceTokenPollResult.AccessDenied -> {
							finishWithError(
								StorageException(BeatPrompter.appResources.getString(R.string.github_auth_denied))
							)
							return@launch
						}
						is DeviceTokenPollResult.Error -> {
							val detail = pollResult.description?.takeIf { it.isNotBlank() } ?: pollResult.error
							finishWithError(
								StorageException(
									BeatPrompter.appResources.getString(R.string.github_auth_failed, detail)
								)
							)
							return@launch
						}
					}
				}

				if (!completed)
					finishWithError(
						StorageException(BeatPrompter.appResources.getString(R.string.github_auth_expired))
					)
			} catch (_: CancellationException) {
				finishWithError(
					StorageException(BeatPrompter.appResources.getString(R.string.github_auth_cancelled))
				)
			} catch (t: Throwable) {
				finishWithError(t)
			}
		}
	}

	private inner class ReadGitHubFolderContentsTask(
		private val token: String,
		private val folder: FolderInfo,
		private val listener: StorageListener,
		private val itemSource: PublishSubject<ItemInfo>,
		private val messageSource: PublishSubject<String>,
		private val recurseSubFolders: Boolean
	) : CoroutineTask<Unit, Unit, Unit> {
		override val coroutineContext: CoroutineContext
			get() = Dispatchers.IO

		override fun onPreExecute() {
			// Do nothing.
		}

		override fun onError(t: Throwable) {
			if (t is GitHubUnauthorizedException)
				clearStoredAuth()
			itemSource.onError(t)
		}

		override fun onProgressUpdate(progress: Unit) {
			// Do nothing.
		}

		override fun onPostExecute(result: Unit) {
			// Do nothing.
		}

		override fun doInBackground(params: Unit, progressUpdater: suspend (Unit) -> Unit) {
			if (listener.shouldCancel()) {
				itemSource.onComplete()
				return
			}

			if (folder.id.isEmpty()) {
				messageSource.onNext(
					BeatPrompter.appResources.getString(R.string.scanningFolder, cloudStorageName)
				)
				val repos = apiClient.listOwnedRepos(token)
				for (repo in repos) {
					if (listener.shouldCancel())
						break
					repoDefaultBranches[repo.fullName] = repo.defaultBranch
					val displayPath = constructFullPath(folder.displayPath, repo.name)
					itemSource.onNext(FolderInfo(folder, repo.fullName, repo.name, displayPath))
				}
				itemSource.onComplete()
				return
			}

			val parsedPath = GitHubApiClient.parseGitHubPath(folder.id)
				?: throw StorageException(
					BeatPrompter.appResources.getString(R.string.could_not_find_cloud_root_error)
				)
			val repoFullName = "${parsedPath.owner}/${parsedPath.repo}"
			val defaultBranch = resolveAndStoreDefaultBranch(token, parsedPath, repoFullName)

			if (recurseSubFolders) {
				messageSource.onNext(
					BeatPrompter.appResources.getString(R.string.scanningFolder, folder.name)
				)
				val treeResponse = apiClient.getRecursiveTree(
					token,
					parsedPath.owner,
					parsedPath.repo,
					defaultBranch.ifBlank { "HEAD" }
				)
				if (!treeResponse.truncated) {
					val items = extractTreeItems(folder, parsedPath, treeResponse.tree, directorySeparator)
					for (item in items) {
						if (listener.shouldCancel())
							break
						itemSource.onNext(item)
					}
					itemSource.onComplete()
					return
				}
			}

			scanViaContentsApi(token, folder, parsedPath.owner, parsedPath.repo)
			itemSource.onComplete()
		}

		private fun resolveAndStoreDefaultBranch(
			token: String,
			parsedPath: GitHubPath,
			repoFullName: String
		): String {
			val cached = repoDefaultBranches[repoFullName]
			if (!cached.isNullOrBlank()) {
				BeatPrompter.preferences.githubDefaultBranch = cached
				return cached
			}
			// Refresh default branch on top-level syncs (when folder.parentFolder == null)
			// or if no default branch has been stored yet.
			if (folder.parentFolder == null || BeatPrompter.preferences.githubDefaultBranch.isBlank()) {
				val repoInfo = apiClient.getRepo(token, parsedPath.owner, parsedPath.repo)
				repoDefaultBranches[repoFullName] = repoInfo.defaultBranch
				BeatPrompter.preferences.githubDefaultBranch = repoInfo.defaultBranch
				return repoInfo.defaultBranch
			}
			return BeatPrompter.preferences.githubDefaultBranch
		}

		private fun scanViaContentsApi(
			token: String,
			rootFolder: FolderInfo,
			owner: String,
			repo: String
		) {
			val foldersToQuery = ArrayList<FolderInfo>()
			foldersToQuery.add(rootFolder)

			while (foldersToQuery.isNotEmpty()) {
				if (listener.shouldCancel())
					break
				val currentFolder = foldersToQuery.removeAt(0)
				val currentPath = GitHubApiClient.parseGitHubPath(currentFolder.id) ?: continue
				messageSource.onNext(
					BeatPrompter.appResources.getString(R.string.scanningFolder, currentFolder.name)
				)
				val items = apiClient.listContents(token, owner, repo, currentPath.relativePath)
				for (item in items) {
					if (listener.shouldCancel())
						break
					val itemId = "$owner/$repo/${item.path}"
					if (item.type == "dir") {
						val displayPath = constructFullPath(currentFolder.displayPath, item.name)
						val newFolder = FolderInfo(currentFolder, itemId, item.name, displayPath)
						if (recurseSubFolders)
							foldersToQuery.add(newFolder)
						itemSource.onNext(newFolder)
					} else if (item.type == "file" && isSuitableFileToDownload(item.name)) {
						val subfolderId = if (currentFolder.parentFolder == null) "" else currentFolder.id
						itemSource.onNext(FileInfo(itemId, item.name, Date(0), item.sha, subfolderId))
					}
				}
			}
		}
	}

	private inner class DownloadGitHubFilesTask(
		private val token: String,
		private val listener: StorageListener,
		private val itemSource: PublishSubject<DownloadResult>,
		private val messageSource: PublishSubject<String>,
		private val filesToDownload: List<FileInfo>,
		private val downloadFolder: File
	) : CoroutineTask<Unit, Unit, Unit> {
		override val coroutineContext: CoroutineContext
			get() = Dispatchers.IO

		override fun onPreExecute() {
			// Do nothing.
		}

		override fun onError(t: Throwable) {
			if (t is GitHubUnauthorizedException)
				clearStoredAuth()
			itemSource.onError(t)
		}

		override fun onProgressUpdate(progress: Unit) {
			// Do nothing.
		}

		override fun onPostExecute(result: Unit) {
			// Do nothing.
		}

		override fun doInBackground(params: Unit, progressUpdater: suspend (Unit) -> Unit) =
			this@GitHubStorage.downloadFiles(
				filesToDownload,
				listener,
				itemSource,
				messageSource
			) { fileInfo ->
				val parsed = GitHubApiClient.parseGitHubPath(fileInfo.id)
				if (parsed == null || parsed.relativePath.isBlank() || listener.shouldCancel())
					FailedDownloadResult(fileInfo)
				else
					try {
						val safeFilename = makeCacheFilename(fileInfo.id)
						val targetFile = File(downloadFolder, safeFilename)
						val existingSha = if (targetFile.exists()) GitHubApiClient.computeGitBlobSha(targetFile) else null
						when (val result = apiClient.downloadRawFile(
							token,
							parsed.owner,
							parsed.repo,
							parsed.relativePath,
							targetFile,
							existingSha
						)) {
							RawDownloadResult.NotModified ->
								SuccessfulDownloadResult(
									FileInfo(
										fileInfo.id,
										fileInfo.name,
										Date(0),
										existingSha ?: fileInfo.contentHash,
										fileInfo.subfolderIds
									),
									targetFile
								)
							is RawDownloadResult.Downloaded ->
								SuccessfulDownloadResult(
									FileInfo(
										fileInfo.id,
										fileInfo.name,
										Date(0),
										result.blobSha,
										fileInfo.subfolderIds
									),
									targetFile
								)
						}
					} catch (_: GitHubNotFoundException) {
						FailedDownloadResult(fileInfo)
					} catch (e: GitHubUnauthorizedException) {
						clearStoredAuth()
						throw e
					}
			}
	}

	override fun getRootPath(listener: StorageListener, rootPathSource: PublishSubject<FolderInfo>) =
		withToken(
			onConnected = {
				rootPathSource.onNext(FolderInfo("", GITHUB_ROOT_PATH, GITHUB_ROOT_PATH))
			},
			onError = { rootPathSource.onError(it) }
		)

	override fun downloadFiles(
		filesToRefresh: List<FileInfo>,
		storageListener: StorageListener,
		itemSource: PublishSubject<DownloadResult>,
		messageSource: PublishSubject<String>
	) =
		withToken(
			onConnected = { token ->
				DownloadGitHubFilesTask(
					token,
					storageListener,
					itemSource,
					messageSource,
					filesToRefresh,
					cacheFolder
				).execute(Unit)
			},
			onError = { itemSource.onError(it) }
		)

	override fun readFolderContents(
		folder: FolderInfo,
		listener: StorageListener,
		itemSource: PublishSubject<ItemInfo>,
		messageSource: PublishSubject<String>,
		recurseSubFolders: Boolean
	) =
		withToken(
			onConnected = { token ->
				ReadGitHubFolderContentsTask(
					token,
					folder,
					listener,
					itemSource,
					messageSource,
					recurseSubFolders
				).execute(Unit)
			},
			onError = { itemSource.onError(it) }
		)

	override fun getEditIntent(id: String): Intent {
		val url = GitHubApiClient.buildEditUrl(id, BeatPrompter.preferences.githubDefaultBranch)
			?: "https://github.com"
		return Intent(Intent.ACTION_VIEW, url.toUri())
	}

	companion object {
		const val GITHUB_CACHE_FOLDER_NAME = "github"
		private const val CLIENT_ID = "394b422325beaed781ce"
		private const val OAUTH_SCOPE = "repo"
		private const val GITHUB_ROOT_PATH = "/"
		private const val MIN_POLL_INTERVAL_SECONDS = 5
		private const val MAX_POLL_IO_ERRORS = 3
		private const val MAX_CACHE_FILENAME_LENGTH = 200
		private val EXTENSIONS_TO_DOWNLOAD = setOf(
			"txt", "mid", "smf", "mp3", "wav", "m4a", "aac", "ogg",
			"png", "jpg", "bmp", "tif", "tiff", "jpeg", "jpe", "pcx"
		)

		fun isSuitableFileToDownload(filename: String): Boolean {
			val lower = filename.lowercase()
			return EXTENSIONS_TO_DOWNLOAD.any { lower.endsWith(".$it") }
		}

		fun makeCacheFilename(id: String): String {
			val safe = Utils.makeSafeFilename(id)
			if (safe.length <= MAX_CACHE_FILENAME_LENGTH)
				return safe
			val hash = MessageDigest.getInstance("SHA-1")
				.digest(id.toByteArray(Charsets.UTF_8))
				.asSequence()
				.take(8)
				.joinToString("") { "%02x".format(it) }
			val suffixLength = MAX_CACHE_FILENAME_LENGTH - hash.length - 1
			return "${hash}_${safe.takeLast(suffixLength)}"
		}

		fun extractTreeItems(
			rootFolder: FolderInfo,
			path: GitHubPath,
			tree: List<GitHubTreeEntry>,
			directorySeparator: String = "/"
		): List<ItemInfo> {
			val prefix = if (path.relativePath.isEmpty()) "" else "${path.relativePath}/"
			val matchingEntries =
				if (prefix.isEmpty()) tree else tree.filter { it.path.startsWith(prefix) }
			val folderMap = HashMap<String, FolderInfo>()
			folderMap[path.relativePath] = rootFolder
			val result = mutableListOf<ItemInfo>()

			matchingEntries
				.filter { it.type == "tree" }
				.sortedBy { it.path.count { ch -> ch == '/' } }
				.forEach { entry ->
					val parentRelPath = entry.path.substringBeforeLast('/', "")
					val parentFolder = folderMap[parentRelPath] ?: rootFolder
					val dirName = entry.path.substringAfterLast('/')
					val dirId = "${path.owner}/${path.repo}/${entry.path}"
					val displayPath =
						if (parentFolder.displayPath.endsWith(directorySeparator))
							"${parentFolder.displayPath}$dirName"
						else
							"${parentFolder.displayPath}$directorySeparator$dirName"
					val newFolder = FolderInfo(parentFolder, dirId, dirName, displayPath)
					folderMap[entry.path] = newFolder
					result.add(newFolder)
				}

			matchingEntries
				.filter { it.type == "blob" }
				.forEach { entry ->
					val fileName = entry.path.substringAfterLast('/')
					if (!isSuitableFileToDownload(fileName))
						return@forEach
					val parentRelPath = entry.path.substringBeforeLast('/', "")
					val parentFolder = folderMap[parentRelPath] ?: rootFolder
					val fileId = "${path.owner}/${path.repo}/${entry.path}"
					val subfolderId = if (parentFolder.parentFolder == null) "" else parentFolder.id
					result.add(FileInfo(fileId, fileName, Date(0), entry.sha, subfolderId))
				}

			return result
		}
	}
}
