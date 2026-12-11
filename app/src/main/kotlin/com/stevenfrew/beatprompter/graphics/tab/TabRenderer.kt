package com.stevenfrew.beatprompter.graphics.tab

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.cache.parse.tab.Tab
import com.stevenfrew.beatprompter.cache.parse.tab.TabNote
import com.stevenfrew.beatprompter.cache.parse.tab.TabTechnique
import com.stevenfrew.beatprompter.cache.parse.tag.song.TabMode
import com.stevenfrew.beatprompter.graphics.Rect
import kotlin.math.max

object TabRenderer {
	fun getTabDimensions(tab: Tab, screenSize: Rect): Rect {
		val fontScaling = BeatPrompter.platformUtils.fontManager.fontScaling
		val rawTextSize = BeatPrompter.preferences.tabTextSize.toFloat() * fontScaling
		val numStrings = (tab.maxStringIndex - tab.minStringIndex + 1).coerceAtLeast(1)
		val stringSpacing = rawTextSize * 1.8f
		val rawHeight = ((numStrings - 1) * stringSpacing + rawTextSize * 3.0f).toInt().coerceAtLeast(100)
		val maxAllowedHeight = (screenSize.height - 40).coerceAtLeast(80)
		val finalHeight = if (rawHeight > maxAllowedHeight) maxAllowedHeight else rawHeight

		val isFullWidth = BeatPrompter.preferences.fullWidthTabs
		val finalWidth = if (isFullWidth) {
			screenSize.width
		} else {
			calculateCompactWidth(tab, screenSize.width, rawTextSize)
		}
		return Rect(0, 0, finalWidth, finalHeight)
	}

	private fun calculateCompactWidth(tab: Tab, maxScreenWidth: Int, tabTextSize: Float): Int {
		val maxLabelWidth = tab.stringNames.maxOfOrNull { (it.length * tabTextSize * 0.6f) } ?: (tabTextSize * 1.2f)
		val hasOpenNotes = tab.notes.any { it.fret == 0 }
		val openNoteOffset = if (hasOpenNotes) tabTextSize * 0.75f else 0f
		val marginX = maxLabelWidth + openNoteOffset + 15f
		val numFrets = (tab.maxFret - tab.minFret + 1).coerceAtLeast(1)

		val usableWidth = if (tab.mode == TabMode.Animated) {
			val minFretWidth = tabTextSize * 2.2f
			numFrets * minFretWidth
		} else {
			val minCol = tab.notes.minOfOrNull { it.columnIndex } ?: 0
			val maxCol = tab.notes.maxOfOrNull { it.columnIndex } ?: 1
			val colSpan = max(1, maxCol - minCol + 1)
			colSpan * (tabTextSize * 0.65f)
		}

		return (marginX + usableWidth + 20f).toInt().coerceAtMost(maxScreenWidth)
	}

	fun renderTab(
		tab: Tab,
		canvas: Canvas,
		paint: Paint,
		width: Int,
		height: Int,
		time: Long
	) {
		val textColor = BeatPrompter.preferences.lyricColor
		paint.isAntiAlias = true

		val fontScaling = BeatPrompter.platformUtils.fontManager.fontScaling
		val rawTextSize = BeatPrompter.preferences.tabTextSize.toFloat() * fontScaling
		val numStrings = (tab.maxStringIndex - tab.minStringIndex + 1).coerceAtLeast(1)
		val rawHeight = (numStrings - 1) * (rawTextSize * 1.8f) + rawTextSize * 3.0f
		val scale = if (rawHeight > height && rawHeight > 0f) (height.toFloat() / rawHeight) else 1.0f
		val tabTextSize = (rawTextSize * scale).coerceAtLeast(14f)

		if (tab.mode == TabMode.Static) {
			renderStaticTab(tab, canvas, paint, width, height, textColor, tabTextSize)
		} else {
			renderAnimatedTab(tab, canvas, paint, width, height, textColor, time, tabTextSize)
		}
	}

