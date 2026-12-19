package com.stevenfrew.beatprompter.cache.parse.tag

import com.stevenfrew.beatprompter.BeatPrompter

/**
 * Exception thrown when a crap tag is found.
 */
class MalformedTagException : Exception {
	val blocksAutoSync: Boolean

	internal constructor(resourceId: Int, vararg args: Any)
		: this(BeatPrompter.appResources.getString(resourceId, *args))

	internal constructor(message: String?, blocksAutoSync: Boolean = true) : super(message) {
		this.blocksAutoSync = blocksAutoSync
	}

	internal constructor(ex: Exception, blocksAutoSync: Boolean = true) : super(ex) {
		this.blocksAutoSync = blocksAutoSync
	}
}
