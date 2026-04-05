package com.animation.libelulart.export

import android.graphics.Bitmap
import com.animation.libelulart.model.TiledLayerRaster
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClipRenderCacheTest {

    @After
    fun tearDown() {
        ClipRenderCache.clear()
    }

    @Test
    fun sameKey_reusesStoredWorkspaceRasterEntry() {
        val key = renderKey()
        ClipRenderCache.putWorkspaceRasterForTesting(key, filledRaster())
        ClipRenderCache.putWorkspaceRasterForTesting(key, filledRaster())

        assertEquals(1, ClipRenderCache.workspaceRasterEntryCount())
    }

    @Test
    fun differentLocalFrameIndex_rendersNewEntry() {
        ClipRenderCache.putWorkspaceRasterForTesting(renderKey(localFrameIndex = 0), filledRaster())
        ClipRenderCache.putWorkspaceRasterForTesting(renderKey(localFrameIndex = 1), filledRaster())

        assertEquals(2, ClipRenderCache.workspaceRasterEntryCount())
    }

    @Test
    fun differentSourceSignature_invalidatesSharedEntry() {
        ClipRenderCache.putSourceBitmapForTesting(sourceKey(sourceSignature = "clip-a"), bitmap())
        ClipRenderCache.putSourceBitmapForTesting(sourceKey(sourceSignature = "clip-b"), bitmap())

        assertEquals(2, ClipRenderCache.sourceBitmapEntryCount())
    }

    @Test
    fun differentTransformSignature_splitsOnlyTransformedEntries() {
        ClipRenderCache.putSourceBitmapForTesting(sourceKey(), bitmap())
        ClipRenderCache.putStageBitmapForTesting(renderKey(transformSignature = "identity"), bitmap())
        ClipRenderCache.putStageBitmapForTesting(renderKey(transformSignature = "translated"), bitmap())

        assertEquals(1, ClipRenderCache.sourceBitmapEntryCount())
        assertEquals(2, ClipRenderCache.stageBitmapEntryCount())
    }

    @Test
    fun differentOutputSize_invalidatesEntry() {
        ClipRenderCache.putWorkspaceRasterForTesting(
            renderKey(outputWidth = 12, outputHeight = 8),
            filledRaster(width = 12, height = 8)
        )
        ClipRenderCache.putWorkspaceRasterForTesting(
            renderKey(outputWidth = 24, outputHeight = 16),
            filledRaster(width = 24, height = 16)
        )

        assertEquals(2, ClipRenderCache.workspaceRasterEntryCount())
    }

    @Test
    fun equivalentDuplicatedClips_shareSourceAndOutputKeys() {
        val sharedSourceKey = sourceKey(sourceSignature = "shared-clip")
        val sharedStageKey = renderKey(sourceSignature = "shared-clip", transformSignature = "identity")
        val sharedWorkspaceKey = renderKey(
            sourceSignature = "shared-clip",
            transformSignature = "identity",
            outputMode = ClipRenderOutputMode.WORKSPACE_RASTER
        )

        ClipRenderCache.putSourceBitmapForTesting(sharedSourceKey, bitmap())
        ClipRenderCache.putStageBitmapForTesting(sharedStageKey, bitmap())
        ClipRenderCache.putWorkspaceRasterForTesting(sharedWorkspaceKey, filledRaster())

        assertTrue(ClipRenderCache.containsSourceBitmap(sharedSourceKey))
        assertTrue(ClipRenderCache.containsStageBitmap(sharedStageKey))
        assertTrue(ClipRenderCache.containsWorkspaceRaster(sharedWorkspaceKey))
        assertEquals(1, ClipRenderCache.sourceBitmapEntryCount())
        assertEquals(1, ClipRenderCache.stageBitmapEntryCount())
        assertEquals(1, ClipRenderCache.workspaceRasterEntryCount())
    }

    @Test
    fun sameSceneFrameKey_reusesPlaybackCompositeBitmap() {
        val key = sceneFrameKey(frameSignature = "frame-shared")
        ClipRenderCache.putSceneFrameStageBitmapForTesting(key, bitmap(width = 12, height = 8))
        ClipRenderCache.putSceneFrameStageBitmapForTesting(key, bitmap(width = 12, height = 8))

        assertTrue(ClipRenderCache.containsSceneFrameStageBitmap(key))
        assertEquals(1, ClipRenderCache.sceneFrameStageBitmapEntryCount())
    }

    private fun sourceKey(
        sourceSignature: String = "clip-shared",
        localFrameIndex: Int = 0,
        sourceWidth: Int = 12,
        sourceHeight: Int = 8
    ): ClipSourceCacheKey {
        return ClipSourceCacheKey(
            projectKey = "project-1",
            sourceSignature = sourceSignature,
            localFrameIndex = localFrameIndex,
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight
        )
    }

    private fun renderKey(
        sourceSignature: String = "clip-shared",
        transformSignature: String = "identity",
        localFrameIndex: Int = 0,
        outputMode: ClipRenderOutputMode = ClipRenderOutputMode.STAGE_BITMAP,
        outputWidth: Int = 12,
        outputHeight: Int = 8
    ): ClipRenderCacheKey {
        return ClipRenderCacheKey(
            projectKey = "project-1",
            sourceSignature = sourceSignature,
            transformSignature = transformSignature,
            localFrameIndex = localFrameIndex,
            outputMode = outputMode,
            outputWidth = outputWidth,
            outputHeight = outputHeight
        )
    }

    private fun sceneFrameKey(
        frameSignature: String = "scene-frame-0",
        outputWidth: Int = 12,
        outputHeight: Int = 8
    ): SceneFrameStageCacheKey {
        return SceneFrameStageCacheKey(
            projectKey = "project-1",
            sceneId = 77L,
            frameSignature = frameSignature,
            outputWidth = outputWidth,
            outputHeight = outputHeight
        )
    }

    private fun bitmap(width: Int = 2, height: Int = 2): Bitmap {
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    }

    private fun filledRaster(width: Int = 12, height: Int = 8): TiledLayerRaster {
        return TiledLayerRaster(width = width.coerceAtLeast(1), height = height.coerceAtLeast(1)).also { raster ->
            raster.setTileBitmap(
                column = 0,
                row = 0,
                bitmap = Bitmap.createBitmap(
                    raster.tileSize,
                    raster.tileSize,
                    Bitmap.Config.ARGB_8888
                )
            )
        }
    }
}
