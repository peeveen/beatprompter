package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.cache.SourceLine

sealed class IncludeException(val fragmentName: String, val sourceLine: SourceLine?, message: String) : Exception(message)
