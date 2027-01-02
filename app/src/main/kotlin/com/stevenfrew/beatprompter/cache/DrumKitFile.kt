package com.stevenfrew.beatprompter.cache

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.cache.parse.SupportFileResolver
import com.stevenfrew.beatprompter.drums.DrumKit

/**
 * A cached drum kit definition file (`.txt`) describing the named kit pieces and their sample files.
 */
@CacheXmlTag("drumkit")
class DrumKitFile internal constructor(
	cachedFile: CachedFile,
	val kit: DrumKit,
	errors: List<ContentParsingError>
) : CachedTextFile(cachedFile, errors) {
	val normalizedKitName: String = kit.normalizedName

	/**
	 * Returns parse errors together with sample-resolution errors (missing or ambiguous audio files).
	 */
	fun getAllErrors(supportFileResolver: SupportFileResolver): List<ContentParsingError> =
		errors + kit.pieces.values.mapNotNull { piece ->
			val matches = supportFileResolver.getMappedAudioFiles(piece.normalizedAudioFilename)
			when {
				matches.isEmpty() || !matches.first().file.exists() ->
					ContentParsingError(piece.lineNumber, R.string.drum_kit_missing_sample, piece.audioFilename)
				matches.size > 1 ->
					ContentParsingError(piece.lineNumber, R.string.multipleFilenameMatches, piece.audioFilename)
				else -> null
			}
		}
}
