package com.stevenfrew.beatprompter.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.stevenfrew.beatprompter.R

class IndeterminateProgressDialog(
	context: Context,
	title: CharSequence,
	message: CharSequence,
	keepScreenOn: Boolean = false,
	negativeButtonText: CharSequence? = null,
	onNegativeClick: ((IndeterminateProgressDialog) -> Unit)? = null
) {
	private val messageView: TextView
	private val dialog: AlertDialog

	init {
		val builder = AlertDialog.Builder(context)
		val contentView = LayoutInflater.from(builder.context).inflate(R.layout.progress_dialog, null)
		messageView = contentView.findViewById<TextView>(R.id.progressDialogMessage).apply {
			text = message
		}
		builder
			.setTitle(title)
			.setView(contentView)
			.setCancelable(false)
		negativeButtonText?.let { builder.setNegativeButton(it, null) }
		dialog = builder.create().apply {
			if (keepScreenOn)
				window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
			onNegativeClick?.let { listener ->
				setOnShowListener {
					getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener {
						listener(this@IndeterminateProgressDialog)
					}
				}
			}
		}
	}

	fun show() = apply { dialog.show() }

	fun setMessage(message: CharSequence) {
		messageView.text = message
	}

	fun dismiss() {
		try {
			if (dialog.isShowing)
				dialog.dismiss()
		} catch (_: IllegalArgumentException) {
			// Window may already be detached if the activity finished.
		}
	}
}
