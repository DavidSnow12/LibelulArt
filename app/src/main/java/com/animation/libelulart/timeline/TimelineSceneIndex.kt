package com.animation.libelulart.timeline

import com.animation.libelulart.model.TimelineBlock

internal data class TimelineSceneIndex(
    val sceneId: Long,
    val blocksById: Map<Long, TimelineBlock>,
    val durationUnitsByBlockId: Map<Long, Int>,
    val placementsSortedByTime: List<TimelineBlockPlacement>,
    val placementsSortedForRender: List<TimelineBlockPlacement>,
    val placementsByLane: Map<Int, List<TimelineBlockPlacement>>,
    val frameBlocks: List<List<TimelineBlock>>,
    val frameDurationUnits: List<Int>,
    val framePrimaryBlockIds: List<Long?>,
    val previewableBlockIds: Set<Long>,
    val frameCount: Int,
    val laneCount: Int,
    val maxBlockEnd: Int
)
