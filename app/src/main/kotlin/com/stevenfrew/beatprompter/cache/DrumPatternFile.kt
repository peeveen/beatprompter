package com.stevenfrew.beatprompter.cache

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.drums.DrumKit
import com.stevenfrew.beatprompter.drums.DrumProgram

/**
 * A cached drum pattern file (`.txt`) containing a parsed [DrumProgram] (patterns, fills, transitions, intro, outro).
 */
@CacheXmlTag("drumpattern")
class DrumPatternFile internal constructor(
	cachedFile: CachedFile,
	val program: DrumProgram,
	errors: List<ContentParsingError>
) : CachedTextFile(cachedFile, errors) {
	val normalizedDrumFileName: String = program.normalizedName

	/**
	 * Returns parse errors together with kit-resolution errors (missing kit or unknown kit piece names).
	 */
	fun getAllErrors(kit: DrumKit?): List<ContentParsingError> {
		val resolutionErrors = mutableListOf<ContentParsingError>()
		if (kit == null)
			resolutionErrors.add(ContentParsingError(1, R.string.drum_file_unknown_kit, program.kitName))
		else {
			val reportedPieces = mutableSetOf<String>()
			program.allSequences.forEach { seq ->
				seq.hits.forEach { hit ->
					if (kit.getPiece(hit.pieceName) == null && reportedPieces.add(hit.normalizedPieceName))
						resolutionErrors.add(
							ContentParsingError(hit.lineNumber, R.string.drum_file_unknown_piece, hit.pieceName)
						)
				}
			}
		}
		return errors + resolutionErrors
	}
}
