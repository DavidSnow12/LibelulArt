package com.animation.libelulart.data.project

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.ImageBitmap
import com.animation.libelulart.export.WorkspaceCompositor
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.BrushSettings
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DEFAULT_CANVAS_COLOR
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.Layer
import com.animation.libelulart.model.LayerBitmapSource
import com.animation.libelulart.model.LayerSourceRef
import com.animation.libelulart.model.LayerTileSource
import com.animation.libelulart.model.LayerTileSourceEntry
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.SceneSelectionResolver
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.export.ExportBackgroundMode
import com.animation.libelulart.ui.preview.PreviewBitmapCache
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

data class ProjectSummary(
    val id: String,
    val name: String,
    val fps: Int,
    val canvasColor: Int,
    val activeSceneId: Long?,
    val activeSceneName: String,
    val sceneCount: Int,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val updatedAt: Long
)

class ProjectFileRepository(private val context: Context) {

    private data class LegacyLayerPayload(
        val id: Long,
        val name: String,
        val isVisible: Boolean,
        val isLocked: Boolean,
        val frames: List<Frame>
    )

    private data class ProjectGeometry(
        val canvasWidth: Int,
        val canvasHeight: Int,
        val workspaceWidth: Int,
        val workspaceHeight: Int,
        val stageLeft: Int,
        val stageTop: Int
    )

    private val prefs = context.getSharedPreferences("libelulart_prefs", Context.MODE_PRIVATE)
    private val projectsRoot = File(context.filesDir, "projects")

    init {
        if (!projectsRoot.exists()) projectsRoot.mkdirs()
    }

    fun generateProjectId(): String = "project_${System.currentTimeMillis()}"

    fun getLastOpenedProjectId(): String? = prefs.getString(KEY_LAST_PROJECT_ID, null)

    fun setLastOpenedProjectId(projectId: String) {
        prefs.edit().putString(KEY_LAST_PROJECT_ID, projectId).apply()
    }

    fun listProjects(): List<ProjectSummary> {
        return withProjectIoLock {
            val dirs = projectsRoot.listFiles()?.filter { it.isDirectory } ?: emptyList()
            dirs.mapNotNull { dir ->
                val jsonFile = File(dir, PROJECT_JSON)
                if (!jsonFile.exists()) return@mapNotNull null
                try {
                    val obj = JSONObject(jsonFile.readText())
                    val scenesArray = obj.optJSONArray("scenes")
                    val activeSceneId = obj.optLong("activeSceneId").takeIf { it != 0L }
                    val parsedSceneCount = scenesArray?.length()?.coerceAtLeast(0) ?: 0
                    val sceneCount = parsedSceneCount.coerceAtLeast(1)
                    val activeSceneName = resolveActiveSceneName(
                        scenesArray = scenesArray,
                        activeSceneId = activeSceneId
                    )
                    ProjectSummary(
                        id = dir.name,
                        name = obj.optString("name", dir.name),
                        fps = obj.optInt("fps", 8),
                        canvasColor = obj.optInt("canvasColor", DEFAULT_CANVAS_COLOR),
                        activeSceneId = activeSceneId,
                        activeSceneName = activeSceneName,
                        sceneCount = sceneCount,
                        canvasWidth = obj.optInt("canvasWidth", 1920),
                        canvasHeight = obj.optInt("canvasHeight", 1080),
                        updatedAt = jsonFile.lastModified()
                    )
                } catch (_: Exception) {
                    null
                }
            }.sortedByDescending { it.updatedAt }
        }
    }

    fun loadProjectThumbnail(
        projectId: String,
        updatedAt: Long,
        maxWidth: Int = 480,
        maxHeight: Int = 270
    ): ImageBitmap? {
        val cacheKey = "project_thumb_${projectId}_$updatedAt"
        PreviewBitmapCache.get(cacheKey)?.let { return it }

        return runCatching {
            val project = loadProject(projectId) ?: return null
            val composed = composeProjectPreview(project) ?: return null

            val targetWidth = maxWidth.coerceAtLeast(1)
            val targetHeight = maxHeight.coerceAtLeast(1)
            val scale = min(
                targetWidth.toFloat() / composed.width.toFloat(),
                targetHeight.toFloat() / composed.height.toFloat()
            )
            val previewWidth = maxOf(1, (composed.width * scale).roundToInt())
            val previewHeight = maxOf(1, (composed.height * scale).roundToInt())
            val scaled = if (composed.width == previewWidth && composed.height == previewHeight) {
                composed
            } else {
                Bitmap.createScaledBitmap(composed, previewWidth, previewHeight, true).also {
                    if (!composed.isRecycled) composed.recycle()
                }
            }

            PreviewBitmapCache.putBitmap(cacheKey, scaled)
        }.getOrNull()
    }

