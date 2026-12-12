package com.danielealbano.androidremotecontrolmcp.services.display

import kotlin.math.roundToInt

/** A video frame size in pixels. */
data class VideoSize(
    val width: Int,
    val height: Int,
)

/** The size and bit rate of a screen recording, from the screen size. */
object ScreenRecordingSizing {
    /** The default longest side of the video. */
    const val DEFAULT_MAX_DIMENSION = 1280

    /** The smallest longest side accepted. */
    const val MIN_MAX_DIMENSION = 320

    /** The largest longest side accepted (encoders of current phones handle 1080p and above). */
    const val MAX_MAX_DIMENSION = 2560

    /** The frame rate of the recording. */
    const val FRAME_RATE = 30

    private const val BITS_PER_PIXEL_FRAME = 0.15
    private const val MIN_BIT_RATE = 1_000_000
    private const val MAX_BIT_RATE = 20_000_000

    /**
     * The screen size [screenWidth] x [screenHeight] scaled down (never up) so its longest side is at most
     * [maxDimension], both sides rounded to even numbers as video encoders require.
     */
    fun videoSize(
        screenWidth: Int,
        screenHeight: Int,
        maxDimension: Int,
    ): VideoSize {
        val longest = maxOf(screenWidth, screenHeight).coerceAtLeast(1)
        val scale = minOf(1.0, maxDimension.toDouble() / longest)
        return VideoSize(even(screenWidth * scale), even(screenHeight * scale))
    }

    /** A bit rate giving a sharp picture for [size] at [FRAME_RATE], within 1 to 20 Mbit/s. */
    fun bitRate(size: VideoSize): Int =
        (size.width.toLong() * size.height * FRAME_RATE * BITS_PER_PIXEL_FRAME)
            .roundToInt()
            .coerceIn(MIN_BIT_RATE, MAX_BIT_RATE)

    private fun even(value: Double): Int = (value.roundToInt() / 2 * 2).coerceAtLeast(2)
}
