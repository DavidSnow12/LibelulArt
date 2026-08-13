package com.animation.libelulart.ui.canvas

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OnionSkinMaskCacheTest {

    @After
    fun tearDown() {
        OnionSkinMaskCache.discardAll()
    }

    @Test
    fun clear_doesNotRecycleLeasedBitmaps() {
        val key = OnionSkinMaskCacheKey(
            projectKey = "p",
            frameIndex = 0,
            frameSignature = "sig",
            width = 4,
            height = 4
        )
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        val lease = OnionSkinMaskCache.putAndAcquire(key, bitmap)
        OnionSkinMaskCache.clear()
        assertFalse(lease.bitmap.isRecycled)

        OnionSkinMaskCache.release(lease)
        OnionSkinMaskCache.clear()
        assertTrue(lease.bitmap.isRecycled)
    }
}