	private fun renderStaticTab(
		tab: Tab,
		canvas: Canvas,
		paint: Paint,
		width: Int,
		height: Int,
		textColor: Int,
		tabTextSize: Float
	) {
		canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
		paint.color = textColor
		paint.textSize = tabTextSize
		paint.typeface = Typeface.MONOSPACE

		val numStrings = (tab.maxStringIndex - tab.minStringIndex + 1).coerceAtLeast(1)

		val maxLabelWidth = tab.stringNames.maxOfOrNull { paint.measureText(it) } ?: paint.measureText("E")
		val marginX = maxLabelWidth + 15f
		val isFullWidth = BeatPrompter.preferences.fullWidthTabs
		val minCol = tab.notes.minOfOrNull { it.columnIndex } ?: 0
		val maxCol = tab.notes.maxOfOrNull { it.columnIndex } ?: 1
		val colSpan = max(1, maxCol - minCol)

		val usableWidth = if (isFullWidth) {
			width - marginX - 30f
		} else {
			((colSpan + 1) * (tabTextSize * 0.65f)).coerceAtMost(width - marginX - 20f)
		}

		val topPadding = tabTextSize * 1.2f
		val stringSpacing = if (numStrings > 1) (height - topPadding - tabTextSize * 1.0f) / (numStrings - 1) else height / 2f

		// Draw string labels & lines
		for (s in 0 until numStrings) {
			val stringIdx = tab.minStringIndex + s
			val y = topPadding + (s * stringSpacing)
			val label = tab.stringNames.getOrNull(stringIdx)?.takeIf { it.isNotBlank() } ?: "${stringIdx + 1}"

			paint.style = Paint.Style.FILL
			canvas.drawText(label, 10f, y + (tabTextSize * 0.3f), paint)

			paint.style = Paint.Style.STROKE
			paint.strokeWidth = 2f
			canvas.drawLine(marginX, y, marginX + usableWidth, y, paint)
		}

		if (tab.notes.isEmpty()) return

		// Draw notes per string
		paint.style = Paint.Style.FILL
		paint.textSize = tabTextSize * 0.85f
		val dashWidth = if (isFullWidth) {
			usableWidth / max(1, maxCol - minCol + 1).toFloat()
		} else {
			tabTextSize * 0.65f
		}

		for (s in 0 until numStrings) {
			val stringIdx = tab.minStringIndex + s
			val y = topPadding + (s * stringSpacing)
			val stringNotes = tab.notes.filter { it.stringIndex == stringIdx }.sortedBy { it.columnIndex }
			var currentX = marginX

			for (k in stringNotes.indices) {
				val note = stringNotes[k]
				val noteText = note.fretText
				val techStr = when (val t = note.technique) {
					is TabTechnique.HammerOn -> "h"
					is TabTechnique.PullOff -> "p"
					is TabTechnique.Slide -> (if (t.isUp) "/" else "\\") + (t.targetFret?.toString() ?: "")
					is TabTechnique.Bend -> "b" + (t.targetFret?.toString() ?: "") + (if (t.releaseFret != null) "r" + (if (t.releaseFret != note.fret) t.releaseFret else "") else "")
					else -> ""
				}
				val fullText = noteText + techStr
				val textWidth = paint.measureText(fullText)

				val prevEndCol = if (k == 0) minCol else {
					val prev = stringNotes[k - 1]
					val prevTechStr = when (val t = prev.technique) {
						is TabTechnique.HammerOn -> "h"
						is TabTechnique.PullOff -> "p"
						is TabTechnique.Slide -> (if (t.isUp) "/" else "\\") + (t.targetFret?.toString() ?: "")
						is TabTechnique.Bend -> "b" + (t.targetFret?.toString() ?: "") + (if (t.releaseFret != null) "r${t.releaseFret}" else "")
						else -> ""
					}
					prev.columnIndex + (prev.fretText + prevTechStr).length
				}

				val gapDashes = (note.columnIndex - prevEndCol).coerceAtLeast(0)
				val x = if (k == 0) {
					marginX + (gapDashes * dashWidth)
				} else {
					currentX + (gapDashes * dashWidth)
				}

				// Clear string line behind full text
				paint.color = Color.BLACK
				canvas.drawRect(x - 2f, y - (tabTextSize * 0.45f), x + textWidth + 2f, y + (tabTextSize * 0.45f), paint)

				paint.color = textColor
				canvas.drawText(fullText, x, y + (tabTextSize * 0.3f), paint)

				currentX = x + textWidth
			}
		}
	}

