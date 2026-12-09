package com.stevenfrew.beatprompter.cache

/**
 * Represents a line of text along with its original source file name and 1-based line number.
 */
data class SourceLine(
	val text: String,
	val lineNumber: Int,
	val sourceFile: String? = null
)