    fun loadLastOpenedProject(): Pair<String, AnimationProject>? {
        val id = getLastOpenedProjectId() ?: return null
        val project = loadProject(id) ?: return null
        return id to project
    }

    fun saveProject(projectId: String, project: AnimationProject): Boolean {
        return withProjectIoLock {
            runCatching {
                val projectDir = File(projectsRoot, projectId)
                val framesDir = File(projectDir, "frames")
                framesDir.mkdirs()

                val projectJson = JSONObject().apply {
                    put("id", project.id)
                    put("name", project.name)
                    put("activeSceneId", project.activeSceneId)
                    put("fps", project.fps)
                    put("canvasColor", project.canvasColor)
                    put("canvasWidth", project.canvasWidth)
                    put("canvasHeight", project.canvasHeight)
                    put("workspaceWidth", project.workspaceWidth)
                    put("workspaceHeight", project.workspaceHeight)
                    put("stageLeft", project.stageLeft)
                    put("stageTop", project.stageTop)
                    put("brushSettings", brushSettingsToJson(project.brushSettings))
                    put("penToolSettings", brushSettingsToJson(project.penToolSettings))
                    put("brushToolSettings", brushSettingsToJson(project.brushToolSettings))
                    put("eraserToolSettings", brushSettingsToJson(project.eraserToolSettings))
                    put("scenes", JSONArray().apply {
                        project.scenes.forEachIndexed { sceneIndex, scene ->
                            put(sceneToJson(scene, sceneIndex, framesDir, project))
                        }
                    })
                }

                if (!projectDir.exists()) projectDir.mkdirs()
                File(projectDir, PROJECT_JSON).writeText(projectJson.toString())
                true
            }.getOrDefault(false)
        }
    }

    fun loadProject(projectId: String): AnimationProject? {
        return withProjectIoLock {
            runCatching {
                val projectDir = File(projectsRoot, projectId)
                val jsonFile = File(projectDir, PROJECT_JSON)
                if (!jsonFile.exists()) return@withProjectIoLock null

                val obj = JSONObject(jsonFile.readText())
                val geometry = geometryFromJson(obj)
                val scenesArray = obj.optJSONArray("scenes") ?: JSONArray()
                val scenes = mutableListOf<Scene>()
                for (i in 0 until scenesArray.length()) {
                    val sceneObj = scenesArray.getJSONObject(i)
                    scenes.add(sceneFromJson(sceneObj, projectDir, geometry))
                }

                val legacyBrushSettings = brushSettingsFromJson(obj.optJSONObject("brushSettings"))
                val penToolSettings = brushSettingsFromJson(
                    obj = obj.optJSONObject("penToolSettings"),
                    fallback = legacyBrushSettings.copy(tool = DrawingTool.PEN)
                )
                val brushToolSettings = brushSettingsFromJson(
                    obj = obj.optJSONObject("brushToolSettings"),
                    fallback = legacyBrushSettings.copy(tool = DrawingTool.BRUSH)
                )
                val eraserToolSettings = brushSettingsFromJson(
                    obj = obj.optJSONObject("eraserToolSettings"),
                    fallback = legacyBrushSettings.copy(tool = DrawingTool.ERASER)
                )

                AnimationProject(
                    id = obj.optLong("id", System.nanoTime()),
                    name = obj.optString("name", "Proyecto"),
                    scenes = if (scenes.isEmpty()) mutableListOf(Scene()) else scenes,
                    activeSceneId = obj.optLong("activeSceneId").takeIf { it != 0L },
                    fps = obj.optInt("fps", 8),
                    canvasColor = obj.optInt("canvasColor", DEFAULT_CANVAS_COLOR),
                    canvasWidth = geometry.canvasWidth,
                    canvasHeight = geometry.canvasHeight,
                    workspaceWidth = geometry.workspaceWidth,
                    workspaceHeight = geometry.workspaceHeight,
                    stageLeft = geometry.stageLeft,
                    stageTop = geometry.stageTop,
                    brushSettings = legacyBrushSettings,
                    penToolSettings = penToolSettings,
                    brushToolSettings = brushToolSettings,
                    eraserToolSettings = eraserToolSettings
                )
            }.getOrNull()
        }
    }

