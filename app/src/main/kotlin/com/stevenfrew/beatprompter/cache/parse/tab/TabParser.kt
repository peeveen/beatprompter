package com.stevenfrew.beatprompter.cache.parse.tab

import com.stevenfrew.beatprompter.cache.parse.tag.song.TabMode

sealed class TabTechnique {
	object None : TabTechnique()
	object HammerOn : TabTechnique()
	object PullOff : TabTechnique()
	data class Slide(val targetFret: Int?, val isUp: Boolean) : TabTechnique()
	data class Bend(val targetFret: Int?, val releaseFret: Int?) : TabTechnique()
}

data class TabNote(
	val stringIndex: Int,
	val fret: Int,
	val fretText: String,
	val columnIndex: Int,
	val technique: TabTechnique = TabTechnique.None
)

data class Tab(
	val mode: TabMode,
	val stringNames: List<String>,
	val notes: List<TabNote>,
	val minFret: Int,
	val maxFret: Int,
	val minStringIndex: Int,
	val maxStringIndex: Int,
	val totalColumns: Int,
	val stepDelayMillis: Long = 400L
)

object TabParser {
	private data class ParsedFret(val fret: Int, val consumedChars: Int)

	private fun parseFretFromColumn(lineStr: String, col: Int): ParsedFret? {
		if (col >= lineStr.length) return null
		val ch = lineStr[col]
		return if (ch.isDigit()) {
			var numStr = ""
			var idx = col
			while (idx < lineStr.length && lineStr[idx].isDigit()) {
				numStr += lineStr[idx]
				idx++
			}
			val f = numStr.toIntOrNull() ?: return null
			ParsedFret(f, idx - col)
		} else if (ch in 'A'..'Z') {
			ParsedFret(ch - 'A' + 10, 1)
		} else {
			null
		}
	}

	fun parse(rawLines: List<String>, mode: TabMode, stepDelayMillis: Long = 400L): Tab {
		val stringNames = mutableListOf<String>()
		val parsedContentLines = mutableListOf<String>()

		rawLines.filter { it.trim().isNotEmpty() }.forEach { line ->
			val trimmed = line.trim()
			var name = ""
			var content = trimmed

			val match = Regex("""^([a-zA-Z]{1,2})\s*[|:\-]?\s*(.*)$""").find(trimmed)
			if (match != null && match.groupValues[2].isNotBlank()) {
				name = match.groupValues[1]
				content = match.groupValues[2]
			}
			content = content.trimStart { it == '|' || it == ':' || it.isWhitespace() }
			content = content.trimEnd { it == '|' || it == ':' || it.isWhitespace() }
			stringNames.add(name)
			parsedContentLines.add(content)
		}

		val notes = mutableListOf<TabNote>()
		var maxCol = 0

		parsedContentLines.forEachIndexed { stringIdx, lineStr ->
			var col = 0
			while (col < lineStr.length) {
				val ch = lineStr[col]
				val fretData = if (ch.isDigit()) {
					val startCol = col
					var numStr = ""
					while (col < lineStr.length && lineStr[col].isDigit()) {
						numStr += lineStr[col]
						col++
					}
					val fret = numStr.toIntOrNull() ?: 0
					if (fret > 24 && numStr.length > 1) {
						numStr.forEachIndexed { dIdx, digitChar ->
							val dFret = digitChar.toString().toIntOrNull() ?: 0
							notes.add(TabNote(stringIdx, dFret, "$dFret", startCol + dIdx, TabTechnique.None))
							if (startCol + dIdx > maxCol) maxCol = startCol + dIdx
						}
						continue
					}
					Triple(startCol, fret, numStr)
				} else if (ch in 'A'..'Z') {
					val startCol = col
					col++
					Triple(startCol, ch - 'A' + 10, "$ch")
				} else {
					null
				}

				if (fretData != null) {
					val (startCol, fret, fretText) = fretData
					var technique: TabTechnique = TabTechnique.None

					if (col < lineStr.length) {
						val techChar = lineStr[col]
						when (techChar) {
							'h' -> {
								technique = TabTechnique.HammerOn
								col++
							}
							'p' -> {
								technique = TabTechnique.PullOff
								col++
							}
							'/', '\\' -> {
								val isUp = techChar == '/'
								col++
								val target = parseFretFromColumn(lineStr, col)
								if (target != null) {
									col += target.consumedChars
								}
								technique = TabTechnique.Slide(target?.fret, isUp)
							}
							'b' -> {
								col++
								val target = parseFretFromColumn(lineStr, col)
								if (target != null) {
									col += target.consumedChars
								}
								var releaseFret: Int? = null
								if (col < lineStr.length && lineStr[col] == 'r') {
									col++
									val rTarget = parseFretFromColumn(lineStr, col)
									if (rTarget != null) {
										col += rTarget.consumedChars
										releaseFret = rTarget.fret
									}
								}
								technique = TabTechnique.Bend(target?.fret, releaseFret)
							}
							'r' -> {
								col++
								val rTarget = parseFretFromColumn(lineStr, col)
								var releaseFret: Int? = null
								if (rTarget != null) {
									col += rTarget.consumedChars
									releaseFret = rTarget.fret
								}
								technique = TabTechnique.Bend(null, releaseFret)
							}
						}
					}
					notes.add(TabNote(stringIdx, fret, fretText, startCol, technique))
					if (startCol > maxCol) maxCol = startCol
				} else {
					col++
				}
			}
		}

		val sortedNotes = notes.sortedWith(compareBy({ it.columnIndex }, { it.stringIndex }))

		val frets = sortedNotes.map { it.fret }
		val minF = if (frets.isEmpty()) 1 else frets.minOrNull() ?: 1
		val maxF = if (frets.isEmpty()) 12 else frets.maxOrNull() ?: 12
		val minFretToUse = if (minF == 0) 1 else minF

		val stringIndices = if (sortedNotes.isEmpty()) stringNames.indices.toList() else sortedNotes.map { it.stringIndex }
		val minS = stringIndices.minOrNull() ?: 0
		val maxS = stringIndices.maxOrNull() ?: (stringNames.size - 1).coerceAtLeast(0)

		return Tab(
			mode,
			stringNames,
			sortedNotes,
			minFret = minFretToUse,
			maxFret = maxF,
			minStringIndex = minS,
			maxStringIndex = maxS,
			totalColumns = maxCol + 1,
			stepDelayMillis = stepDelayMillis
		)
	}
}
