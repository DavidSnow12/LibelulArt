package com.animation.libelulart.data.brush

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.BrushTextureSource
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BrushTextureCatalogTest {

    private val application: Application = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        File(application.filesDir, BrushTextureStorage.TEXTURE_DIRECTORY_NAME).deleteRecursively()
        File(application.filesDir, BrushTextureThumbnailStorage.THUMBNAIL_DIRECTORY_NAME).deleteRecursively()
        File(application.cacheDir, "catalog-imported-texture.png").delete()
    }

    @Test
    fun loadEntries_returnsProceduralFactoryAndImportedEntries_withoutExposingInternalAssets() {
        val storage = BrushTextureStorage(application)
        val source = File(application.cacheDir, "catalog-imported-texture.png")
        Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888).also { bitmap ->
            bitmap.eraseColor(Color.WHITE)
            source.outputStream().use { output -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, output) }
            bitmap.recycle()
        }
        val importedPath = storage.importTexture(android.net.Uri.fromFile(source))

        val catalog = BrushTextureCatalog(application)
        val entries = catalog.loadEntries(
            favoriteReferences = setOf(
                "asset://brushes/ink_tip.png",
                importedPath
            )
        )

        assertEquals("Procedural", entries.first().name)
        assertTrue(entries.any { it.reference == "asset://brushes/ink_tip.png" && it.isFavorite })
        assertTrue(entries.any { it.reference == importedPath && it.source == BrushTextureSource.IMPORTED && it.isFavorite })
    }

    @Test
    fun referenceLoader_loadsAssetAndFileReferences_andIgnoresMissingFiles() {
        val source = File(application.cacheDir, "catalog-imported-texture.png")
        Bitmap.createBitmap(18, 18, Bitmap.Config.ARGB_8888).also { bitmap ->
            bitmap.eraseColor(Color.WHITE)
            source.outputStream().use { output -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, output) }
            bitmap.recycle()
        }
        val loader = BrushTextureReferenceLoader(application)

        val assetBitmap = loader.load("asset://brushes/ink_tip.png")
        val importedBitmap = loader.load(source.absolutePath)
        val missingBitmap = loader.load(File(application.cacheDir, "missing-texture.png").absolutePath)

        assertNotNull(assetBitmap)
        assertNotNull(importedBitmap)
        assertNull(missingBitmap)
        assertTrue(requireNotNull(assetBitmap).width > 0)
        assertTrue(requireNotNull(importedBitmap).height > 0)

        loader.clear()
        requireNotNull(assetBitmap).recycle()
        requireNotNull(importedBitmap).recycle()
    }

    @Test
    fun thumbnailStorage_refreshAndDelete_managePreviewFiles() {
        val storage = BrushTextureThumbnailStorage(application)
        val first = com.animation.libelulart.model.BrushTextureEntry(
            id = "ink",
            name = "Ink Tip",
            subtitle = "Factory ink",
            reference = "asset://brushes/ink_tip.png",
            source = BrushTextureSource.FACTORY_ASSET
        )
        val second = com.animation.libelulart.model.BrushTextureEntry(
            id = "charcoal",
            name = "Charcoal Edge",
            subtitle = "Factory charcoal",
            reference = "asset://brushes/charcoal_tip.png",
            source = BrushTextureSource.FACTORY_ASSET
        )

        val firstPaths = storage.refreshThumbnails(listOf(first, second))
        assertTrue(File(requireNotNull(firstPaths[first.id])).exists())
        assertTrue(File(requireNotNull(firstPaths[second.id])).exists())

        val secondPass = storage.refreshThumbnails(listOf(second))
        assertFalse(File(requireNotNull(firstPaths[first.id])).exists())
        assertTrue(File(requireNotNull(secondPass[second.id])).exists())

        storage.deleteThumbnail(second.id)
        assertFalse(File(requireNotNull(secondPass[second.id])).exists())
    }
}
