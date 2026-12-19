package com.stevenfrew.beatprompter.ui.pref

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.preference.DialogPreference

abstract class BasePreferenceDialogFragment : DialogFragment() {
	private var whichButtonClicked = DialogInterface.BUTTON_NEGATIVE

	protected val preference: DialogPreference by lazy {
		val key = requireArguments().getString(ARG_KEY)!!
		(parentFragment as DialogPreference.TargetFragment).findPreference(key)!!
	}

	override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
		whichButtonClicked = DialogInterface.BUTTON_NEGATIVE
		val pref = preference
		val builder = AlertDialog.Builder(requireContext())
			.setTitle(pref.dialogTitle ?: pref.title)
			.setIcon(pref.dialogIcon)
			.setPositiveButton(pref.positiveButtonText ?: getString(android.R.string.ok)) { _, which ->
				whichButtonClicked = which
			}
			.setNegativeButton(pref.negativeButtonText ?: getString(android.R.string.cancel)) { _, which ->
				whichButtonClicked = which
			}

		if (pref.dialogLayoutResource != 0) {
			val contentView = LayoutInflater.from(builder.context)
				.inflate(pref.dialogLayoutResource, null)
			bindDialogMessage(contentView, pref.dialogMessage)
			onBindDialogView(contentView, savedInstanceState)
			builder.setView(contentView)
		} else
			builder.setMessage(pref.dialogMessage)

		return builder.create()
	}

	private fun bindDialogMessage(view: View, message: CharSequence?) {
		val messageView = view.findViewById<TextView>(android.R.id.message) ?: return
		if (!message.isNullOrEmpty()) {
			messageView.text = message
			messageView.visibility = View.VISIBLE
		} else
			messageView.visibility = View.GONE
	}

	override fun onDismiss(dialog: DialogInterface) {
		super.onDismiss(dialog)
		onDialogClosed(whichButtonClicked == DialogInterface.BUTTON_POSITIVE)
	}

	protected abstract fun onBindDialogView(view: View, savedInstanceState: Bundle?)

	protected abstract fun onDialogClosed(positiveResult: Boolean)

	companion object {
		const val ARG_KEY = "key"

		fun <T : BasePreferenceDialogFragment> T.withPreferenceKey(key: String?): T = apply {
			arguments = Bundle(1).apply { putString(ARG_KEY, key) }
		}
	}
}
