package com.animation.libelulart.test

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.animation.libelulart.export.WorkspaceCompositor
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.BrushSettings
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.Layer
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.model.TimelineBlock

object TestProjectFactory {

    fun project(
        name: String = "QA Project",
        canvasColor: Int = 0xFFFFFFFF.toInt(),
        fps: Int = 8,
        canvasWidth: Int = 4,
        canvasHeight: Int = 4,
        scenes: MutableList<Scene> = mutableListOf(scene())
    ): AnimationProject {
        return AnimationProject(
            name = name,
            scenes = scenes,
            activeSceneId = scenes.firstOrNull()?.id,
            fps = fps,
            canvasColor = canvasColor,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            workspaceWidth = canvasWidth * 3,
            workspaceHeight = canvasHeight * 3,
            stageLeft = canvasWidth,
            stageTop = canvasHeight,
            brushSettings = BrushSettings()
        )
    }

    fun scene(
        name: String = "Scene 1",
        blocks: MutableList<TimelineBlock> = mutableListOf(block())
    ): Scene {
        return Scene(name = name, blocks = blocks)
    }

    fun block(
        name: String = "Frame",
        timeIndex: Int = 0,
        laneIndex: Int = 0,
        zOrder: Int = laneIndex,
        frame: Frame = frame()
    ): TimelineBlock {
        return TimelineBlock(
            name = name,
            timeIndex = timeIndex,
            laneIndex = laneIndex,
            zOrder = zOrder,
            frame = frame
        )
    }

    fun frame(
        durationMs: Long = 125L,
        durationMultiplier: Float = 1f,
        layers: MutableList<Layer> = mutableListOf(emptyRasterLayer())
    ): Frame {
        return Frame(
            durationMs = durationMs,
            durationMultiplier = durationMultiplier,
            layers = layers
        )
    }

    fun emptyRasterLayer(
        name: String = "Drawing",
        opacity: Float = 1f,
        isVisible: Boolean = true,
        isLocked: Boolean = false,
        workspaceWidth: Int = 12,
        workspaceHeight: Int = 12
    ): Layer {
        return Layer(
            name = name,
            raster = TiledLayerRaster(workspaceWidth, workspaceHeight),
            opacity = opacity,
            isVisible = isVisible,
            isLocked = isLocked
        )
    }

    fun solidStageLayer(
        project: AnimationProject,
        color: Int,
        opacity: Float = 1f,
        isVisible: Boolean = true,
        rect: Rect = Rect(0, 0, project.canvasWidth, project.canvasHeight)
    ): Layer {
        val stageBitmap = Bitmap.createBitmap(
            project.canvasWidth.coerceAtLeast(1),
            project.canvasHeight.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        Canvas(stageBitmap).drawRect(rect, Paint().apply { this.color = color })
        return Layer(
            name = "Layer",
            bitmap = stageBitmap,
            opacity = opacity,
            isVisible = isVisible,
            raster = TiledLayerRaster.fromLegacyStageBitmap(
                stageBitmap = stageBitmap,
                workspaceWidth = project.workspaceWidth,
                workspaceHeight = project.workspaceHeight,
                stageLeft = project.stageLeft,
                stageTop = project.stageTop,
                stageWidth = project.canvasWidth,
                stageHeight = project.canvasHeight
            )
        ).also { layer ->
            WorkspaceCompositor.refreshLayerStageCache(layer, project)
        }
    }
}