	private fun renderAnimatedTab(
		tab: Tab,
		canvas: Canvas,
		paint: Paint,
		width: Int,
		height: Int,
		textColor: Int,
		time: Long,
		tabTextSize: Float
	) {
		canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
		paint.color = textColor
		paint.textSize = tabTextSize * 0.85f
		paint.typeface = Typeface.DEFAULT_BOLD

		val numStrings = (tab.maxStringIndex - tab.minStringIndex + 1).coerceAtLeast(1)
		val numFrets = (tab.maxFret - tab.minFret + 1).coerceAtLeast(1)

		val maxLabelWidth = tab.stringNames.maxOfOrNull { paint.measureText(it) } ?: paint.measureText("E")
		val hasOpenNotes = tab.notes.any { it.fret == 0 }
		val openNoteOffset = if (hasOpenNotes) tabTextSize * 0.75f else 0f
		val marginX = maxLabelWidth + openNoteOffset + 15f
		val isFullWidth = BeatPrompter.preferences.fullWidthTabs
		val usableWidth = if (isFullWidth) {
			width - marginX - 30f
		} else {
			(numFrets * (tabTextSize * 2.2f)).coerceAtMost(width - marginX - 20f)
		}

		val topPadding = tabTextSize * 1.2f
		val stringSpacing = if (numStrings > 1) (height - topPadding - tabTextSize * 1.4f) / (numStrings - 1) else height / 2f
		val fretSpacing = usableWidth / numFrets.toFloat()

		if (tab.notes.isEmpty()) return

		// Group notes by column index to handle simultaneous notes (chords / dyads)
		val noteColumns = tab.notes.groupBy { it.columnIndex }.values.toList()
		val totalSteps = noteColumns.size
		val millisPerStep = tab.stepDelayMillis
		val pauseAtEnd = millisPerStep * 2L
		val totalCycleTime = (totalSteps * millisPerStep) + pauseAtEnd
		val cycleTime = time % totalCycleTime

		val activeStep = if (cycleTime >= totalSteps * millisPerStep) {
			totalSteps - 1
		} else {
			(cycleTime / millisPerStep).toInt().coerceIn(0, totalSteps - 1)
		}

		val noteProgress = ((cycleTime % millisPerStep).toFloat() / millisPerStep.toFloat()).coerceIn(0f, 1f)
		val activeNotes = noteColumns.getOrNull(activeStep) ?: emptyList()

		// Draw Fretboard Grid
		paint.style = Paint.Style.STROKE
		paint.strokeWidth = 2f

		// Horizontal strings
		for (s in 0 until numStrings) {
			val stringIdx = tab.minStringIndex + s
			val y = topPadding + (s * stringSpacing)
			val label = tab.stringNames.getOrNull(stringIdx)?.takeIf { it.isNotBlank() } ?: "${stringIdx + 1}"

			paint.style = Paint.Style.FILL
			canvas.drawText(label, 10f, y + (tabTextSize * 0.3f), paint)

			paint.style = Paint.Style.STROKE
			paint.strokeWidth = 2f + (s * 0.5f)

			val activeBend = activeNotes.firstOrNull { it.stringIndex == stringIdx && it.technique is TabTechnique.Bend }
			if (activeBend != null) {
				val bend = activeBend.technique as TabTechnique.Bend
				val hasRelease = bend.releaseFret != null
				val bendOffsetY = if (hasRelease) {
					if (noteProgress < 0.5f) {
						15f * (noteProgress * 2.0f)
					} else {
						15f * (1.0f - (noteProgress - 0.5f) * 2.0f)
					}
				} else {
					15f * noteProgress
				}

				if (bendOffsetY > 0f) {
					val bendFretX = if (activeBend.fret == 0) {
						marginX
					} else {
						val relFret = (activeBend.fret - tab.minFret).coerceAtLeast(0)
						marginX + (relFret * fretSpacing) + (fretSpacing / 2f)
					}
					val flexWidth = (fretSpacing * 1.5f).coerceAtLeast(40f)
					val startX = (bendFretX - flexWidth).coerceAtLeast(marginX)
					val endX = (bendFretX + flexWidth).coerceAtMost(marginX + usableWidth)

					val path = android.graphics.Path()
					path.moveTo(marginX, y)
					path.lineTo(startX, y)
					path.quadTo(bendFretX, y - bendOffsetY, endX, y)
					path.lineTo(marginX + usableWidth, y)
					canvas.drawPath(path, paint)
				} else {
					canvas.drawLine(marginX, y, marginX + usableWidth, y, paint)
				}
			} else {
				canvas.drawLine(marginX, y, marginX + usableWidth, y, paint)
			}
		}

		// Vertical frets
		paint.strokeWidth = 3f
		val topY = if (numStrings > 1) topPadding else topPadding - (tabTextSize * 0.7f)
		val bottomY = if (numStrings > 1) topPadding + ((numStrings - 1) * stringSpacing) else topPadding + (tabTextSize * 0.7f)

		for (f in 0..numFrets) {
			val x = marginX + (f * fretSpacing)
			canvas.drawLine(x, topY, x, bottomY, paint)

			if (f < numFrets) {
				val fretNum = tab.minFret + f
				paint.style = Paint.Style.FILL
				paint.textSize = tabTextSize * 0.65f
				val fNumText = "$fretNum"
				val fNumWidth = paint.measureText(fNumText)
				val fretTextY = if (numStrings > 1) height - 8f else (bottomY + tabTextSize * 0.65f).coerceAtMost(height - 4f)
				canvas.drawText(fNumText, x + (fretSpacing / 2f) - (fNumWidth / 2f), fretTextY, paint)
				paint.style = Paint.Style.STROKE
			}
		}

		// Group notes by unique fretboard position (stringIndex, fret) so each position is drawn ONCE per frame
		val uniquePositions = tab.notes.flatMap { note ->
			val targetF = when (val t = note.technique) {
				is TabTechnique.Slide -> t.targetFret
				is TabTechnique.Bend -> t.targetFret
				else -> null
			}
			if (targetF != null) {
				listOf(note, TabNote(note.stringIndex, targetF, "$targetF", note.columnIndex, TabTechnique.None))
			} else {
				listOf(note)
			}
		}.distinctBy { it.stringIndex to it.fret }
		val firstNotes = noteColumns.firstOrNull() ?: emptyList()
		val prevStepIndex = activeStep - 1
		val prevNotes = if (prevStepIndex >= 0) noteColumns.getOrNull(prevStepIndex) ?: emptyList() else emptyList()
		val prevActiveNotePositions = prevNotes.map { prevNote ->
			val effectiveFret = when (val t = prevNote.technique) {
				is TabTechnique.Slide -> t.targetFret ?: prevNote.fret
				is TabTechnique.Bend -> t.targetFret ?: prevNote.fret
				else -> prevNote.fret
			}
			prevNote.stringIndex to effectiveFret
		}.toSet()

		// Pass 1: Draw all static notes on the fretboard (STILL at their exact fretboard positions)
		for (posNote in uniquePositions) {
			val relString = posNote.stringIndex - tab.minStringIndex
			val baseStringY = topPadding + (relString * stringSpacing)
			val baseNoteX = if (posNote.fret == 0) {
				marginX
			} else {
				val relFret = (posNote.fret - tab.minFret).coerceAtLeast(0)
				marginX + (relFret * fretSpacing) + (fretSpacing / 2f)
			}

			val isFirstStep = firstNotes.any { it.stringIndex == posNote.stringIndex && it.fret == posNote.fret }
			val noteColor = if (isFirstStep) BeatPrompter.preferences.tabFirstNoteColor else textColor

			val fretText = posNote.fretText
			val isTwoDigits = fretText.length > 1
			val textSizeToUse = if (isTwoDigits) tabTextSize * 0.55f else tabTextSize * 0.65f

			paint.textSize = textSizeToUse
			val textW = paint.measureText(fretText)
			val minRadius = max(textW * 0.75f, textSizeToUse * 0.75f)
			val radius = max(minRadius, tabTextSize * 0.55f)

			paint.style = Paint.Style.FILL
			paint.color = noteColor
			paint.alpha = if (isFirstStep) 255 else 120

			canvas.drawCircle(baseNoteX, baseStringY, radius, paint)

			paint.color = Color.BLACK
			paint.alpha = 255
			canvas.drawText(fretText, baseNoteX - (textW / 2f), baseStringY + (textSizeToUse * 0.35f), paint)
		}

		// Pass 2: Draw the active "current note" marker(s) animating across the fretboard
		for (activeNote in activeNotes) {
			val wasActiveInPrevStep = prevActiveNotePositions.contains(activeNote.stringIndex to activeNote.fret)

			// If this note is played in consecutive steps (repeated note), briefly flicker to unplayed for the first 15% of the step duration
			if (wasActiveInPrevStep && noteProgress < 0.15f) {
				continue
			}

			val relString = activeNote.stringIndex - tab.minStringIndex
			val baseStringY = topPadding + (relString * stringSpacing)
			val baseNoteX = if (activeNote.fret == 0) {
				marginX
			} else {
				val relFret = (activeNote.fret - tab.minFret).coerceAtLeast(0)
				marginX + (relFret * fretSpacing) + (fretSpacing / 2f)
			}

			var noteX = baseNoteX
			var noteY = baseStringY

			// Handle slide animation
			if (activeNote.technique is TabTechnique.Slide) {
				val slide = activeNote.technique
				val targetF = slide.targetFret ?: (activeNote.fret + if (slide.isUp) 3 else -3)
				val targetX = if (targetF == 0) {
					marginX
				} else {
					val targetRelFret = (targetF - tab.minFret).coerceIn(0, numFrets - 1)
					marginX + (targetRelFret * fretSpacing) + (fretSpacing / 2f)
				}
				noteX = baseNoteX + ((targetX - baseNoteX) * noteProgress)
			}

			// Handle bend & release animation
			if (activeNote.technique is TabTechnique.Bend) {
				val bend = activeNote.technique
				val hasRelease = bend.releaseFret != null
				val offsetY = if (hasRelease) {
					if (noteProgress < 0.5f) {
						15f * (noteProgress * 2.0f)
					} else {
						15f * (1.0f - (noteProgress - 0.5f) * 2.0f)
					}
				} else {
					15f * noteProgress
				}
				noteY = baseStringY - offsetY
			}

			val fretText = activeNote.fretText
			val isTwoDigits = fretText.length > 1
			val textSizeToUse = if (isTwoDigits) tabTextSize * 0.65f else tabTextSize * 0.75f

			paint.textSize = textSizeToUse
			val textW = paint.measureText(fretText)
			val minRadius = max(textW * 0.75f, textSizeToUse * 0.75f)
			val radius = max(minRadius * 1.15f, tabTextSize * 0.7f)

			paint.style = Paint.Style.FILL
			paint.color = BeatPrompter.preferences.tabActiveNoteColor
			paint.alpha = 255

			canvas.drawCircle(noteX, noteY, radius, paint)

			paint.color = Color.BLACK
			paint.alpha = 255
			canvas.drawText(fretText, noteX - (textW / 2f), noteY + (textSizeToUse * 0.35f), paint)
		}
	}
}
