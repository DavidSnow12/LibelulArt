package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

class AlphaVideoCapabilityProbe(context: Context) {

    private val alphaVideoExporter = AlphaVideoExporter(context.applicationContext)
    private val mutex = Mutex()
    private var cachedResult: AlphaVideoCapability = AlphaVideoCapability.Unknown

    suspend fun probe(force: Boolean = false): AlphaVideoCapability {
        return mutex.withLock {
            if (!force && cachedResult !is AlphaVideoCapability.Unknown) {
                return@withLock cachedResult
            }

            val candidates = alphaVideoExporter.findCandidateEncoders()
            if (candidates.isEmpty()) {
                cachedResult = AlphaVideoCapability.Unsupported(
                    reason = "Este dispositivo no soporta exportacion MP4 con transparencia real"
                )
                return@withLock cachedResult
            }

            val supported = candidates.firstOrNull { candidate ->
                alphaVideoExporter.probeEncoderSupport(
                    codecName = candidate.codecName,
                    colorFormat = candidate.colorFormat
                )
            }

            cachedResult = supported ?: AlphaVideoCapability.Unsupported(
                reason = "Este dispositivo no soporta exportacion MP4 con transparencia real"
            )
            cachedResult
        }
    }
}

internal class AlphaVideoProbeDecoder(
    private val context: Context
) {

    fun retainsTransparency(file: File): Boolean {
        val retriever = MediaMetadataRetriever()
        return runCatching {
            retriever.setDataSource(file.absolutePath)
            val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return false
            frame.useAndRecycle(::frameRetainsTransparency)
        }.getOrDefault(false).also {
            runCatching { retriever.release() }
        }
    }

    private fun frameRetainsTransparency(bitmap: Bitmap): Boolean {
        val center = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
        val corner = bitmap.getPixel(bitmap.width / 8, bitmap.height / 8)
        val centerAlpha = (center ushr 24) and 0xFF
        val cornerAlpha = (corner ushr 24) and 0xFF
        return centerAlpha < 64 && cornerAlpha > 200
    }

    private inline fun Bitmap.useAndRecycle(block: (Bitmap) -> Boolean): Boolean {
        return try {
            block(this)
        } finally {
            if (!isRecycled) {
                recycle()
            }
        }
    }
}