    private fun composeProjectPreview(project: AnimationProject): Bitmap? {
        val scene = SceneSelectionResolver.resolveActiveScene(project) ?: return null
        val firstTimeIndex = scene.blocks.minOfOrNull { it.timeIndex } ?: 0
        return WorkspaceCompositor.renderSceneFrameStageBitmap(
            scene = scene,
            frameIndex = firstTimeIndex,
            project = project,
            backgroundMode = ExportBackgroundMode.SOLID_COLOR,
            backgroundColor = project.canvasColor
        )
    }

    fun renameProject(projectId: String, newName: String): Boolean {
        return withProjectIoLock {
            runCatching {
                val projectDir = File(projectsRoot, projectId)
                val jsonFile = File(projectDir, PROJECT_JSON)
                if (!jsonFile.exists()) return@withProjectIoLock false
                val obj = JSONObject(jsonFile.readText())
                obj.put("name", newName)
                jsonFile.writeText(obj.toString())
                true
            }.getOrDefault(false)
        }
    }

    fun updateProjectFps(projectId: String, fps: Int): Boolean {
        return withProjectIoLock {
            runCatching {
                val projectDir = File(projectsRoot, projectId)
                val jsonFile = File(projectDir, PROJECT_JSON)
                if (!jsonFile.exists()) return@withProjectIoLock false
                val obj = JSONObject(jsonFile.readText())
                obj.put("fps", fps)
                jsonFile.writeText(obj.toString())
                true
            }.getOrDefault(false)
        }
    }

    fun updateProjectMetadata(
        projectId: String,
        name: String,
        fps: Int,
        canvasColor: Int
    ): Boolean {
        return withProjectIoLock {
            runCatching {
                val projectDir = File(projectsRoot, projectId)
                val jsonFile = File(projectDir, PROJECT_JSON)
                if (!jsonFile.exists()) return@withProjectIoLock false
                val obj = JSONObject(jsonFile.readText())
                obj.put("name", name)
                obj.put("fps", fps)
                obj.put("canvasColor", canvasColor)
                jsonFile.writeText(obj.toString())
                true
            }.getOrDefault(false)
        }
    }

    fun deleteProject(projectId: String): Boolean {
        return withProjectIoLock {
            val dir = File(projectsRoot, projectId)
            if (!dir.exists()) return@withProjectIoLock false
            dir.deleteRecursively()
        }
    }

    private fun sceneToJson(
        scene: Scene,
        sceneIndex: Int,
        framesDir: File,
        project: AnimationProject
    ): JSONObject {
        return JSONObject().apply {
            put("id", scene.id)
            put("name", scene.name)
            put("blocks", JSONArray().apply {
                scene.blocks.forEachIndexed { blockIndex, block ->
                    put(blockToJson(block, sceneIndex, blockIndex, framesDir, project))
                }
            })
        }
    }

    private fun blockToJson(
        block: TimelineBlock,
        sceneIndex: Int,
        blockIndex: Int,
        framesDir: File,
        project: AnimationProject
    ): JSONObject {
        return JSONObject().apply {
            put("id", block.id)
            put("name", block.name)
            put("timeIndex", block.timeIndex)
            put("laneIndex", block.laneIndex)
            put("zOrder", block.zOrder)
            put("frame", frameToJson(block.frame, sceneIndex, blockIndex, framesDir, project))
        }
    }

