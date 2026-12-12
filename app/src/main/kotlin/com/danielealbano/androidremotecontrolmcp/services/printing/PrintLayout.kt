package com.danielealbano.androidremotecontrolmcp.services.printing

import kotlin.math.max
import kotlin.math.min

/** The largest side, in pixels, an image is decoded at to print: larger images are sampled down. */
internal const val MAX_PRINT_IMAGE_SIDE = 4096

/**
 * A rectangle on a page, in points.
 *
 * @property left The left edge.
 * @property top The top edge.
 * @property width The width.
 * @property height The height.
 */
internal data class PrintBox(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
)

/** The power-of-two sample size that decodes a [width] x [height] image with no side above [MAX_PRINT_IMAGE_SIDE]. */
internal fun printSampleSize(
    width: Int,
    height: Int,
): Int {
    var sampleSize = 1
    while (max(width, height) / sampleSize > MAX_PRINT_IMAGE_SIDE) {
        sampleSize *= 2
    }
    return sampleSize
}

/** The box an [imageWidth] x [imageHeight] image fills inside [content]: as large as fits, centered, never cropped. */
internal fun fitCentered(
    content: PrintBox,
    imageWidth: Int,
    imageHeight: Int,
): PrintBox {
    val scale = min(content.width / imageWidth, content.height / imageHeight)
    val width = imageWidth * scale
    val height = imageHeight * scale
    return PrintBox(
        left = content.left + (content.width - width) / 2,
        top = content.top + (content.height - height) / 2,
        width = width,
        height = height,
    )
}
