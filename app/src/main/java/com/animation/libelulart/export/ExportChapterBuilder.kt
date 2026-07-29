package com.animation.libelulart.export

import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.Scene

/**
 * Sprint3 E-12: one chapter derived from a timeline marker.
 *
 * [startTimeUs] is presentation time in microseconds (MediaCodec / MediaMuxer units).
 */
data class ExportChapter(
    val title: String,
    val startTimeUs: Long,
    val startSlot: Int
)

/**
 * Maps project timeline markers onto the exported video timeline.
 *
 * Assumes [project] is already scoped the same way as [FrameRenderUtils]
 * (current-scene export projects contain a single scene; all-scenes keep order).
 */
object ExportChapterBuilder {

    fun build(
        project: AnimationProject,
        rangeStart: Int,
        rangeEnd: Int,
        sourceFps: Int,
        outputFps: Int
    ): List<ExportChapter> {
        val srcFps = sourceFps.coerceAtLeast(1)
        val outFps = outputFps.coerceAtLeast(1)
        val safeStart = rangeStart.coerceAtLeast(0)
        val safeEnd = rangeEnd.coerceAtLeast(safeStart)

        val chapters = ArrayList<ExportChapter>()
        var globalCursor = 0
        project.scenes.forEach { scene ->
            val slots = FrameRenderUtils.getTotalSlots(scene)
            if (slots <= 0) return@forEach
            val sceneStart = globalCursor
            scene.markers
                .sortedBy { it.timeSlot }
                .forEach { marker ->
                    val globalSlot = sceneStart + marker.timeSlot.coerceAtLeast(0)
                    if (globalSlot in safeStart..safeEnd) {
                        val title = marker.name.trim().ifBlank {
                            defaultTitle(scene, marker.timeSlot)
                        }
                        chapters += ExportChapter(
                            title = title,
                            startTimeUs = slotToPresentationUs(
                                globalSlot = globalSlot,
                                rangeStart = safeStart,
                                sourceFps = srcFps,
                                outputFps = outFps
                            ),
                            startSlot = globalSlot
                        )
                    }
                }
            globalCursor += slots
        }

        // Deduplicate same start times (keep first title).
        return chapters
            .sortedBy { it.startTimeUs }
            .distinctBy { it.startTimeUs }
    }

    fun slotToPresentationUs(
        globalSlot: Int,
        rangeStart: Int,
        sourceFps: Int,
        outputFps: Int
    ): Long {
        val relative = (globalSlot - rangeStart).coerceAtLeast(0)
        return if (outputFps == sourceFps) {
            relative * 1_000_000L / outputFps.coerceAtLeast(1)
        } else {
            val tSec = relative.toDouble() / sourceFps.coerceAtLeast(1)
            (tSec * 1_000_000.0).toLong().coerceAtLeast(0L)
        }
    }

    fun toFfmetadata(chapters: List<ExportChapter>, totalDurationUs: Long): String {
        if (chapters.isEmpty()) return ";FFMETADATA1\n"
        val sb = StringBuilder()
        sb.append(";FFMETADATA1\n")
        val ordered = chapters.sortedBy { it.startTimeUs }
        ordered.forEachIndexed { index, chapter ->
            val startMs = chapter.startTimeUs / 1000L
            val endUs = if (index < ordered.lastIndex) {
                ordered[index + 1].startTimeUs
            } else {
                totalDurationUs.coerceAtLeast(chapter.startTimeUs + 1_000L)
            }
            val endMs = (endUs / 1000L).coerceAtLeast(startMs + 1)
            sb.append("[CHAPTER]\n")
            sb.append("TIMEBASE=1/1000\n")
            sb.append("START=").append(startMs).append('\n')
            sb.append("END=").append(endMs).append('\n')
            sb.append("title=").append(escapeFfmeta(chapter.title)).append('\n')
        }
        return sb.toString()
    }

    private fun defaultTitle(scene: Scene, slot: Int): String {
        return "${scene.name} · slot $slot"
    }

    private fun escapeFfmeta(raw: String): String {
        return raw
            .replace("\\", "\\\\")
            .replace("=", "\\=")
            .replace(";", "\\;")
            .replace("#", "\\#")
            .replace("\n", " ")
    }
}