    private fun frameToJson(
        frame: Frame,
        sceneIndex: Int,
        blockIndex: Int,
        framesDir: File,
        project: AnimationProject
    ): JSONObject {
        return JSONObject().apply {
            put("id", frame.id)
            put("activeLayerId", frame.activeLayerId)
            put("durationMs", frame.durationMs)
            put("durationMultiplier", frame.durationMultiplier)
            put("layers", JSONArray().apply {
                frame.layers.forEachIndexed { layerIndex, layer ->
                    put(layerToJson(layer, sceneIndex, blockIndex, layerIndex, framesDir, project))
                }
            })
        }
    }

    private fun layerToJson(
        layer: Layer,
        sceneIndex: Int,
        blockIndex: Int,
        layerIndex: Int,
        framesDir: File,
        project: AnimationProject
    ): JSONObject {
        val sourceRef = layer.sourceRef
        val raster = layer.raster ?: layer.bitmap?.let {
            TiledLayerRaster.fromLegacyStageBitmap(
                stageBitmap = it,
                workspaceWidth = project.workspaceWidth,
                workspaceHeight = project.workspaceHeight,
                stageLeft = project.stageLeft,
                stageTop = project.stageTop,
                stageWidth = project.canvasWidth,
                stageHeight = project.canvasHeight
            )
        }

        return JSONObject().apply {
            put("id", layer.id)
            put("name", layer.name)
            put("opacity", layer.opacity)
            put("isVisible", layer.isVisible)
            put("isLocked", layer.isLocked)
            when {
                sourceRef is LayerBitmapSource -> {
                    put("bitmapPath", sourceRef.relativePath)
                    put("tiles", JSONArray())
                }

                sourceRef is LayerTileSource -> {
                    put("bitmapPath", JSONObject.NULL)
                    put("tiles", JSONArray().apply {
                        sourceRef.tiles.forEach { tile ->
                            put(JSONObject().apply {
                                put("x", tile.column)
                                put("y", tile.row)
                                put("path", tile.relativePath)
                            })
                        }
                    })
                }

                raster != null -> {
                    put("bitmapPath", JSONObject.NULL)
                    put("tiles", JSONArray().apply {
                        raster.forEachTile { coord, bitmap ->
                            val relativePath =
                                "frames/s${sceneIndex}_b${blockIndex}_l${layerIndex}_t${coord.column}_${coord.row}.png"
                            val outFile = File(framesDir.parentFile, relativePath)
                            outFile.parentFile?.mkdirs()
                            saveBitmapPng(bitmap, outFile)
                            put(JSONObject().apply {
                                put("x", coord.column)
                                put("y", coord.row)
                                put("path", relativePath)
                            })
                        }
                    })
                }

                else -> {
                    put("bitmapPath", JSONObject.NULL)
                    put("tiles", JSONArray())
                }
            }
        }
    }

    private fun sceneFromJson(obj: JSONObject, projectDir: File, geometry: ProjectGeometry): Scene {
        val legacyLayersArray = obj.optJSONArray("layers")
        if (legacyLayersArray != null && legacyLayersArray.length() > 0) {
            return legacySceneFromJson(obj, legacyLayersArray, projectDir, geometry)
        }

        val blocksArray = obj.optJSONArray("blocks")
        if (blocksArray != null && blocksArray.length() > 0) {
            val blocks = mutableListOf<TimelineBlock>()
            for (i in 0 until blocksArray.length()) {
                blocks.add(blockFromJson(blocksArray.getJSONObject(i), projectDir, geometry))
            }
            return Scene(
                id = obj.optLong("id", System.nanoTime()),
                name = obj.optString("name", "Scene"),
                blocks = if (blocks.isEmpty()) mutableListOf(TimelineBlock()) else blocks
            )
        }

        val tracksArray = obj.optJSONArray("tracks")
        if (tracksArray != null && tracksArray.length() > 0) {
            val blocks = mutableListOf<TimelineBlock>()
            for (i in 0 until tracksArray.length()) {
                blocks.addAll(blocksFromTrackJson(tracksArray.getJSONObject(i), i, projectDir, geometry))
            }
            return Scene(
                id = obj.optLong("id", System.nanoTime()),
                name = obj.optString("name", "Scene"),
                blocks = if (blocks.isEmpty()) mutableListOf(TimelineBlock()) else blocks
            )
        }

        val framesArray = obj.optJSONArray("frames") ?: JSONArray()
        val blocks = mutableListOf<TimelineBlock>()
        for (i in 0 until framesArray.length()) {
            blocks.add(
                TimelineBlock(
                    name = "Frame ${i + 1}",
                    timeIndex = i,
                    laneIndex = 0,
                    zOrder = 0,
                    frame = frameFromJson(framesArray.getJSONObject(i), projectDir, geometry)
                )
            )
        }
        return Scene(
            id = obj.optLong("id", System.nanoTime()),
            name = obj.optString("name", "Scene"),
            blocks = if (blocks.isEmpty()) mutableListOf(TimelineBlock()) else blocks
        )
    }

