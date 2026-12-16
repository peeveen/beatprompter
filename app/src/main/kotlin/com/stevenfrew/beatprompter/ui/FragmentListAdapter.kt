package com.stevenfrew.beatprompter.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.TextView
import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.FragmentFile
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError

class FragmentListAdapter(
	private val values: List<FragmentFile>,
	context: Context,
	private val getErrors: (FragmentFile) -> List<ContentParsingError>
) :
	ArrayAdapter<FragmentFile>(context, -1, values) {
	private val layoutId =
		if (BeatPrompter.preferences.largePrint)
			R.layout.fragment_list_item_large
		else
			R.layout.fragment_list_item
	private val inflater = context
		.getSystemService(Context.LAYOUT_INFLATER_SERVICE) as LayoutInflater

	override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
		(convertView ?: inflater.inflate(layoutId, parent, false)).also {
			val titleView = it.findViewById<TextView>(R.id.fragment_file_name)
			val errorIcon = it.findViewById<ImageView>(R.id.erroricon)
			val fragmentFile = values[position]
			errorIcon.visibility = if (getErrors(fragmentFile).isEmpty()) View.GONE else View.VISIBLE
			titleView.text = fragmentFile.fragmentName
		}
}
