package com.animation.libelulart.test

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

fun assertBitmapPixel(bitmap: Bitmap, x: Int, y: Int, expectedColor: Int) {
    assertEquals("Unexpected pixel at ($x,$y)", expectedColor, bitmap.getPixel(x, y))
}

fun assertBitmapPixelNear(
    bitmap: Bitmap,
    x: Int,
    y: Int,
    expectedColor: Int,
    tolerance: Int = 2
) {
    val actual = bitmap.getPixel(x, y)
    assertChannelNear("alpha", Color.alpha(expectedColor), Color.alpha(actual), tolerance)
    assertChannelNear("red", Color.red(expectedColor), Color.red(actual), tolerance)
    assertChannelNear("green", Color.green(expectedColor), Color.green(actual), tolerance)
    assertChannelNear("blue", Color.blue(expectedColor), Color.blue(actual), tolerance)
}

fun assertBitmapHasVisiblePixels(bitmap: Bitmap) {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    assertTrue("Expected bitmap to contain visible pixels", pixels.any { Color.alpha(it) > 0 })
}

private fun assertChannelNear(
    channel: String,
    expected: Int,
    actual: Int,
    tolerance: Int
) {
    assertTrue(
        "Unexpected $channel channel. expected=$expected actual=$actual tolerance=$tolerance",
        kotlin.math.abs(expected - actual) <= tolerance
    )
}