    private fun blockFromJson(obj: JSONObject, projectDir: File, geometry: ProjectGeometry): TimelineBlock {
        return TimelineBlock(
            id = obj.optLong("id", System.nanoTime()),
            name = obj.optString("name", "Frame"),
            timeIndex = obj.optInt("timeIndex", 0).coerceAtLeast(0),
            laneIndex = obj.optInt("laneIndex", 0).coerceAtLeast(0),
            zOrder = obj.optInt("zOrder", obj.optInt("laneIndex", 0)),
            frame = frameFromJson(obj.optJSONObject("frame") ?: JSONObject(), projectDir, geometry)
        )
    }

    private fun blocksFromTrackJson(
        obj: JSONObject,
        trackIndex: Int,
        projectDir: File,
        geometry: ProjectGeometry
    ): List<TimelineBlock> {
        val framesArray = obj.optJSONArray("frames") ?: JSONArray()
        val trackName = obj.optString("name", "Track ${trackIndex + 1}")
        val blocks = mutableListOf<TimelineBlock>()
        for (i in 0 until framesArray.length()) {
            blocks.add(
                TimelineBlock(
                    name = "$trackName ${i + 1}",
                    timeIndex = i,
                    laneIndex = trackIndex,
                    zOrder = trackIndex,
                    frame = frameFromJson(framesArray.getJSONObject(i), projectDir, geometry)
                )
            )
        }
        return blocks
    }

    private fun legacySceneFromJson(
        obj: JSONObject,
        layersArray: JSONArray,
        projectDir: File,
        geometry: ProjectGeometry
    ): Scene {
        val legacyLayers = mutableListOf<LegacyLayerPayload>()
        var maxFrameCount = 0

        for (i in 0 until layersArray.length()) {
            val layerObj = layersArray.getJSONObject(i)
            val framesJson = layerObj.optJSONArray("frames") ?: JSONArray()
            val frames = mutableListOf<Frame>()
            for (j in 0 until framesJson.length()) {
                frames.add(legacyFrameFromJson(framesJson.getJSONObject(j), projectDir, geometry))
            }
            maxFrameCount = maxOf(maxFrameCount, frames.size)
            legacyLayers.add(
                LegacyLayerPayload(
                    id = layerObj.optLong("id", System.nanoTime()),
                    name = layerObj.optString("name", "Drawing"),
                    isVisible = layerObj.optBoolean("isVisible", true),
                    isLocked = layerObj.optBoolean("isLocked", false),
                    frames = frames
                )
            )
        }

        val convertedFrames = MutableList(maxFrameCount.coerceAtLeast(1)) { frameIndex ->
            val layers = legacyLayers.map { legacyLayer ->
                val legacyFrame = legacyLayer.frames.getOrNull(frameIndex)
                Layer(
                    id = if (legacyFrame != null) legacyLayer.id + frameIndex else System.nanoTime(),
                    name = legacyLayer.name,
                    bitmap = legacyFrame?.layers?.firstOrNull()?.bitmap,
                    raster = legacyFrame?.layers?.firstOrNull()?.raster,
                    isVisible = legacyLayer.isVisible,
                    isLocked = legacyLayer.isLocked,
                    sourceRef = legacyFrame?.layers?.firstOrNull()?.sourceRef
                )
            }.toMutableList()

            val durationMs = legacyLayers.firstNotNullOfOrNull { it.frames.getOrNull(frameIndex)?.durationMs } ?: 125L
            val durationMultiplier = legacyLayers.firstNotNullOfOrNull { it.frames.getOrNull(frameIndex)?.durationMultiplier } ?: 1f

            Frame(
                id = legacyLayers.firstNotNullOfOrNull { it.frames.getOrNull(frameIndex)?.id } ?: System.nanoTime(),
                layers = layers,
                durationMs = durationMs,
                durationMultiplier = durationMultiplier
            )
        }

        return Scene(
            id = obj.optLong("id", System.nanoTime()),
            name = obj.optString("name", "Scene"),
            blocks = convertedFrames.mapIndexed { frameIndex, frame ->
                TimelineBlock(
                    name = "Frame ${frameIndex + 1}",
                    timeIndex = frameIndex,
                    laneIndex = 0,
                    zOrder = 0,
                    frame = frame
                )
            }.toMutableList()
        )
    }

