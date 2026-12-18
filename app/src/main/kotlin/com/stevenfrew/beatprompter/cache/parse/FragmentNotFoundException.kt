package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.cache.SourceLine

class FragmentNotFoundException(fragmentName: String, sourceLine: SourceLine? = null) :
	IncludeException(fragmentName, sourceLine, "Fragment '$fragmentName' was not found")
