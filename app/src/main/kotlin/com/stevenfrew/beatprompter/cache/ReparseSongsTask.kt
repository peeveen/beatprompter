package com.stevenfrew.beatprompter.cache

import android.app.Activity
import android.app.ProgressDialog
import android.content.Context
import android.os.Handler
import android.view.WindowManager
import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.Logger
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.events.Events
import com.stevenfrew.beatprompter.util.CoroutineTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.coroutines.CoroutineContext

/**
 * Task that re-parses all cached song files and updates the song database.
 */
class ReparseSongsTask(
	private val context: Context,
	private val handler: Handler
) : CoroutineTask<Unit, String, Unit> {
	override val coroutineContext: CoroutineContext
		get() = Dispatchers.Main

	private var progressDialog: ProgressDialog? = null

	override fun onPreExecute() {
		progressDialog = ProgressDialog(context).apply {
			setTitle(BeatPrompter.appResources.getString(R.string.reparsingSongs))
			setMessage(BeatPrompter.appResources.getString(R.string.rebuildingDatabase))
			setCancelable(false)
			isIndeterminate = true
			setOnDismissListener {
				(context as? Activity)?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
			}
			setOnShowListener {
				(context as? Activity)?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
			}
			show()
		}
	}

	override fun doInBackground(params: Unit, progressUpdater: suspend (String) -> Unit) {
		Cache.cachedCloudItems.reparseSongFiles { songFile ->
			runBlocking {
				progressUpdater(
					BeatPrompter.appResources.getString(R.string.reparsingSong, songFile.name)
				)
			}
		}
		runBlocking {
			progressUpdater(BeatPrompter.appResources.getString(R.string.savingDatabase))
		}
		Cache.writeDatabase()
		handler.obtainMessage(Events.CACHE_UPDATED, Cache.cachedCloudItems).sendToTarget()
	}

	override fun onProgressUpdate(progress: String) {
		progressDialog?.setMessage(progress)
	}

	override fun onPostExecute(result: Unit) = closeProgressDialog()

	override fun onError(t: Throwable) {
		Logger.log("Failed to re-parse song files: ${t.message}")
		closeProgressDialog()
	}

	private fun closeProgressDialog() {
		try {
			if (progressDialog?.isShowing == true)
				progressDialog?.dismiss()
		} catch (_: IllegalArgumentException) {
			// Window may already be detached if the activity finished.
		}
	}
}
