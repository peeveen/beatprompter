package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.cache.SourceLine

class InlineIncludeException(fragmentName: String, sourceLine: SourceLine? = null) :
	IncludeException(fragmentName, sourceLine, "{include} tag must be on its own line")
