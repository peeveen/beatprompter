package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.cache.SourceLine

class CircularIncludeException(fragmentName: String, sourceLine: SourceLine? = null) :
	IncludeException(fragmentName, sourceLine, "Circular include detected for fragment '$fragmentName'")
