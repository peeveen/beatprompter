package com.stevenfrew.beatprompter.storage.googledrive

import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest

interface GoogleDriveAuthHost {
	fun launchGoogleDriveAuthorization(
		request: IntentSenderRequest,
		onResult: (ActivityResult) -> Unit
	)
}
