package com.stevenfrew.beatprompter.graphics.bitmaps

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect

class AndroidBitmapCanvas(bitmap: android.graphics.Bitmap) : BitmapCanvas {
	override val nativeCanvas = Canvas(bitmap)
	override fun drawBitmap(bitmap: Bitmap, x: Float, y: Float, paint: Paint) =
		nativeCanvas.drawBitmap((bitmap as AndroidBitmap).androidBitmap, x, y, paint)

	override fun drawBitmap(bitmap: Bitmap, srcRect: Rect, destRect: Rect, paint: Paint) =
		nativeCanvas.drawBitmap((bitmap as AndroidBitmap).androidBitmap, srcRect, destRect, paint)

	override fun drawColor(color: Int, mode: PorterDuff.Mode) =
		nativeCanvas.drawColor(color, mode)

	override fun drawText(text: String, x: Float, y: Float, paint: Paint) =
		nativeCanvas.drawText(text, x, y, paint)

	override fun clipRect(left: Int, top: Int, right: Int, bottom: Int) {
		nativeCanvas.clipRect(left, top, right, bottom)
	}

	override fun drawRect(rect: Rect, paint: Paint) =
		nativeCanvas.drawRect(rect, paint)

	override fun save() {
		nativeCanvas.save()
	}

	override fun restore() {
		nativeCanvas.restore()
	}
}
