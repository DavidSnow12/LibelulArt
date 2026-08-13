package com.animation.libelulart.model

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.floor

class TiledLayerRaster(
    width: Int,
    height: Int,
    tileSize: Int = DEFAULT_TILE_SIZE
) {

    val width: Int = width.coerceAtLeast(1)
    val height: Int = height.coerceAtLeast(1)
    val tileSize: Int = tileSize.coerceAtLeast(1)

    data class TileCoordinate(val column: Int, val row: Int)

    private val tileLock = Any()
    private val tiles = LinkedHashMap<TileCoordinate, Bitmap>()

    fun isEmpty(): Boolean = synchronized(tileLock) { tiles.isEmpty() }

    fun deepCopy(): TiledLayerRaster {
        val copy = TiledLayerRaster(width = width, height = height, tileSize = tileSize)
        synchronized(tileLock) {
            tiles.forEach { (key, bitmap) ->
                if (bitmap.isRecycled) return@forEach
                val duplicated = copyBitmap(bitmap) ?: return@forEach
                copy.tiles[key] = duplicated
            }
        }
        return copy
    }

    fun recycle() {
        val doomed = synchronized(tileLock) {
            val values = tiles.values.toList()
            tiles.clear()
            values
        }
        doomed.forEach { bitmap ->
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    fun setTileBitmap(column: Int, row: Int, bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        val normalized = if (
            bitmap.config == Bitmap.Config.ARGB_8888 &&
            bitmap.width == tileSize &&
            bitmap.height == tileSize &&
            bitmap.isMutable
        ) {
            bitmap
        } else {
            createArgbBitmap(tileSize, tileSize)?.also { copy ->
                Canvas(copy).drawBitmap(bitmap, 0f, 0f, null)
            } ?: return
        }
        val previous = synchronized(tileLock) {
            tiles.put(TileCoordinate(column, row), normalized)
        }
        if (previous != null && previous !== normalized && !previous.isRecycled) {
            previous.recycle()
        }
    }

    fun forEachTile(action: (TileCoordinate, Bitmap) -> Unit) {
        snapshotTiles().forEach { (coord, bitmap) ->
            if (!bitmap.isRecycled) {
                action(coord, bitmap)
            }
        }
    }

    fun drawOperation(bounds: RectF, drawBlock: (Canvas) -> Unit) {
        val clampedBounds = clampRect(bounds) ?: return
        val leftTile = floor(clampedBounds.left / tileSize).toInt()
        val rightTile = floor((clampedBounds.right - 0.001f) / tileSize).toInt()
        val topTile = floor(clampedBounds.top / tileSize).toInt()
        val bottomTile = floor((clampedBounds.bottom - 0.001f) / tileSize).toInt()

        for (row in topTile..bottomTile) {
            for (column in leftTile..rightTile) {
                val tile = getOrCreateTile(column, row) ?: continue
                val tileLeft = column * tileSize
                val tileTop = row * tileSize
                val tileCanvas = Canvas(tile)
                tileCanvas.save()
                tileCanvas.translate(-tileLeft.toFloat(), -tileTop.toFloat())
                tileCanvas.clipRect(
                    tileLeft.toFloat(),
                    tileTop.toFloat(),
                    (tileLeft + tileSize).toFloat(),
                    (tileTop + tileSize).toFloat()
                )
                drawBlock(tileCanvas)
                tileCanvas.restore()
            }
        }
    }

    fun drawBitmapAt(bitmap: Bitmap, left: Float, top: Float, paint: Paint? = null) {
        if (bitmap.isRecycled) return
        val bounds = RectF(left, top, left + bitmap.width, top + bitmap.height)
        drawOperation(bounds) { canvas ->
            canvas.drawBitmap(bitmap, left, top, paint)
        }
    }

    fun drawBitmapTransformed(bitmap: Bitmap, matrix: Matrix, paint: Paint? = null) {
        if (bitmap.isRecycled) return
        val mappedBounds = RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
        matrix.mapRect(mappedBounds)
        drawOperation(mappedBounds) { canvas ->
            canvas.drawBitmap(bitmap, matrix, paint)
        }
    }

    fun drawBitmapMeshTransformed(
        bitmap: Bitmap,
        meshWidth: Int,
        meshHeight: Int,
        verts: FloatArray,
        paint: Paint? = null
    ) {
        if (bitmap.isRecycled || verts.size < 8) return
        if (meshWidth < 1 || meshHeight < 1) return
        val expectedVertexCount = (meshWidth + 1) * (meshHeight + 1) * 2
        if (verts.size < expectedVertexCount) return
        val mappedBounds = RectF(
            verts.filterIndexed { index, _ -> index % 2 == 0 }.minOrNull() ?: return,
            verts.filterIndexed { index, _ -> index % 2 == 1 }.minOrNull() ?: return,
            verts.filterIndexed { index, _ -> index % 2 == 0 }.maxOrNull() ?: return,
            verts.filterIndexed { index, _ -> index % 2 == 1 }.maxOrNull() ?: return
        )
        drawOperation(mappedBounds) { canvas ->
            canvas.drawBitmapMesh(bitmap, meshWidth, meshHeight, verts, 0, null, 0, paint)
        }
    }

    fun clearPath(path: Path, bounds: RectF) {
        // Sprint1 D-4: anti-aliased soft edge via DST_OUT (clipPath is binary
        // and produced jaggy selection cutouts when the path was rotated/scaled).
        drawOperation(bounds) { canvas ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                xfermode = android.graphics.PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                color = android.graphics.Color.BLACK
            }
            canvas.drawPath(path, paint)
        }
    }

    fun clearRect(rect: Rect) {
        if (rect.isEmpty) return
        drawOperation(RectF(rect)) { canvas ->
            val paint = Paint().apply {
                xfermode = android.graphics.PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            }
            canvas.drawRect(RectF(rect), paint)
        }
    }

    fun snapshot(rect: Rect): Bitmap {
        val normalizedRect = Rect(
            rect.left.coerceIn(0, width),
            rect.top.coerceIn(0, height),
            rect.right.coerceIn(0, width),
            rect.bottom.coerceIn(0, height)
        )
        if (normalizedRect.isEmpty) {
            return createArgbBitmap(1, 1) ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }

        val out = createArgbBitmap(
            normalizedRect.width().coerceAtLeast(1),
            normalizedRect.height().coerceAtLeast(1)
        ) ?: return createArgbBitmap(1, 1) ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val tempSrc = Rect()
        val tempDst = Rect()

        synchronized(tileLock) {
            tiles.forEach { (coord, bitmap) ->
                if (bitmap.isRecycled) return@forEach
                val tileLeft = coord.column * tileSize
                val tileTop = coord.row * tileSize
                val tileRect = Rect(tileLeft, tileTop, tileLeft + tileSize, tileTop + tileSize)
                if (!Rect.intersects(tileRect, normalizedRect)) return@forEach

                val intersectLeft = maxOf(tileRect.left, normalizedRect.left)
                val intersectTop = maxOf(tileRect.top, normalizedRect.top)
                val intersectRight = minOf(tileRect.right, normalizedRect.right)
                val intersectBottom = minOf(tileRect.bottom, normalizedRect.bottom)

                tempSrc.set(
                    intersectLeft - tileLeft,
                    intersectTop - tileTop,
                    intersectRight - tileLeft,
                    intersectBottom - tileTop
                )
                tempDst.set(
                    intersectLeft - normalizedRect.left,
                    intersectTop - normalizedRect.top,
                    intersectRight - normalizedRect.left,
                    intersectBottom - normalizedRect.top
                )
                canvas.drawBitmap(bitmap, tempSrc, tempDst, null)
            }
        }

        return out
    }

    fun renderOnto(
        canvas: Canvas,
        paint: Paint? = null,
        clipRect: Rect? = null
    ) {
        val drawPaint = paint?.let {
            Paint(it).apply {
                isFilterBitmap = false
                isDither = false
                isAntiAlias = false
            }
        } ?: Paint().apply {
            isFilterBitmap = false
            isDither = false
            isAntiAlias = false
        }
        synchronized(tileLock) {
            tiles.forEach { (coord, bitmap) ->
                if (bitmap.isRecycled) return@forEach
                val tileLeft = coord.column * tileSize
                val tileTop = coord.row * tileSize
                if (clipRect != null) {
                    val tileRect = Rect(tileLeft, tileTop, tileLeft + tileSize, tileTop + tileSize)
                    if (!Rect.intersects(tileRect, clipRect)) return@forEach
                }
                canvas.drawBitmap(bitmap, tileLeft.toFloat(), tileTop.toFloat(), drawPaint)
            }
        }
    }

    fun occupiedBounds(): Rect? {
        var minColumn = Int.MAX_VALUE
        var minRow = Int.MAX_VALUE
        var maxColumn = Int.MIN_VALUE
        var maxRow = Int.MIN_VALUE

        synchronized(tileLock) {
            if (tiles.isEmpty()) return null
            tiles.keys.forEach { coord ->
                minColumn = minOf(minColumn, coord.column)
                minRow = minOf(minRow, coord.row)
                maxColumn = maxOf(maxColumn, coord.column)
                maxRow = maxOf(maxRow, coord.row)
            }
        }

        return Rect(
            (minColumn * tileSize).coerceIn(0, width),
            (minRow * tileSize).coerceIn(0, height),
            ((maxColumn + 1) * tileSize).coerceIn(0, width),
            ((maxRow + 1) * tileSize).coerceIn(0, height)
        )
    }

    fun replaceRect(rect: Rect, bitmap: Bitmap) {
        clearRect(rect)
        drawBitmapAt(bitmap, rect.left.toFloat(), rect.top.toFloat())
    }

    private fun clampRect(bounds: RectF): RectF? {
        val clamped = RectF(
            bounds.left.coerceIn(0f, width.toFloat()),
            bounds.top.coerceIn(0f, height.toFloat()),
            bounds.right.coerceIn(0f, width.toFloat()),
            bounds.bottom.coerceIn(0f, height.toFloat())
        )
        return if (clamped.width() <= 0f || clamped.height() <= 0f) null else clamped
    }

    private fun getOrCreateTile(column: Int, row: Int): Bitmap? {
        val key = TileCoordinate(column, row)
        synchronized(tileLock) {
            val existing = tiles[key]
            if (existing != null && !existing.isRecycled) {
                return existing
            }
            if (existing != null && existing.isRecycled) {
                tiles.remove(key)
            }
            val created = createArgbBitmap(tileSize, tileSize) ?: return null
            tiles[key] = created
            return created
        }
    }

    private fun snapshotTiles(): List<Pair<TileCoordinate, Bitmap>> {
        return synchronized(tileLock) {
            tiles.entries.mapNotNull { (key, bitmap) ->
                if (bitmap.isRecycled) null else key to bitmap
            }
        }
    }

    companion object {
        const val DEFAULT_TILE_SIZE = 256

        fun createArgbBitmap(width: Int, height: Int): Bitmap? {
            return try {
                Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            } catch (_: OutOfMemoryError) {
                null
            } catch (_: Exception) {
                null
            }
        }

        fun copyBitmap(
            source: Bitmap,
            config: Bitmap.Config = Bitmap.Config.ARGB_8888,
            isMutable: Boolean = true
        ): Bitmap? {
            if (source.isRecycled) return null
            return try {
                source.copy(config, isMutable)
            } catch (_: OutOfMemoryError) {
                null
            } catch (_: Exception) {
                null
            }
        }

        fun fromLegacyStageBitmap(
            stageBitmap: Bitmap,
            workspaceWidth: Int,
            workspaceHeight: Int,
            stageLeft: Int,
            stageTop: Int,
            stageWidth: Int,
            stageHeight: Int
        ): TiledLayerRaster {
            val raster = TiledLayerRaster(workspaceWidth, workspaceHeight, DEFAULT_TILE_SIZE)
            val normalized = if (stageBitmap.width == stageWidth && stageBitmap.height == stageHeight) {
                stageBitmap
            } else {
                Bitmap.createScaledBitmap(stageBitmap, stageWidth, stageHeight, true)
            }
            raster.drawBitmapAt(normalized, stageLeft.toFloat(), stageTop.toFloat())
            if (normalized !== stageBitmap && !normalized.isRecycled) {
                normalized.recycle()
            }
            return raster
        }
    }
}
