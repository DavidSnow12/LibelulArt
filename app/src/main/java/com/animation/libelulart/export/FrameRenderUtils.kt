package com.animation.libelulart.export

import android.graphics.Bitmap
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.Scene
import kotlin.math.max
import kotlin.math.roundToInt

object FrameRenderUtils {

    data class SceneFrameBatch(
        val sceneIndex: Int,
        val sceneName: String,
        val frames: List<Bitmap>
    )

    /**
     * Renderiza la animacion como una sola linea de tiempo.
     * Si el proyecto contiene varias escenas, concatena sus slots en el orden actual.
     *
     * Prefer [createFrameProvider] for large exports (Sprint3 E-6) — this method
     * still materializes every frame and can OOM on 4K long shots.
     */
    fun renderCompositedFrames(
        project: AnimationProject,
        backgroundMode: ExportBackgroundMode = ExportBackgroundMode.TRANSPARENT,
        backgroundColor: Int = DEFAULT_EXPORT_BACKGROUND_COLOR,
        rangeStart: Int = 0,
        rangeEnd: Int = getTotalSlots(project) - 1
    ): List<Bitmap> {
        val provider = createFrameProvider(
            project = project,
            backgroundMode = backgroundMode,
            backgroundColor = backgroundColor,
            rangeStart = rangeStart,
            rangeEnd = rangeEnd,
            outputFps = project.fps.coerceAtLeast(1),
            sourceFps = project.fps.coerceAtLeast(1)
        )
        return List(provider.frameCount) { index -> provider.createFrame(index) }
    }

    /**
     * Sprint3 E-6 / E-11: lazy frame source. Each [ExportFrameProvider.createFrame]
     * call allocates one bitmap; the exporter recycles after encoding so peak
     * RAM stays O(1 frame). When [outputFps] ≠ [sourceFps], camera is sampled
     * at fractional slots (CameraMath already supports float).
     */
    fun createFrameProvider(
        project: AnimationProject,
        backgroundMode: ExportBackgroundMode = ExportBackgroundMode.TRANSPARENT,
        backgroundColor: Int = DEFAULT_EXPORT_BACKGROUND_COLOR,
        rangeStart: Int = 0,
        rangeEnd: Int = getTotalSlots(project) - 1,
        outputFps: Int = project.fps.coerceAtLeast(1),
        sourceFps: Int = project.fps.coerceAtLeast(1)
    ): ExportFrameProvider {
        val totalSlots = getTotalSlots(project)
        if (totalSlots <= 0) {
            return object : ExportFrameProvider {
                override val frameCount: Int = 0
                override fun createFrame(index: Int): Bitmap =
                    Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            }
        }
        val safeStart = rangeStart.coerceIn(0, totalSlots - 1)
        val safeEnd = rangeEnd.coerceIn(safeStart, totalSlots - 1)
        val sourceSpan = (safeEnd - safeStart + 1).coerceAtLeast(1)
        val srcFps = sourceFps.coerceAtLeast(1)
        val outFps = outputFps.coerceAtLeast(1)
        val outputCount = if (outFps == srcFps) {
            sourceSpan
        } else {
            // duration in seconds * output fps
            max(1, ((sourceSpan.toDouble() / srcFps) * outFps).roundToInt())
        }

        // Precompute scene boundaries for O(1)-ish lookup per frame.
        data class SceneSpan(val scene: Scene, val globalStart: Int, val slots: Int)
        val spans = ArrayList<SceneSpan>()
        var cursor = 0
        project.scenes.forEach { scene ->
            val slots = getTotalSlots(scene)
            if (slots > 0) {
                spans.add(SceneSpan(scene, cursor, slots))
                cursor += slots
            }
        }

        return object : ExportFrameProvider {
            override val frameCount: Int = outputCount

            override fun createFrame(index: Int): Bitmap {
                val i = index.coerceIn(0, outputCount - 1)
                val sourceSlotFloat = if (outFps == srcFps) {
                    (safeStart + i).toFloat()
                } else {
                    // Map output timeline → source slots (fractional for camera).
                    val tSec = i.toDouble() / outFps
                    (safeStart + tSec * srcFps).toFloat()
                        .coerceIn(safeStart.toFloat(), safeEnd.toFloat() + 0.999f)
                }
                val sourceSlot = sourceSlotFloat.toInt().coerceIn(safeStart, safeEnd)
                val span = spans.firstOrNull { s ->
                    sourceSlot >= s.globalStart && sourceSlot < s.globalStart + s.slots
                } ?: spans.lastOrNull()
                    ?: return fallbackExportBitmap(project)
                val localSlot = (sourceSlot - span.globalStart).coerceIn(0, span.slots - 1)
                val localSlotFloat = (sourceSlotFloat - span.globalStart)
                    .coerceIn(0f, (span.slots - 1).toFloat() + 0.999f)

                val out = WorkspaceCompositor.renderSceneFrameStageBitmap(
                    scene = span.scene,
                    frameIndex = localSlot,
                    project = project,
                    backgroundMode = backgroundMode,
                    backgroundColor = backgroundColor,
                    cameraFrameSlot = localSlotFloat
                ) ?: return fallbackExportBitmap(project)
                // Prefer the composed bitmap when already immutable ARGB to
                // avoid a second full-canvas allocation. On copy failure keep
                // `out` so the original is not leaked.
                val copy = com.animation.libelulart.model.TiledLayerRaster.copyBitmap(
                    source = out,
                    config = Bitmap.Config.ARGB_8888,
                    isMutable = false
                )
                if (copy == null || copy === out) {
                    return out
                }
                if (!out.isRecycled) out.recycle()
                return copy
            }
        }
    }

    fun renderSceneFrameBatches(
        project: AnimationProject,
        backgroundMode: ExportBackgroundMode = ExportBackgroundMode.TRANSPARENT,
        backgroundColor: Int = DEFAULT_EXPORT_BACKGROUND_COLOR
    ): List<SceneFrameBatch> {
        return project.scenes.mapIndexedNotNull { index, scene ->
            val totalSlots = getTotalSlots(scene)
            if (totalSlots <= 0) return@mapIndexedNotNull null

            val frames = mutableListOf<Bitmap>()
            for (frameIndex in 0 until totalSlots) {
                val out = WorkspaceCompositor.renderSceneFrameStageBitmap(
                    scene = scene,
                    frameIndex = frameIndex,
                    project = project,
                    backgroundMode = backgroundMode,
                    backgroundColor = backgroundColor
                )
                    ?: Bitmap.createBitmap(project.canvasWidth, project.canvasHeight, Bitmap.Config.ARGB_8888)
                frames.add(out.copy(Bitmap.Config.ARGB_8888, false))
                out.recycle()
            }

            SceneFrameBatch(
                sceneIndex = index,
                sceneName = scene.name,
                frames = frames
            )
        }
    }

    private fun fallbackExportBitmap(project: AnimationProject): Bitmap {
        return com.animation.libelulart.model.TiledLayerRaster.createArgbBitmap(
            project.canvasWidth.coerceAtLeast(1),
            project.canvasHeight.coerceAtLeast(1)
        ) ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    fun getTotalSlots(project: AnimationProject): Int {
        return project.scenes.sumOf(::getTotalSlots)
    }

    fun getTotalSlots(scene: Scene): Int {
        val blocks = scene.blocks
        if (blocks.isEmpty()) return 0
        return blocks.maxOfOrNull { block ->
            block.timeIndex + block.frame.durationMultiplier.toInt().coerceAtLeast(1)
        } ?: 0
    }
}
