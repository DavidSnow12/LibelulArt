package com.animation.libelulart.data.brush

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BrushTextureStorageTest {

    private val application: Application = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        File(application.filesDir, BrushTextureStorage.TEXTURE_DIRECTORY_NAME).deleteRecursively()
        File(application.cacheDir, "brush-texture-large-source.png").delete()
    }

    @Test
    fun importTexture_scalesLargeSourcesUpToNew512pxBudget() {
        val source = File(application.cacheDir, "brush-texture-large-source.png")
        Bitmap.createBitmap(1024, 640, Bitmap.Config.ARGB_8888).also { bitmap ->
            bitmap.eraseColor(Color.WHITE)
            source.outputStream().use { output ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            }
            bitmap.recycle()
        }

        val storage = BrushTextureStorage(application)
        val storedPath = storage.importTexture(Uri.fromFile(source))
        val stored = requireNotNull(BitmapFactory.decodeFile(storedPath))

        assertTrue(File(storedPath).exists())
        assertEquals(BrushTextureStorage.MAX_TEXTURE_SIZE_PX, stored.width)
        assertTrue(stored.height <= BrushTextureStorage.MAX_TEXTURE_SIZE_PX)
        stored.recycle()
    }
}
