package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.cache.SourceLine

sealed class IncludeException(val fragmentName: String, val sourceLine: SourceLine?, message: String) : Exception(message)

class CircularIncludeException(fragmentName: String, sourceLine: SourceLine? = null) :
	IncludeException(fragmentName, sourceLine, "Circular include detected for fragment '$fragmentName'")

class FragmentNotFoundException(fragmentName: String, sourceLine: SourceLine? = null) :
	IncludeException(fragmentName, sourceLine, "Fragment '$fragmentName' was not found")

class InlineIncludeException(fragmentName: String, sourceLine: SourceLine? = null) :
	IncludeException(fragmentName, sourceLine, "{include} tag must be on its own line")
