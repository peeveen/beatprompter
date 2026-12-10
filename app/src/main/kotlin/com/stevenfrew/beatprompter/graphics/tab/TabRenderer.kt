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
		val width = screenSize.width
		val rawTextSize = BeatPrompter.preferences.tabTextSize.toFloat()
		val numStrings = (tab.maxStringIndex - tab.minStringIndex + 1).coerceAtLeast(1)
		val stringSpacing = rawTextSize * 1.5f
		val rawHeight = ((numStrings - 1) * stringSpacing + rawTextSize * 2.2f).toInt().coerceAtLeast(80)
		val maxAllowedHeight = (screenSize.height - 40).coerceAtLeast(60)
		val finalHeight = if (rawHeight > maxAllowedHeight) maxAllowedHeight else rawHeight
		return Rect(0, 0, width, finalHeight)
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

		val rawTextSize = BeatPrompter.preferences.tabTextSize.toFloat()
		val numStrings = (tab.maxStringIndex - tab.minStringIndex + 1).coerceAtLeast(1)
		val rawHeight = (numStrings - 1) * (rawTextSize * 1.5f) + rawTextSize * 2.2f
		val scale = if (rawHeight > height && rawHeight > 0f) (height.toFloat() / rawHeight) else 1.0f
		val tabTextSize = (rawTextSize * scale).coerceAtLeast(10f)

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
		val marginX = tabTextSize * 2.5f
		val usableWidth = width - marginX - 40f
		val stringSpacing = (height - tabTextSize * 1.5f) / max(1, numStrings)

		// Draw string labels & lines
		for (s in 0 until numStrings) {
			val stringIdx = tab.minStringIndex + s
			val y = (tabTextSize * 1.1f) + (s * stringSpacing)
			val label = tab.stringNames.getOrNull(stringIdx)?.takeIf { it.isNotBlank() } ?: "${stringIdx + 1}"

			paint.style = Paint.Style.FILL
			canvas.drawText(label, 20f, y + (tabTextSize * 0.3f), paint)

			paint.style = Paint.Style.STROKE
			paint.strokeWidth = 2f
			canvas.drawLine(marginX, y, width - 40f, y, paint)
		}

		if (tab.notes.isEmpty()) return

		// Draw notes
		val minCol = tab.notes.minOfOrNull { it.columnIndex } ?: 0
		val maxCol = tab.notes.maxOfOrNull { it.columnIndex } ?: 1
		val colSpan = max(1, maxCol - minCol)

		paint.style = Paint.Style.FILL
		paint.textSize = tabTextSize * 0.9f

		for (note in tab.notes) {
			val relString = note.stringIndex - tab.minStringIndex
			val y = (tabTextSize * 1.1f) + (relString * stringSpacing)
			val relCol = (note.columnIndex - minCol).toFloat() / colSpan.toFloat()
			val x = marginX + 30f + (relCol * (usableWidth - 60f))

			val noteText = "${note.fret}"
			val textWidth = paint.measureText(noteText)

			// Clear string line behind fret text
			paint.color = Color.BLACK
			canvas.drawRect(x - 4f, y - (tabTextSize * 0.45f), x + textWidth + 4f, y + (tabTextSize * 0.45f), paint)

			paint.color = textColor
			canvas.drawText(noteText, x, y + (tabTextSize * 0.3f), paint)

			// Draw technique symbols
			val techStr = when (val t = note.technique) {
				is TabTechnique.HammerOn -> "h"
				is TabTechnique.PullOff -> "p"
				is TabTechnique.Slide -> if (t.isUp) "/" else "\\"
				is TabTechnique.Bend -> "b"
				else -> ""
			}
			if (techStr.isNotEmpty()) {
				paint.textSize = tabTextSize * 0.7f
				canvas.drawText(techStr, x + textWidth + 2f, y - (tabTextSize * 0.35f), paint)
				paint.textSize = tabTextSize * 0.9f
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
		paint.textSize = tabTextSize * 0.9f
		paint.typeface = Typeface.DEFAULT_BOLD

		val numStrings = (tab.maxStringIndex - tab.minStringIndex + 1).coerceAtLeast(1)
		val numFrets = (tab.maxFret - tab.minFret + 1).coerceAtLeast(1)

		val marginX = tabTextSize * 2.5f
		val usableWidth = width - marginX - 40f
		val stringSpacing = (height - tabTextSize * 1.8f) / max(1, numStrings)
		val fretSpacing = usableWidth / numFrets.toFloat()

		// Draw Fretboard Grid
		paint.style = Paint.Style.STROKE
		paint.strokeWidth = 2f

		// Horizontal strings
		for (s in 0 until numStrings) {
			val stringIdx = tab.minStringIndex + s
			val y = (tabTextSize * 1.1f) + (s * stringSpacing)
			val label = tab.stringNames.getOrNull(stringIdx)?.takeIf { it.isNotBlank() } ?: "${stringIdx + 1}"

			paint.style = Paint.Style.FILL
			canvas.drawText(label, 20f, y + (tabTextSize * 0.3f), paint)

			paint.style = Paint.Style.STROKE
			paint.strokeWidth = 2f + (s * 0.5f)
			canvas.drawLine(marginX, y, width - 40f, y, paint)
		}

		// Vertical frets
		paint.strokeWidth = 3f
		val topY = tabTextSize * 1.1f
		val bottomY = topY + ((numStrings - 1) * stringSpacing)

		for (f in 0..numFrets) {
			val x = marginX + (f * fretSpacing)
			canvas.drawLine(x, topY, x, bottomY, paint)

			if (f < numFrets) {
				val fretNum = tab.minFret + f
				paint.style = Paint.Style.FILL
				paint.textSize = tabTextSize * 0.7f
				canvas.drawText("$fretNum", x + (fretSpacing / 2f) - 8f, height - 10f, paint)
				paint.style = Paint.Style.STROKE
			}
		}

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

		// Group notes by unique fretboard position (stringIndex, fret) so each position is drawn ONCE per frame
		val uniquePositions = tab.notes.distinctBy { it.stringIndex to it.fret }
		val activeNotes = noteColumns.getOrNull(activeStep) ?: emptyList()
		val firstNotes = noteColumns.firstOrNull() ?: emptyList()

		// Draw inactive & active notes
		for (posNote in uniquePositions) {
			val relString = posNote.stringIndex - tab.minStringIndex
			val baseStringY = topY + (relString * stringSpacing)
			val relFret = (posNote.fret - tab.minFret).coerceAtLeast(0)
			val baseNoteX = marginX + (relFret * fretSpacing) + (fretSpacing / 2f)

			var noteX = baseNoteX
			var noteY = baseStringY

			val matchingActiveNote = activeNotes.firstOrNull { it.stringIndex == posNote.stringIndex && it.fret == posNote.fret }
			val isStepActive = matchingActiveNote != null
			val isFirstStep = firstNotes.any { it.stringIndex == posNote.stringIndex && it.fret == posNote.fret }

			val activeNoteToAnimate = matchingActiveNote ?: posNote

			// Handle slide animation
			if (isStepActive && activeNoteToAnimate.technique is TabTechnique.Slide) {
				val slide = activeNoteToAnimate.technique as TabTechnique.Slide
				val targetF = slide.targetFret ?: (posNote.fret + if (slide.isUp) 3 else -3)
				val targetRelFret = (targetF - tab.minFret).coerceIn(0, numFrets - 1)
				val targetX = marginX + (targetRelFret * fretSpacing) + (fretSpacing / 2f)
				noteX = baseNoteX + ((targetX - baseNoteX) * noteProgress)
			}

			// Handle bend animation
			if (isStepActive && activeNoteToAnimate.technique is TabTechnique.Bend) {
				noteY = baseStringY - (15f * noteProgress)
			}

			val noteColor = when {
				isStepActive -> BeatPrompter.preferences.tabActiveNoteColor
				isFirstStep -> BeatPrompter.preferences.tabFirstNoteColor
				else -> textColor
			}

			paint.style = Paint.Style.FILL
			paint.color = noteColor
			paint.alpha = if (isStepActive || isFirstStep) 255 else 120

			val radius = if (isStepActive) tabTextSize * 0.65f else tabTextSize * 0.5f
			canvas.drawCircle(noteX, noteY, radius, paint)

			paint.color = Color.BLACK
			paint.alpha = 255
			paint.textSize = if (isStepActive) tabTextSize * 0.8f else tabTextSize * 0.65f
			val fText = "${posNote.fret}"
			val textW = paint.measureText(fText)
			canvas.drawText(fText, noteX - (textW / 2f), noteY + (tabTextSize * 0.25f), paint)
		}
	}
}
