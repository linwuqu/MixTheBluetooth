package com.biosensor.scanner.internal

import com.biosensor.scanner.api.ScanBounds

internal data class SizePx(val width: Int, val height: Int)

internal data class BoxPx(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    fun contains(x: Float, y: Float, slop: Float = 0f): Boolean =
        x >= left - slop && x <= right + slop && y >= top - slop && y <= bottom + slop
}

internal object CoordinateMapper {

    fun uprightSize(width: Int, height: Int, rotationDegrees: Int): SizePx {
        val normalized = ((rotationDegrees % 360) + 360) % 360
        return if (normalized == 90 || normalized == 270) {
            SizePx(height, width)
        } else {
            SizePx(width, height)
        }
    }

    fun boundingBox(bounds: ScanBounds): BoxPx {
        val xs = listOf(
            bounds.topLeft.x, bounds.topRight.x, bounds.bottomRight.x, bounds.bottomLeft.x,
        )
        val ys = listOf(
            bounds.topLeft.y, bounds.topRight.y, bounds.bottomRight.y, bounds.bottomLeft.y,
        )
        return BoxPx(
            left = xs.min().toFloat(),
            top = ys.min().toFloat(),
            right = xs.max().toFloat(),
            bottom = ys.max().toFloat(),
        )
    }

    fun mapToView(rect: BoxPx, source: SizePx, view: SizePx): BoxPx {
        if (source.width <= 0 || source.height <= 0 || view.width <= 0 || view.height <= 0) {
            return BoxPx(0f, 0f, 0f, 0f)
        }
        val scale = maxOf(
            view.width.toFloat() / source.width,
            view.height.toFloat() / source.height,
        )
        val dx = (view.width - source.width * scale) / 2f
        val dy = (view.height - source.height * scale) / 2f
        return BoxPx(
            left = rect.left * scale + dx,
            top = rect.top * scale + dy,
            right = rect.right * scale + dx,
            bottom = rect.bottom * scale + dy,
        )
    }
}