    private fun legacyFrameFromJson(obj: JSONObject, projectDir: File, geometry: ProjectGeometry): Frame {
        val path = obj.optString("bitmapPath", "")
        val sourceRef = bitmapSourceFromPath(projectDir, path)
        val layer = Layer(sourceRef = sourceRef)
        return Frame(
            id = obj.optLong("id", System.nanoTime()),
            layers = mutableListOf(layer),
            activeLayerId = layer.id,
            durationMs = obj.optLong("durationMs", 125L),
            durationMultiplier = obj.optDouble("durationMultiplier", 1.0).toFloat()
        )
    }

    private fun frameFromJson(obj: JSONObject, projectDir: File, geometry: ProjectGeometry): Frame {
        val layersArray = obj.optJSONArray("layers") ?: JSONArray()
        val layers = mutableListOf<Layer>()
        for (i in 0 until layersArray.length()) {
            layers.add(layerFromJson(layersArray.getJSONObject(i), projectDir, geometry))
        }
        val resolvedLayers = if (layers.isEmpty()) mutableListOf(Layer()) else layers
        val resolvedActiveLayerId = obj.optLong("activeLayerId")
            .takeIf { it != 0L && resolvedLayers.any { layer -> layer.id == it } }
            ?: resolvedLayers.firstOrNull()?.id
        return Frame(
            id = obj.optLong("id", System.nanoTime()),
            layers = resolvedLayers,
            activeLayerId = resolvedActiveLayerId,
            durationMs = obj.optLong("durationMs", 125L),
            durationMultiplier = obj.optDouble("durationMultiplier", 1.0).toFloat()
        )
    }

