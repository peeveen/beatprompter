package com.stevenfrew.beatprompter.storage.onedrive

import androidx.fragment.app.Fragment
import com.microsoft.identity.client.AcquireTokenSilentParameters
import com.microsoft.identity.client.AuthenticationCallback
import com.microsoft.identity.client.IAccount
import com.microsoft.identity.client.IAuthenticationResult
import com.microsoft.identity.client.IPublicClientApplication
import com.microsoft.identity.client.ISingleAccountPublicClientApplication
import com.microsoft.identity.client.PublicClientApplication
import com.microsoft.identity.client.SignInParameters
import com.microsoft.identity.client.SilentAuthenticationCallback
import com.microsoft.identity.client.exception.MsalException
import com.microsoft.identity.client.exception.MsalUiRequiredException
import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.Logger
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.storage.DownloadResult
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
import com.stevenfrew.beatprompter.util.getHash
import com.stevenfrew.beatprompter.util.toHashString
import io.reactivex.subjects.PublishSubject
import kotlinx.coroutines.Dispatchers
import java.io.File
import kotlin.coroutines.CoroutineContext

/**
 * OneDrive implementation of the storage system using MSAL and Microsoft Graph v1.0.
 */
class OneDriveStorage(parentFragment: Fragment) :
	Storage(parentFragment, StorageType.OneDrive) {

	override val directorySeparator: String
		get() = "/"

	override val cloudIconResourceId: Int
		get() = R.drawable.ic_onedrive

	override val cloudStorageName: String
		get() = BeatPrompter.appResources.getString(R.string.onedrive_string)

	interface OneDriveAction {
		fun onConnected(client: OneDriveGraphClient)
		fun onAuthenticationRequired()
	}

	private class GetOneDriveFolderContentsTask(
		val mClient: OneDriveGraphClient,
		val mStorage: OneDriveStorage,
		val mFolder: FolderInfo,
		val mListener: StorageListener,
		val mItemSource: PublishSubject<ItemInfo>,
		val mMessageSource: PublishSubject<String>,
		val mRecurseSubFolders: Boolean
	) : CoroutineTask<Unit, Unit, Unit> {
		override val coroutineContext: CoroutineContext
			get() = Dispatchers.IO

		override fun onPreExecute() {
			// Do nothing.
		}

		override fun onError(t: Throwable) = mItemSource.onError(t)

		override fun onProgressUpdate(progress: Unit) {
			// Do nothing. Listener will receive updates.
		}

		override fun onPostExecute(result: Unit) {
			// Do nothing.
		}

		override fun doInBackground(params: Unit, progressUpdater: suspend (Unit) -> Unit) {
			val folders = ArrayList<FolderInfo>()
			folders.add(mFolder)

			while (folders.isNotEmpty()) {
				if (mListener.shouldCancel())
					break
				val nextFolder = folders.removeAt(0)
				val currentFolderID = nextFolder.id
				mMessageSource.onNext(
					BeatPrompter.appResources.getString(
						R.string.scanningFolder,
						nextFolder.name
					)
				)

				Logger.log("Getting list of everything in OneDrive folder.")
				mClient.listChildren(currentFolderID) { children ->
					for (child in children) {
						if (mListener.shouldCancel())
							return@listChildren false
						if (child.file != null) {
							if (isSuitableFileToDownload(child))
								mItemSource.onNext(
									FileInfo(
										child.id,
										child.name,
										child.lastModifiedDate,
										child.sha1Hash ?: "",
										if (nextFolder.parentFolder == null) "" else nextFolder.id
									)
								)
						} else if (child.folder != null) {
							val fullPath = mStorage.constructFullPath(nextFolder.displayPath, child.name)
							val newFolder = FolderInfo(nextFolder, child.id, child.name, fullPath)
							if (mRecurseSubFolders) {
								Logger.log("Adding folder to list of folders to query ...")
								folders.add(newFolder)
							}
							mItemSource.onNext(newFolder)
						}
					}
					!mListener.shouldCancel()
				}
			}
			mItemSource.onComplete()
		}

		private fun isSuitableFileToDownload(childItem: GraphDriveItem): Boolean {
			val lower = childItem.name.lowercase()
			return childItem.audio != null || childItem.image != null ||
				lower.endsWith(".txt") || lower.endsWith(".mid") || lower.endsWith(".smf") ||
				lower.endsWith(".wav") || lower.endsWith(".mp3") || lower.endsWith(".m4a") ||
				lower.endsWith(".aac") || lower.endsWith(".ogg")
		}
	}

	private inner class DownloadOneDriveFilesTask(
		var mClient: OneDriveGraphClient,
		var mListener: StorageListener,
		var mItemSource: PublishSubject<DownloadResult>,
		var mMessageSource: PublishSubject<String>,
		var mFilesToDownload: List<FileInfo>,
		var mDownloadFolder: File
	) : CoroutineTask<Unit, Unit, Unit> {
		override val coroutineContext: CoroutineContext
			get() = Dispatchers.IO

		override fun onPreExecute() {
			// Do nothing.
		}

		override fun onError(t: Throwable) = mItemSource.onError(t)

		override fun onProgressUpdate(progress: Unit) {
			// Do nothing.
		}

		override fun onPostExecute(result: Unit) {
			// Do nothing.
		}

		override fun doInBackground(params: Unit, progressUpdater: suspend (Unit) -> Unit) =
			this@OneDriveStorage.downloadFiles(mFilesToDownload, mListener, mItemSource, mMessageSource) {
				try {
					val driveFile = mClient.getItem(it.id)
					if (driveFile != null) {
						val title = it.name
						Logger.log({ "File title: $title" })
						val safeFilename = Utils.makeSafeFilename(title)
						val targetFile = File(mDownloadFolder, safeFilename)
						Logger.log({ "Safe filename: $safeFilename" })

						Logger.log("Downloading now ...")
						// Don't check lastModified ... ALWAYS download.
						if (!mListener.shouldCancel()) {
							val localFile = downloadOneDriveFile(mClient, driveFile, targetFile)
							val updatedCloudFile = FileInfo(
								it.id,
								driveFile.name,
								driveFile.lastModifiedDate,
								driveFile.sha1Hash ?: ""
							)
							SuccessfulDownloadResult(updatedCloudFile, localFile)
						} else
							FailedDownloadResult(it)
					} else
						FailedDownloadResult(it)
				} catch (_: GraphItemNotFoundException) {
					FailedDownloadResult(it)
				}
			}

		fun File.getSha1Hash(): String = getHash("SHA-1").toHashString(40).uppercase()

		private fun downloadOneDriveFile(
			client: OneDriveGraphClient,
			file: GraphDriveItem,
			localFile: File
		): File =
			localFile.also {
				// If we already have the file, we must be downloading cos the database
				// was corrupted. The existing file might be valid.
				val remoteSha1 = file.sha1Hash
				if (!localFile.exists() || remoteSha1 == null || !localFile.getSha1Hash().equals(remoteSha1, ignoreCase = true))
					client.downloadItemContent(file.id, it)
			}
	}

	private fun withMsalApp(onReady: (ISingleAccountPublicClientApplication) -> Unit, onFailure: () -> Unit) {
		cachedMsalApp?.let {
			onReady(it)
			return
		}
		val appContext = parentFragment.context?.applicationContext ?: run {
			onFailure()
			return
		}
		PublicClientApplication.createSingleAccountPublicClientApplication(
			appContext,
			R.raw.msal_config,
			object : IPublicClientApplication.ISingleAccountApplicationCreatedListener {
				override fun onCreated(application: ISingleAccountPublicClientApplication) {
					cachedMsalApp = application
					onReady(application)
				}

				override fun onError(exception: MsalException) {
					Logger.log({ "Failed to initialize MSAL: ${exception.message}" })
					onFailure()
				}
			}
		)
	}

	private fun doOneDriveAction(action: OneDriveAction) =
		withMsalApp(
			onReady = { msalApp ->
				msalApp.getCurrentAccountAsync(object :
					ISingleAccountPublicClientApplication.CurrentAccountCallback {
					override fun onAccountLoaded(activeAccount: IAccount?) =
						handleAccount(msalApp, activeAccount, action)

					override fun onAccountChanged(priorAccount: IAccount?, currentAccount: IAccount?) =
						handleAccount(msalApp, currentAccount, action)

					override fun onError(exception: MsalException) {
						Logger.log({ "Failed to load Microsoft account: ${exception.message}" })
						action.onAuthenticationRequired()
					}
				})
			},
			onFailure = { action.onAuthenticationRequired() }
		)

	private fun handleAccount(
		msalApp: ISingleAccountPublicClientApplication,
		account: IAccount?,
		action: OneDriveAction
	) {
		if (account != null)
			acquireTokenSilently(msalApp, account, action)
		else
			signInInteractively(msalApp, isReauth = false, action = action)
	}

	private fun acquireTokenSilently(
		msalApp: ISingleAccountPublicClientApplication,
		account: IAccount,
		action: OneDriveAction
	) {
		val params = AcquireTokenSilentParameters.Builder()
			.forAccount(account)
			.fromAuthority(account.authority)
			.withScopes(ONEDRIVE_SCOPES)
			.withCallback(object : SilentAuthenticationCallback {
				override fun onSuccess(authenticationResult: IAuthenticationResult) {
					Logger.log("Signed in to OneDrive silently")
					action.onConnected(OneDriveGraphClient(authenticationResult.accessToken))
				}

				override fun onError(exception: MsalException) {
					Logger.log({ "Silent OneDrive sign-in failed: ${exception.message}" })
					if (exception is MsalUiRequiredException)
						signInInteractively(msalApp, isReauth = true, action = action)
					else
						action.onAuthenticationRequired()
				}
			})
			.build()
		msalApp.acquireTokenSilentAsync(params)
	}

	private fun signInInteractively(
		msalApp: ISingleAccountPublicClientApplication,
		isReauth: Boolean,
		action: OneDriveAction
	) {
		val activity = parentFragment.activity ?: run {
			action.onAuthenticationRequired()
			return
		}
		val params = SignInParameters.builder()
			.withActivity(activity)
			.withScopes(ONEDRIVE_SCOPES)
			.withCallback(object : AuthenticationCallback {
				override fun onSuccess(authenticationResult: IAuthenticationResult) {
					Logger.log("Signed in to OneDrive")
					action.onConnected(OneDriveGraphClient(authenticationResult.accessToken))
				}

				override fun onError(exception: MsalException) {
					Logger.log({ "Failed to sign in to OneDrive: ${exception.message}" })
					action.onAuthenticationRequired()
				}

				override fun onCancel() {
					Logger.log("Cancelled OneDrive sign-in")
					action.onAuthenticationRequired()
				}
			})
			.build()
		if (isReauth)
			msalApp.signInAgain(params)
		else
			msalApp.signIn(params)
	}

	private class GetOneDriveRootFolderTask(
		var mClient: OneDriveGraphClient,
		var mRootPathSource: PublishSubject<FolderInfo>
	) : CoroutineTask<Unit, Unit, FolderInfo> {
		override val coroutineContext: CoroutineContext
			get() = Dispatchers.IO

		override fun onPreExecute() {
			// Do nothing.
		}

		override fun onPostExecute(result: FolderInfo) = mRootPathSource.onNext(result)

		override fun onProgressUpdate(progress: Unit) {
			// Do nothing.
		}

		override fun onError(t: Throwable) = mRootPathSource.onError(t)

		override fun doInBackground(params: Unit, progressUpdater: suspend (Unit) -> Unit): FolderInfo =
			FolderInfo(mClient.getRootFolderId(), ONEDRIVE_ROOT_PATH, ONEDRIVE_ROOT_PATH)
	}

	override fun getRootPath(listener: StorageListener, rootPathSource: PublishSubject<FolderInfo>) =
		doOneDriveAction(object : OneDriveAction {
			override fun onConnected(client: OneDriveGraphClient) {
				GetOneDriveRootFolderTask(client, rootPathSource).execute(Unit)
			}

			override fun onAuthenticationRequired() =
				rootPathSource.onError(StorageException(BeatPrompter.appResources.getString(R.string.could_not_find_cloud_root_error)))
		})

	override fun downloadFiles(
		filesToRefresh: List<FileInfo>,
		storageListener: StorageListener,
		itemSource: PublishSubject<DownloadResult>,
		messageSource: PublishSubject<String>
	) =
		doOneDriveAction(object : OneDriveAction {
			override fun onConnected(client: OneDriveGraphClient) {
				try {
					DownloadOneDriveFilesTask(
						client,
						storageListener,
						itemSource,
						messageSource,
						filesToRefresh,
						cacheFolder
					).execute(Unit)
				} catch (e: Exception) {
					itemSource.onError(e)
				}
			}

			override fun onAuthenticationRequired() = itemSource.onError(
				StorageException(
					BeatPrompter.appResources.getString(
						R.string.storage_authentication_required
					)
				)
			)
		})

	public override fun readFolderContents(
		folder: FolderInfo,
		listener: StorageListener,
		itemSource: PublishSubject<ItemInfo>,
		messageSource: PublishSubject<String>,
		recurseSubFolders: Boolean
	) =
		doOneDriveAction(object : OneDriveAction {
			override fun onConnected(client: OneDriveGraphClient) {
				GetOneDriveFolderContentsTask(
					client,
					this@OneDriveStorage,
					folder,
					listener,
					itemSource,
					messageSource,
					recurseSubFolders
				).execute(Unit)
			}

			override fun onAuthenticationRequired() = itemSource.onError(
				StorageException(
					BeatPrompter.appResources.getString(
						R.string.storage_authentication_required
					)
				)
			)
		})

	companion object {
		const val ONEDRIVE_CACHE_FOLDER_NAME = "onedrive"
		private const val ONEDRIVE_ROOT_PATH = "/"
		private val ONEDRIVE_SCOPES = listOf("Files.Read")
		@Volatile
		private var cachedMsalApp: ISingleAccountPublicClientApplication? = null
	}
}
