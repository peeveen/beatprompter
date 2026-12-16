package com.stevenfrew.beatprompter.ui.filter

abstract class Filter internal constructor(
	var name: String,
	var canSort: Boolean
) {
	open val hasErrors: Boolean = false
}
