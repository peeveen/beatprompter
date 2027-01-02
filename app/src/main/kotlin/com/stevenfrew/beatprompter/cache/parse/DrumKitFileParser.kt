package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.DrumKitFile
import com.stevenfrew.beatprompter.cache.parse.tag.drums.DrumKitTag
import com.stevenfrew.beatprompter.cache.parse.tag.drums.DrumPieceTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.DirectiveFinder
import com.stevenfrew.beatprompter.drums.DrumKit
import com.stevenfrew.beatprompter.drums.DrumKitPiece

/**
 * Parses a drum kit text file containing `{drum_kit:...}` and `{piece:...}` tags into a [DrumKitFile].
 */
@ParseTags(
	DrumKitTag::class,
	DrumPieceTag::class
)
class DrumKitFileParser(private val cachedCloudFile: CachedFile) :
	TextContentParser<DrumKitFile>(cachedCloudFile, true, false, false, DirectiveFinder) {
	private var kitName: String? = null
	private var kitLineNumber: Int = 1
	private val pieces = LinkedHashMap<String, DrumKitPiece>()

	override fun parseLine(line: TextContentLine<DrumKitFile>): Boolean {
		line.tags.asSequence().apply {
			filterIsInstance<DrumKitTag>()
				.firstOrNull()
				?.also {
					kitName = it.kitName
					kitLineNumber = it.lineNumber
				}

			filterIsInstance<DrumPieceTag>()
				.firstOrNull()
				?.also {
					if (kitName == null)
						addError(ContentParsingError(it, R.string.drum_kit_no_name_defined))
					else if (pieces.containsKey(it.piece.normalizedName))
						addError(ContentParsingError(it, R.string.drum_kit_duplicate_piece, it.piece.name))
					else
						pieces[it.piece.normalizedName] = it.piece
				}
		}
		return true
	}

	override fun getResult(): DrumKitFile {
		val name = kitName
			?: throw InvalidBeatPrompterFileException(R.string.drum_kit_no_name_defined)
		if (pieces.isEmpty())
			addError(ContentParsingError(kitLineNumber, R.string.drum_kit_no_pieces))
		return DrumKitFile(cachedCloudFile, DrumKit(name, pieces.toMap(), kitLineNumber), errors)
	}
}
