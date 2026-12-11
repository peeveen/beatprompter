package com.stevenfrew.beatprompter.comm

interface Communicator {
	fun close()
	val name: String
	val type: CommunicationType
	val deviceNames: Set<String>
		get() = setOf(name)
}
