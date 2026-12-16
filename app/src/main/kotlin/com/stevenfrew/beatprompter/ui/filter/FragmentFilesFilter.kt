package com.stevenfrew.beatprompter.ui.filter

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R

class FragmentFilesFilter(override val hasErrors: Boolean = false) :
	Filter(BeatPrompter.appResources.getString(R.string.fragment_files), false) {
	override fun equals(other: Any?): Boolean = other is FragmentFilesFilter
	override fun hashCode(): Int = javaClass.hashCode()
}
