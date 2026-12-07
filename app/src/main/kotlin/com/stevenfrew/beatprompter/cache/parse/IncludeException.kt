package com.stevenfrew.beatprompter.cache.parse

sealed class IncludeException(val fragmentName: String, message: String) : Exception(message)

class CircularIncludeException(fragmentName: String) :
	IncludeException(fragmentName, "Circular include detected for fragment '$fragmentName'")

class FragmentNotFoundException(fragmentName: String) :
	IncludeException(fragmentName, "Fragment '$fragmentName' was not found")
