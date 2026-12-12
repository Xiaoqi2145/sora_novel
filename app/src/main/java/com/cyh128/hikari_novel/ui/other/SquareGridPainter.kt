package com.cyh128.hikari_novel.ui.other

import android.graphics.Canvas
import android.graphics.Paint

/**
 * Draws one grid from a fixed logical-pixel step on both axes.
 *
 * Width and height deliberately share [step], so cells stay square regardless
 * of the host view's aspect ratio.
 */
internal fun drawSquareGrid(
    canvas: Canvas,
    width: Int,
    height: Int,
    step: Float,
    paint: Paint,
    originX: Float = 0f,
    originY: Float = 0f
) {
    if (step <= 0f || width <= 0 || height <= 0) return

    val right = originX + width
    val bottom = originY + height
    var x = originX
    while (x <= right) {
        canvas.drawLine(x, originY, x, bottom, paint)
        x += step
    }
    var y = originY
    while (y <= bottom) {
        canvas.drawLine(originX, y, right, y, paint)
        y += step
    }
}
