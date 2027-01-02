package com.stevenfrew.beatprompter.cache

import android.content.Context
import android.os.Handler
import android.widget.Toast
import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.Logger
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.events.Events
import com.stevenfrew.beatprompter.ui.IndeterminateProgressDialog
import com.stevenfrew.beatprompter.util.CoroutineTask
import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.CoroutineContext

/**
 * Task that regenerates the local XML database by re-parsing all already-cached files without
 * re-downloading anything from cloud storage.
 */
class RebuildDatabaseTask(
	private val context: Context,
	private val handler: Handler,
) : CoroutineTask<Unit, Pair<String?, Boolean>, Boolean> {
	override val coroutineContext: CoroutineContext
		get() = Dispatchers.Main

	private var progressDialog: IndeterminateProgressDialog? = null

	override fun onPreExecute() {
		progressDialog = IndeterminateProgressDialog(
			context = context,
			title = BeatPrompter.appResources.getString(R.string.pref_rebuildDatabase_title),
			message = BeatPrompter.appResources.getString(R.string.rebuildingDatabase),
			keepScreenOn = true
		).show()
	}

	override fun doInBackground(
		params: Unit,
		progressUpdater: suspend (Pair<String?, Boolean>) -> Unit
	): Boolean =
		Cache.readDatabase(
			listener = object : CacheReadListener {
				override fun onItemRead(cachedFile: CachedItem) =
					Cache.cachedCloudItems.add(cachedFile)

				override fun onCacheReadError(t: Throwable) {
					Logger.log("Database rebuild read error: ${t.message}")
				}

				override fun onCacheReadComplete() {
					handler.obtainMessage(
						Events.CACHE_UPDATED,
						Cache.cachedCloudItems
					).sendToTarget()
				}

				override suspend fun onProgressMessageReceived(message: Pair<String?, Boolean>) =
					progressUpdater(message)
			},
			forceRebuild = true
		)

	override fun onProgressUpdate(progress: Pair<String?, Boolean>) {
		progress.first?.let { progressDialog?.setMessage(it) }
	}

	override fun onPostExecute(result: Boolean) {
		closeProgressDialog()
		val msgResId = if (result) R.string.database_regenerated else R.string.no_cached_database
		Toast.makeText(context, msgResId, Toast.LENGTH_LONG).show()
	}

	override fun onError(t: Throwable) {
		Logger.log("Failed to regenerate database: ${t.message}")
		closeProgressDialog()
	}

	private fun closeProgressDialog() = progressDialog?.dismiss() ?: Unit
}
