package com.animation.libelulart.viewmodel

import com.animation.libelulart.model.Layer
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TextLayerContent
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.model.TimelineBlock

internal sealed interface EditorHistoryEntry

internal data class RasterHistoryEntry(
    val sceneId: Long,
    val blockId: Long,
    val layerId: Long,
    val snapshot: TiledLayerRaster,
    val textContent: TextLayerContent? = null
) : EditorHistoryEntry

internal data class TimelineBlockLayoutState(
    val blockId: Long,
    val timeIndex: Int,
    val laneIndex: Int,
    val zOrder: Int,
    val durationUnits: Int
)

internal data class TimelineLayoutHistoryEntry(
    val sceneId: Long,
    val blockStates: List<TimelineBlockLayoutState>,
    val selectedBlockIds: Set<Long>,
    val focusedBlockId: Long?,
    val layerIndex: Int,
    val selectionModeActive: Boolean
) : EditorHistoryEntry

internal data class RasterHistoryTarget(
    val scene: Scene,
    val block: TimelineBlock,
    val layer: Layer,
    val layerIndex: Int
)
