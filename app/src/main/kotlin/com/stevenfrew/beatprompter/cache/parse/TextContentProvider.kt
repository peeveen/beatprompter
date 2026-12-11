package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.cache.SourceLine

interface TextContentProvider {
	fun getContent(): String = getSourceLines().joinToString("\n") { it.text }
	fun getSourceLines(): List<SourceLine> =
		getContent().lines().mapIndexed { idx, line -> SourceLine(line, idx + 1, null) }

	fun getUnexpandedSourceLines(): List<SourceLine> = getSourceLines()
}
