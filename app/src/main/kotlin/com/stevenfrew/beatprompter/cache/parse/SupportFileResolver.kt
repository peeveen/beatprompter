package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.cache.AudioFile
import com.stevenfrew.beatprompter.cache.DrumKitFile
import com.stevenfrew.beatprompter.cache.DrumPatternFile
import com.stevenfrew.beatprompter.cache.ImageFile

interface SupportFileResolver {
	fun getMappedAudioFiles(filename: String): List<AudioFile>
	fun getMappedImageFiles(filename: String): List<ImageFile>
	fun getDrumPatternFile(name: String): DrumPatternFile? = null
	fun getDrumKitFile(name: String): DrumKitFile? = null
}
