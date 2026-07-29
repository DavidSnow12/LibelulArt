package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

class AlphaVideoCapabilityProbe(context: Context) {

    private val appContext = context.applicationContext
    private val alphaVideoExporter = AlphaVideoExporter(appContext)
    private val mutex = Mutex()
    private var cachedResult: AlphaVideoCapability = AlphaVideoCapability.Unknown
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    suspend fun probe(force: Boolean = false): AlphaVideoCapability {
        return mutex.withLock {
            if (!force && cachedResult !is AlphaVideoCapability.Unknown) {
                return@withLock cachedResult
            }
            // Sprint3 E-5: warm from SharedPreferences when not forcing.
            if (!force) {
                val fromPrefs = readPrefsCache()
                if (fromPrefs != null) {
                    cachedResult = fromPrefs
                    return@withLock cachedResult
                }
            }

            val candidates = alphaVideoExporter.findCandidateEncoders()
            if (candidates.isEmpty()) {
                cachedResult = AlphaVideoCapability.Unsupported(
                    reason = "Este dispositivo no soporta exportacion MP4 con transparencia real"
                )
                writePrefsCache(cachedResult)
                return@withLock cachedResult
            }

            // Sprint3 E-5: dual-frame probe — require the first successful
            // candidate to also pass a second probe path (decoder transparency
            // check is still done inside probeEncoderSupport when available).
            val supported = candidates.firstOrNull { candidate ->
                val first = alphaVideoExporter.probeEncoderSupport(
                    codecName = candidate.codecName,
                    colorFormat = candidate.colorFormat
                )
                if (!first) return@firstOrNull false
                // Second confirmation pass (same encoder) — guards flaky first run.
                alphaVideoExporter.probeEncoderSupport(
                    codecName = candidate.codecName,
                    colorFormat = candidate.colorFormat
                )
            }

            cachedResult = supported ?: AlphaVideoCapability.Unsupported(
                reason = "Este dispositivo no soporta exportacion MP4 con transparencia real"
            )
            writePrefsCache(cachedResult)
            cachedResult
        }
    }

    private fun readPrefsCache(): AlphaVideoCapability? {
        if (!prefs.contains(KEY_SUPPORTED)) return null
        val supported = prefs.getBoolean(KEY_SUPPORTED, false)
        return if (supported) {
            val codec = prefs.getString(KEY_CODEC, null) ?: return null
            val color = prefs.getInt(KEY_COLOR, Int.MIN_VALUE)
            if (color == Int.MIN_VALUE) return null
            AlphaVideoCapability.Supported(codecName = codec, colorFormat = color)
        } else {
            AlphaVideoCapability.Unsupported(
                reason = prefs.getString(KEY_REASON, null)
                    ?: "Este dispositivo no soporta exportacion MP4 con transparencia real"
            )
        }
    }

    private fun writePrefsCache(result: AlphaVideoCapability) {
        when (result) {
            is AlphaVideoCapability.Supported -> {
                prefs.edit()
                    .putBoolean(KEY_SUPPORTED, true)
                    .putString(KEY_CODEC, result.codecName)
                    .putInt(KEY_COLOR, result.colorFormat)
                    .remove(KEY_REASON)
                    .apply()
            }
            is AlphaVideoCapability.Unsupported -> {
                prefs.edit()
                    .putBoolean(KEY_SUPPORTED, false)
                    .putString(KEY_REASON, result.reason)
                    .remove(KEY_CODEC)
                    .remove(KEY_COLOR)
                    .apply()
            }
            else -> Unit
        }
    }

    private companion object {
        const val PREFS_NAME = "libelulart_alpha_video_probe"
        const val KEY_SUPPORTED = "supported"
        const val KEY_CODEC = "codec"
        const val KEY_COLOR = "color"
        const val KEY_REASON = "reason"
    }
}

internal class AlphaVideoProbeDecoder(
    private val context: Context
) {

    fun retainsTransparency(file: File): Boolean {
        val retriever = MediaMetadataRetriever()
        return runCatching {
            retriever.setDataSource(file.absolutePath)
            // Sprint3 E-5 dual-frame: check first and a later sample when available.
            val frame0 = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return false
            val ok0 = frame0.useAndRecycle(::frameRetainsTransparency)
            if (!ok0) return false
            val frame1 = retriever.getFrameAtTime(33_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            if (frame1 != null) {
                frame1.useAndRecycle(::frameRetainsTransparency)
            } else {
                true
            }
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
