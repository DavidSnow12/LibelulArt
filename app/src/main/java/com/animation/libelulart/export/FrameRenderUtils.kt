package com.animation.libelulart.export

import android.graphics.Bitmap
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.durationUnits

object FrameRenderUtils {

    data class SceneFrameBatch(
        val sceneIndex: Int,
        val sceneName: String,
        val frames: List<Bitmap>
    )

    /**
     * Renderiza la animacion como una sola linea de tiempo.
     * Si el proyecto contiene varias escenas, concatena sus slots en el orden actual.
     */
    fun renderCompositedFrames(
        project: AnimationProject,
        backgroundMode: ExportBackgroundMode = ExportBackgroundMode.TRANSPARENT,
        backgroundColor: Int = DEFAULT_EXPORT_BACKGROUND_COLOR,
        rangeStart: Int = 0,
        rangeEnd: Int = getTotalSlots(project) - 1
    ): List<Bitmap> {
        val totalSlots = getTotalSlots(project)
        if (totalSlots <= 0) return emptyList()
        val safeStart = rangeStart.coerceIn(0, totalSlots - 1)
        val safeEnd = rangeEnd.coerceIn(safeStart, totalSlots - 1)

        val result = mutableListOf<Bitmap>()
        var globalSlotCursor = 0

        project.scenes.forEach { scene ->
            val sceneSlots = getTotalSlots(scene)
            if (sceneSlots <= 0) return@forEach

            val sceneStart = globalSlotCursor
            val sceneEndExclusive = sceneStart + sceneSlots
            globalSlotCursor = sceneEndExclusive

            if (safeEnd < sceneStart || safeStart >= sceneEndExclusive) return@forEach

            val localStart = (safeStart - sceneStart).coerceAtLeast(0)
            val localEnd = (safeEnd - sceneStart).coerceAtMost(sceneSlots - 1)
            for (frameIndex in localStart..localEnd) {
                val out = WorkspaceCompositor.renderSceneFrameStageBitmap(
                    scene = scene,
                    frameIndex = frameIndex,
                    project = project,
                    backgroundMode = backgroundMode,
                    backgroundColor = backgroundColor
                )
                    ?: Bitmap.createBitmap(project.canvasWidth, project.canvasHeight, Bitmap.Config.ARGB_8888)
                result.add(out.copy(Bitmap.Config.ARGB_8888, false))
                out.recycle()
            }
        }

        return result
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

    fun getTotalSlots(project: AnimationProject): Int {
        return project.scenes.sumOf(::getTotalSlots)
    }

    fun getTotalSlots(scene: Scene): Int {
        val blocks = scene.blocks
        if (blocks.isEmpty()) return 0
        return blocks.maxOfOrNull { block ->
            block.timeIndex + block.durationUnits()
        } ?: 0
    }
}