    private fun layerFromJson(obj: JSONObject, projectDir: File, geometry: ProjectGeometry): Layer {
        val path = obj.optString("bitmapPath", "")
        val tilesArray = obj.optJSONArray("tiles")
        val sourceRef = tileSourceFromJson(projectDir, tilesArray)
            ?: bitmapSourceFromPath(projectDir, path)

        return Layer(
            id = obj.optLong("id", System.nanoTime()),
            name = obj.optString("name", "Drawing"),
            opacity = obj.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f),
            isVisible = obj.optBoolean("isVisible", true),
            isLocked = obj.optBoolean("isLocked", false),
            sourceRef = sourceRef
        )
    }

    private fun bitmapSourceFromPath(projectDir: File, relativePath: String): LayerBitmapSource? {
        if (relativePath.isBlank() || relativePath == "null") return null
        return LayerBitmapSource(
            file = File(projectDir, relativePath),
            relativePath = relativePath
        )
    }

    private fun tileSourceFromJson(projectDir: File, tilesArray: JSONArray?): LayerSourceRef? {
        if (tilesArray == null || tilesArray.length() == 0) return null
        val tiles = buildList {
            for (index in 0 until tilesArray.length()) {
                val tileObj = tilesArray.optJSONObject(index) ?: continue
                val relativePath = tileObj.optString("path", "")
                if (relativePath.isBlank()) continue
                add(
                    LayerTileSourceEntry(
                        column = tileObj.optInt("x", 0),
                        row = tileObj.optInt("y", 0),
                        file = File(projectDir, relativePath),
                        relativePath = relativePath
                    )
                )
            }
        }
        return if (tiles.isEmpty()) null else LayerTileSource(tiles)
    }

    private fun saveBitmapPng(bitmap: Bitmap, outFile: File) {
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            fos.flush()
        }
    }

    private fun brushSettingsToJson(settings: BrushSettings): JSONObject {
        return JSONObject().apply {
            put("color", settings.color)
            put("size", settings.size)
            put("opacity", settings.opacity)
            put("tool", settings.tool.name)
            put("pressureSizeEnabled", settings.pressureSizeEnabled)
            put("pressureOpacityEnabled", settings.pressureOpacityEnabled)
            put("stabilization", settings.stabilization)
            put("smoothing", settings.smoothing)
            put("shape", settings.shape.name)
            put("spacing", settings.spacing)
            put("customTexturePath", settings.customTexturePath)
        }
    }

    private fun brushSettingsFromJson(
        obj: JSONObject?,
        fallback: BrushSettings = BrushSettings()
    ): BrushSettings {
        if (obj == null) return fallback
        val tool = runCatching { DrawingTool.valueOf(obj.optString("tool", DrawingTool.PEN.name)) }
            .getOrDefault(fallback.tool)
        val shape = runCatching { BrushShape.valueOf(obj.optString("shape", BrushShape.ROUND.name)) }
            .getOrDefault(fallback.shape)
        return BrushSettings(
            color = obj.optInt("color", fallback.color),
            size = obj.optDouble("size", fallback.size.toDouble()).toFloat(),
            opacity = obj.optDouble("opacity", fallback.opacity.toDouble()).toFloat(),
            tool = tool,
            pressureSizeEnabled = obj.optBoolean("pressureSizeEnabled", fallback.pressureSizeEnabled),
            pressureOpacityEnabled = obj.optBoolean("pressureOpacityEnabled", fallback.pressureOpacityEnabled),
            stabilization = obj.optDouble("stabilization", fallback.stabilization.toDouble()).toFloat(),
            smoothing = obj.optDouble("smoothing", fallback.smoothing.toDouble()).toFloat(),
            shape = shape,
            spacing = obj.optDouble("spacing", fallback.spacing.toDouble()).toFloat(),
            customTexturePath = obj.optString("customTexturePath").takeIf { it.isNotBlank() } ?: fallback.customTexturePath
        )
    }

    private companion object {
        const val KEY_LAST_PROJECT_ID = "last_project_id"
        const val PROJECT_JSON = "project.json"
        private val sharedProjectIoLock = Any()
    }

    private inline fun <T> withProjectIoLock(action: () -> T): T = synchronized(sharedProjectIoLock, action)

    private fun resolveActiveSceneName(
        scenesArray: JSONArray?,
        activeSceneId: Long?
    ): String {
        if (scenesArray == null || scenesArray.length() == 0) {
            return "Scene 1"
        }

        var firstSceneName = "Scene 1"
        for (index in 0 until scenesArray.length()) {
            val sceneObj = scenesArray.optJSONObject(index) ?: continue
            val sceneName = sceneObj.optString("name", "Scene ${index + 1}")
            if (index == 0) {
                firstSceneName = sceneName
            }
            if (activeSceneId != null && sceneObj.optLong("id") == activeSceneId) {
                return sceneName
            }
        }
        return firstSceneName
    }

    private fun geometryFromJson(obj: JSONObject): ProjectGeometry {
        val canvasWidth = obj.optInt("canvasWidth", 1920).coerceAtLeast(1)
        val canvasHeight = obj.optInt("canvasHeight", 1080).coerceAtLeast(1)
        val workspaceWidth = obj.optInt("workspaceWidth", canvasWidth * 3).coerceAtLeast(canvasWidth)
        val workspaceHeight = obj.optInt("workspaceHeight", canvasHeight * 3).coerceAtLeast(canvasHeight)
        val stageLeft = obj.optInt("stageLeft", canvasWidth).coerceIn(0, (workspaceWidth - canvasWidth).coerceAtLeast(0))
        val stageTop = obj.optInt("stageTop", canvasHeight).coerceIn(0, (workspaceHeight - canvasHeight).coerceAtLeast(0))
        return ProjectGeometry(
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            workspaceWidth = workspaceWidth,
            workspaceHeight = workspaceHeight,
            stageLeft = stageLeft,
            stageTop = stageTop
        )
    }
}
