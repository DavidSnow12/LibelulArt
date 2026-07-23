package com.animation.libelulart.data.project

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.ImageBitmap
import com.animation.libelulart.export.WorkspaceCompositor
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.AudioClip
import com.animation.libelulart.model.BrushSettings
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DEFAULT_CANVAS_COLOR
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.Layer
import com.animation.libelulart.model.LayerBitmapSource
import com.animation.libelulart.model.LayerBlendMode
import com.animation.libelulart.model.LayerSourceRef
import com.animation.libelulart.model.LayerTileSource
import com.animation.libelulart.model.LayerTileSourceEntry
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.SceneSelectionResolver
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.model.TimelineMarker
import com.animation.libelulart.model.TextLayerContent
import com.animation.libelulart.model.TextAlignMode
import com.animation.libelulart.model.BubbleShape
import com.animation.libelulart.model.BubbleTailAnchor
import com.animation.libelulart.model.CameraKeyframe
import com.animation.libelulart.model.LayerFilter
import com.animation.libelulart.model.LayerFilterType
import com.animation.libelulart.export.ExportBackgroundMode
import com.animation.libelulart.ui.preview.PreviewBitmapCache
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.FileOutputStream
import android.util.Log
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

/**
 * Summary of a project whose `project.json` could not be parsed.
 * BUG-18.20: previously these projects were silently dropped from
 * the list with no log and no recovery path; the repository now
 * exposes them via [ProjectFileRepository.corruptedProjects] so the
 * UI / diagnostics can surface a "this project is corrupted" message
 * and the user can delete or restore from autosave.
 */
data class ProjectCorruptionSummary(
    val id: String,
    val reason: String,
    val lastModified: Long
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

    /**
     * BUG-18.20: list of projects detected as corrupted during the
     * last [listProjects] call. Reset on every [listProjects] invocation.
     */
    var corruptedProjects: List<ProjectCorruptionSummary> = emptyList()
        private set

    init {
        if (!projectsRoot.exists()) projectsRoot.mkdirs()
    }

    fun generateProjectId(): String = "project_${System.currentTimeMillis()}"

    /**
     * Returns the on-disk directory for [projectId]. The directory may not
     * exist yet for freshly generated ids; callers should `mkdirs()` before
     * writing. Used by Fase 17 text-layer font resolution.
     */
    fun getProjectDir(projectId: String): File = File(projectsRoot, projectId)

    fun getLastOpenedProjectId(): String? = prefs.getString(KEY_LAST_PROJECT_ID, null)

    fun setLastOpenedProjectId(projectId: String) {
        prefs.edit().putString(KEY_LAST_PROJECT_ID, projectId).apply()
    }

    fun listProjects(): List<ProjectSummary> {
        return withProjectIoLock {
            val dirs = projectsRoot.listFiles()?.filter { it.isDirectory } ?: emptyList()
            val corrupted = mutableListOf<ProjectCorruptionSummary>()
            val ok = dirs.mapNotNull { dir ->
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
                } catch (e: Exception) {
                    // BUG-18.20: surface the corruption instead of
                    // silently swallowing it so the user can recover.
                    Log.w(TAG, "Project '${dir.name}' failed to listProjects: ${e.message}")
                    corrupted.add(
                        ProjectCorruptionSummary(
                            id = dir.name,
                            reason = e.message ?: e.javaClass.simpleName,
                            lastModified = jsonFile.lastModified()
                        )
                    )
                    null
                }
            }.sortedByDescending { it.updatedAt }
            corruptedProjects = corrupted
            ok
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

    fun loadProjectFrames(
        projectId: String,
        updatedAt: Long,
        maxWidth: Int = 480,
        maxHeight: Int = 270
    ): List<ImageBitmap> {
        return runCatching {
            val project = loadProject(projectId) ?: return emptyList()
            val scene = SceneSelectionResolver.resolveActiveScene(project) ?: return emptyList()
            val timeIndices = scene.blocks.map { it.timeIndex }.distinct().sorted()

            timeIndices.mapNotNull { timeIndex ->
                val cacheKey = "project_frame_${projectId}_${updatedAt}_$timeIndex"
                PreviewBitmapCache.get(cacheKey)?.let { return@mapNotNull it }

                runCatching {
                    val composed = WorkspaceCompositor.renderSceneFrameStageBitmap(
                        scene = scene,
                        frameIndex = timeIndex,
                        project = project,
                        backgroundMode = ExportBackgroundMode.SOLID_COLOR,
                        backgroundColor = project.canvasColor
                    ) ?: return@mapNotNull null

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
        }.getOrDefault(emptyList())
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
                    put("schemaVersion", CURRENT_SCHEMA_VERSION)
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
                val json = projectJson.toString()
                val written = writeJsonAtomic(File(projectDir, PROJECT_JSON), json)
                // BUG-18.5: sweep orphan tiles only after the JSON has been
                // atomically written, so we never delete a tile that the
                // (failed/partial) manifest still references.
                if (written) sweepOrphanTiles(projectDir, framesDir, projectJson)
                written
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
                val schemaVersion = obj.optInt("schemaVersion", 0)
                if (schemaVersion > CURRENT_SCHEMA_VERSION) {
                    Log.w(TAG, "Project schemaVersion=$schemaVersion is newer than supported=$CURRENT_SCHEMA_VERSION, attempting best-effort load")
                }
                val geometry = geometryFromJson(obj)
                val scenesArray = obj.optJSONArray("scenes") ?: JSONArray()
                val scenes = mutableListOf<Scene>()
                for (i in 0 until scenesArray.length()) {
                    val sceneObj = scenesArray.getJSONObject(i)
                    scenes.add(sceneFromJson(sceneObj, projectDir, geometry))
                }

                val fps = obj.optInt("fps", 8).coerceAtLeast(1)
                scenes.forEach { migrateLegacyAudioBlocks(it, fps) }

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
                writeJsonAtomic(jsonFile, obj.toString())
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
                writeJsonAtomic(jsonFile, obj.toString())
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
                writeJsonAtomic(jsonFile, obj.toString())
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
            put("markers", JSONArray().apply {
                scene.markers.forEach { marker ->
                    put(JSONObject().apply {
                        put("id", marker.id)
                        put("name", marker.name)
                        put("timeSlot", marker.timeSlot)
                        put("color", marker.color)
                    })
                }
            })
            put("audioClips", JSONArray().apply {
                scene.audioClips.forEach { clip ->
                    put(JSONObject().apply {
                        put("id", clip.id)
                        put("name", clip.name)
                        put("fileName", clip.fileName)
                        put("startSlot", clip.startSlot)
                        put("startOffsetMs", clip.startOffsetMs)
                        put("volume", clip.volume.toDouble())
                        put("muted", clip.muted)
                        put("loop", clip.loop)
                        put("durationMs", clip.durationMs)
                    })
                }
            })
            // Fase 9: camera keyframes (opt-in; empty = identity)
            put("cameraKeyframes", JSONArray().apply {
                scene.cameraKeyframes.forEach { kf ->
                    put(cameraKeyframeToJson(kf))
                }
            })
        }
    }

    private fun cameraKeyframeToJson(kf: CameraKeyframe): JSONObject =
        JSONObject().apply {
            put("id", kf.id)
            put("timeSlot", kf.timeSlot)
            put("panX", kf.panX.toDouble())
            put("panY", kf.panY.toDouble())
            put("zoom", kf.zoom.toDouble())
            put("rotationDeg", kf.rotationDeg.toDouble())
        }

    private fun cameraKeyframeFromJson(obj: JSONObject): CameraKeyframe =
        CameraKeyframe(
            id = obj.optLong("id", System.nanoTime()),
            timeSlot = obj.optInt("timeSlot", 0).coerceAtLeast(0),
            panX = obj.optDouble("panX", 0.0).toFloat(),
            panY = obj.optDouble("panY", 0.0).toFloat(),
            zoom = obj.optDouble("zoom", 1.0).toFloat().coerceAtLeast(0.01f),
            rotationDeg = obj.optDouble("rotationDeg", 0.0).toFloat()
        )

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
            put("isAudio", block.isAudio)
            block.audioClipId?.let { put("audioClipId", it) }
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
            put("blendMode", layer.blendMode.name)
            if (layer.filter.isActive || layer.filter.type != LayerFilterType.NONE) {
                put("filter", JSONObject().apply {
                    put("type", layer.filter.type.name)
                    put("amount", layer.filter.amount.toDouble())
                })
            }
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
                            // BUG-18.6: include a short hash of the layer id
                            // so two layers that share (sceneIndex, blockIndex,
                            // layerIndex) after undo/redo or reordering can't
                            // collide on disk. The legacy format is preserved
                            // for the index-only reader migration path.
                            val layerHash = layerIdHash(layer.id)
                            val relativePath =
                                "${framesDir.name}/s${sceneIndex}_b${blockIndex}_l${layerIndex}_h${layerHash}_t${coord.column}_${coord.row}.png"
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

            // Fase 17: editable text content (backward-compatible opt-in)
            textContentToJson(layer.textContent)?.let { put("textContent", it) }
        }
    }

    /**
     * Serializes [textContent] to JSON. Returns null when [textContent] is
     * null so the field is omitted entirely in legacy layers (keeping the
     * JSON format forward-compatible without bumping schemaVersion).
     */
    private fun textContentToJson(content: TextLayerContent?): JSONObject? {
        if (content == null) return null
        return JSONObject().apply {
            put("text", content.text)
            put("fontFamily", content.fontFamily)
            put("fontPathRelativeToProject", content.fontPathRelativeToProject ?: JSONObject.NULL)
            put("fontStyle", content.fontStyle)
            put("sizeSp", content.sizeSp)
            put("color", content.color)
            put("align", content.align.name)
            put("backgroundBubble", content.backgroundBubble.name)
            put("bubbleColor", content.bubbleColor)
            put("bubbleStrokeColor", content.bubbleStrokeColor)
            put("bubbleStrokeWidth", content.bubbleStrokeWidth)
            put("bubblePadding", content.bubblePadding)
            put("maxLines", content.maxLines)
            put("tailAnchorXRatio", content.tailAnchor.xRatio)
            put("tailAnchorYRatio", content.tailAnchor.yRatio)
        }
    }

    /**
     * Deserializes [textContent] from JSON. Returns null when the field is
     * missing or null so legacy layers keep loading unchanged.
     */
    private fun textContentFromJson(layerObj: JSONObject): TextLayerContent? {
        val obj = layerObj.optJSONObject("textContent") ?: return null
        val alignStr = obj.optString("align", TextAlignMode.LEFT.name)
        val align = runCatching { TextAlignMode.valueOf(alignStr) }.getOrDefault(TextAlignMode.LEFT)
        val bubbleStr = obj.optString("backgroundBubble", BubbleShape.NONE.name)
        val bubble = runCatching { BubbleShape.valueOf(bubbleStr) }.getOrDefault(BubbleShape.NONE)
        val fontPath = obj.opt("fontPathRelativeToProject")
        val fontPathStr = if (fontPath != null && fontPath != JSONObject.NULL) fontPath.toString() else null
        return TextLayerContent(
            text = obj.optString("text", ""),
            fontFamily = obj.optString("fontFamily", "sans-serif"),
            fontPathRelativeToProject = fontPathStr,
            fontStyle = obj.optInt("fontStyle", 0),
            sizeSp = obj.optDouble("sizeSp", 48.0).toFloat(),
            color = obj.optInt("color", 0xFF000000.toInt()),
            align = align,
            backgroundBubble = bubble,
            bubbleColor = obj.optInt("bubbleColor", 0xFFFFFFFF.toInt()),
            bubbleStrokeColor = obj.optInt("bubbleStrokeColor", 0xFF000000.toInt()),
            bubbleStrokeWidth = obj.optDouble("bubbleStrokeWidth", 4.0).toFloat(),
            bubblePadding = obj.optDouble("bubblePadding", 24.0).toFloat(),
            tailAnchor = BubbleTailAnchor(
                xRatio = obj.optDouble("tailAnchorXRatio", 0.5).toFloat(),
                yRatio = obj.optDouble("tailAnchorYRatio", 1.0).toFloat()
            ),
            maxLines = obj.optInt("maxLines", 0)
        )
    }

    private fun sceneFromJson(obj: JSONObject, projectDir: File, geometry: ProjectGeometry): Scene {
        val markers = mutableListOf<TimelineMarker>()
        val markersArray = obj.optJSONArray("markers")
        if (markersArray != null) {
            for (i in 0 until markersArray.length()) {
                val markerObj = markersArray.getJSONObject(i)
                markers.add(
                    TimelineMarker(
                        id = markerObj.optLong("id", System.nanoTime()),
                        name = markerObj.optString("name", ""),
                        timeSlot = markerObj.optInt("timeSlot", 0),
                        color = markerObj.optInt("color", 0xFFFFD700.toInt())
                    )
                )
            }
        }

        val audioClips = mutableListOf<AudioClip>()
        val audioArray = obj.optJSONArray("audioClips")
        if (audioArray != null) {
            for (i in 0 until audioArray.length()) {
                val clipObj = audioArray.getJSONObject(i)
                audioClips.add(
                    AudioClip(
                        id = clipObj.optLong("id", System.nanoTime()),
                        name = clipObj.optString("name", "Audio"),
                        fileName = clipObj.optString("fileName", ""),
                        startSlot = clipObj.optInt("startSlot", 0),
                        startOffsetMs = clipObj.optLong("startOffsetMs", 0L),
                        volume = clipObj.optDouble("volume", 1.0).toFloat(),
                        muted = clipObj.optBoolean("muted", false),
                        loop = clipObj.optBoolean("loop", false),
                        durationMs = clipObj.optLong("durationMs", 0L)
                    )
                )
            }
        }

        val cameraKeyframes = mutableListOf<CameraKeyframe>()
        val cameraArray = obj.optJSONArray("cameraKeyframes")
        if (cameraArray != null) {
            for (i in 0 until cameraArray.length()) {
                cameraKeyframes.add(cameraKeyframeFromJson(cameraArray.getJSONObject(i)))
            }
        }

        val legacyLayersArray = obj.optJSONArray("layers")
        if (legacyLayersArray != null && legacyLayersArray.length() > 0) {
            return legacySceneFromJson(obj, legacyLayersArray, projectDir, geometry)
                .copy(markers = markers, audioClips = audioClips, cameraKeyframes = cameraKeyframes)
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
                blocks = if (blocks.isEmpty()) mutableListOf(TimelineBlock()) else blocks,
                markers = markers,
                audioClips = audioClips,
                cameraKeyframes = cameraKeyframes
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
                blocks = if (blocks.isEmpty()) mutableListOf(TimelineBlock()) else blocks,
                markers = markers,
                audioClips = audioClips,
                cameraKeyframes = cameraKeyframes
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
            blocks = if (blocks.isEmpty()) mutableListOf(TimelineBlock()) else blocks,
            markers = markers,
            audioClips = audioClips,
            cameraKeyframes = cameraKeyframes
        )
    }

    private fun blockFromJson(obj: JSONObject, projectDir: File, geometry: ProjectGeometry): TimelineBlock {
        return TimelineBlock(
            id = obj.optLong("id", System.nanoTime()),
            name = obj.optString("name", "Frame"),
            timeIndex = obj.optInt("timeIndex", 0).coerceAtLeast(0),
            laneIndex = obj.optInt("laneIndex", 0).coerceAtLeast(0),
            zOrder = obj.optInt("zOrder", obj.optInt("laneIndex", 0)),
            frame = frameFromJson(obj.optJSONObject("frame") ?: JSONObject(), projectDir, geometry),
            isAudio = obj.optBoolean("isAudio", false),
            audioClipId = if (obj.has("audioClipId")) obj.getLong("audioClipId") else null
        )
    }

    /**
     * Legacy-safe migration: ensures every [AudioClip] in [scene] has a
     * matching [TimelineBlock] with `isAudio=true`. Projects saved before
     * the audio-as-block refactor (Fase 8c) stored audio clips only in
     * `scene.audioClips` without an associated block — this rebuilds those
     * blocks on load without touching existing drawing blocks.
     *
     * Idempotent: scenes that already have matching audio blocks (e.g.
     * projects saved by a newer app version) are left untouched.
     */
    private fun migrateLegacyAudioBlocks(scene: Scene, fps: Int) {
        val safeFps = fps.coerceAtLeast(1)
        val existingAudioClipIds = scene.blocks
            .filter { it.isAudio }
            .mapNotNull { it.audioClipId }
            .toSet()
        val drawingLanes = scene.blocks
            .filter { !it.isAudio }
            .map { it.laneIndex }
        val audioLanes = scene.blocks
            .filter { it.isAudio }
            .map { it.laneIndex }
        val targetLane = when {
            audioLanes.isNotEmpty() -> audioLanes.max()
            drawingLanes.isEmpty() -> 0
            else -> drawingLanes.max() + 1
        }
        scene.audioClips.forEach { clip ->
            if (clip.id in existingAudioClipIds) return@forEach
            val durationSlots = ((clip.durationMs * safeFps) / 1000L)
                .toInt()
                .coerceAtLeast(1)
                .coerceAtMost(86_400)
            scene.blocks.add(
                TimelineBlock(
                    name = clip.name,
                    timeIndex = clip.startSlot.coerceAtLeast(0),
                    laneIndex = targetLane,
                    zOrder = targetLane,
                    frame = Frame(
                        layers = mutableListOf(),
                        activeLayerId = null,
                        durationMs = (1000L / safeFps).coerceAtLeast(1L),
                        durationMultiplier = durationSlots.toFloat()
                    ),
                    isAudio = true,
                    audioClipId = clip.id
                )
            )
        }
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

        val blendModeStr = obj.optString("blendMode", LayerBlendMode.NORMAL.name)
        val blendMode = try {
            LayerBlendMode.valueOf(blendModeStr)
        } catch (e: Exception) {
            LayerBlendMode.NORMAL
        }

        val filterObj = obj.optJSONObject("filter")
        val filter = if (filterObj != null) {
            val typeStr = filterObj.optString("type", LayerFilterType.NONE.name)
            val type = runCatching { LayerFilterType.valueOf(typeStr) }.getOrDefault(LayerFilterType.NONE)
            LayerFilter(
                type = type,
                amount = filterObj.optDouble("amount", 1.0).toFloat()
            )
        } else {
            LayerFilter.NONE
        }

        return Layer(
            id = obj.optLong("id", System.nanoTime()),
            name = obj.optString("name", "Drawing"),
            opacity = obj.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f),
            isVisible = obj.optBoolean("isVisible", true),
            isLocked = obj.optBoolean("isLocked", false),
            sourceRef = sourceRef,
            blendMode = blendMode,
            textContent = textContentFromJson(obj),
            filter = filter
        )
    }

    private fun bitmapSourceFromPath(projectDir: File, relativePath: String): LayerBitmapSource? {
        val safeFile = resolveSafeChild(projectDir, relativePath) ?: return null
        return LayerBitmapSource(
            file = safeFile,
            relativePath = relativePath
        )
    }

    private fun tileSourceFromJson(projectDir: File, tilesArray: JSONArray?): LayerSourceRef? {
        if (tilesArray == null || tilesArray.length() == 0) return null
        val tiles = buildList {
            for (index in 0 until tilesArray.length()) {
                val tileObj = tilesArray.optJSONObject(index) ?: continue
                val tileRelativePath = tileObj.optString("path", "")
                val safeFile = resolveSafeChild(projectDir, tileRelativePath) ?: continue
                add(
                    LayerTileSourceEntry(
                        column = tileObj.optInt("x", 0),
                        row = tileObj.optInt("y", 0),
                        file = safeFile,
                        relativePath = tileRelativePath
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
            put("pressureCurveX", settings.pressureCurveX)
            put("pressureCurveY", settings.pressureCurveY)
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
            customTexturePath = obj.optString("customTexturePath").takeIf { it.isNotBlank() } ?: fallback.customTexturePath,
            pressureCurveX = obj.optDouble("pressureCurveX", fallback.pressureCurveX.toDouble()).toFloat(),
            pressureCurveY = obj.optDouble("pressureCurveY", fallback.pressureCurveY.toDouble()).toFloat()
        )
    }

    fun exportProject(projectId: String, outputStream: OutputStream): Boolean {
        return withProjectIoLock {
            runCatching {
                val projectDir = File(projectsRoot, projectId)
                if (!projectDir.exists()) return@withProjectIoLock false
                ProjectPackager.zipProjectDir(projectDir, outputStream)
                true
            }.getOrDefault(false)
        }
    }

    fun importProject(inputStream: InputStream): ProjectSummary? {
        return withProjectIoLock {
            runCatching {
                val newProjectId = generateProjectId()
                val tempDir = File(context.cacheDir, "temp_import_${System.nanoTime()}")
                tempDir.mkdirs()

                ProjectPackager.unzipProject(inputStream, tempDir)

                val jsonFile = File(tempDir, PROJECT_JSON)
                if (!jsonFile.exists()) {
                    tempDir.deleteRecursively()
                    return@withProjectIoLock null
                }

                val projectJson = JSONObject(jsonFile.readText())
                val originalName = projectJson.optString("name", "Imported Project")

                val currentNames = listProjects().map { it.name }
                var finalName = originalName
                var suffixIndex = 1
                while (currentNames.contains(finalName)) {
                    finalName = "$originalName (Importado $suffixIndex)"
                    suffixIndex++
                }

                projectJson.put("name", finalName)
                val newLongId = System.nanoTime()
                projectJson.put("id", newLongId)
                writeJsonAtomic(jsonFile, projectJson.toString())

                val finalProjectDir = File(projectsRoot, newProjectId)
                if (finalProjectDir.exists()) {
                    finalProjectDir.deleteRecursively()
                }
                tempDir.renameTo(finalProjectDir)

                ProjectSummary(
                    id = newProjectId,
                    name = finalName,
                    fps = projectJson.optInt("fps", 8),
                    canvasColor = projectJson.optInt("canvasColor", DEFAULT_CANVAS_COLOR),
                    activeSceneId = projectJson.optLong("activeSceneId").takeIf { it != 0L },
                    activeSceneName = "",
                    sceneCount = projectJson.optJSONArray("scenes")?.length() ?: 1,
                    canvasWidth = projectJson.optInt("canvasWidth", 1920),
                    canvasHeight = projectJson.optInt("canvasHeight", 1080),
                    updatedAt = jsonFile.lastModified()
                )
            }.getOrNull()
        }
    }

    fun setProjectDirty(projectId: String, dirty: Boolean) {
        prefs.edit().putBoolean("dirty_$projectId", dirty).apply()
    }

    fun isProjectDirty(projectId: String): Boolean {
        return prefs.getBoolean("dirty_$projectId", false)
    }

    fun hasAutosaveBackup(projectId: String): Boolean {
        val projectDir = File(projectsRoot, projectId)
        return File(projectDir, "project_autosave.json").exists()
    }

    fun deleteAutosaveBackup(projectId: String) {
        withProjectIoLock {
            runCatching {
                val projectDir = File(projectsRoot, projectId)
                File(projectDir, "project_autosave.json").delete()
                File(projectDir, "autosave_frames").deleteRecursively()
            }
        }
    }

    fun saveProjectAutosave(projectId: String, project: AnimationProject): Boolean {
        return withProjectIoLock {
            runCatching {
                val projectDir = File(projectsRoot, projectId)
                val autosaveFramesDir = File(projectDir, "autosave_frames")
                autosaveFramesDir.mkdirs()

                val projectJson = JSONObject().apply {
                    put("schemaVersion", CURRENT_SCHEMA_VERSION)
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
                            put(sceneToJson(scene, sceneIndex, autosaveFramesDir, project))
                        }
                    })
                }

                if (!projectDir.exists()) projectDir.mkdirs()
                writeJsonAtomic(File(projectDir, "project_autosave.json"), projectJson.toString())
                true
            }.getOrDefault(false)
        }
    }

    fun loadProjectAutosave(projectId: String): AnimationProject? {
        return withProjectIoLock {
            runCatching {
                val projectDir = File(projectsRoot, projectId)
                val jsonFile = File(projectDir, "project_autosave.json")
                if (!jsonFile.exists()) return@withProjectIoLock null

                val obj = JSONObject(jsonFile.readText())
                val geometry = geometryFromJson(obj)
                val scenesArray = obj.optJSONArray("scenes") ?: JSONArray()
                val scenes = mutableListOf<Scene>()
                for (i in 0 until scenesArray.length()) {
                    val sceneObj = scenesArray.getJSONObject(i)
                    scenes.add(sceneFromJson(sceneObj, projectDir, geometry))
                }

                val fps = obj.optInt("fps", 8).coerceAtLeast(1)
                scenes.forEach { migrateLegacyAudioBlocks(it, fps) }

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

    private companion object {
        const val KEY_LAST_PROJECT_ID = "last_project_id"
        const val PROJECT_JSON = "project.json"
        const val PROJECT_JSON_BAK = "project.json.bak"
        const val PROJECT_JSON_TMP = "project.json.tmp"
        const val CURRENT_SCHEMA_VERSION = 1
        private const val TAG = "ProjectFileRepository"
        private val sharedProjectIoLock = Any()
    }

    private inline fun <T> withProjectIoLock(action: () -> T): T = synchronized(sharedProjectIoLock, action)

    /**
     * Writes [text] to [target] via a temp file + atomic rename so that
     * a crash / process kill mid-write never leaves [target] truncated
     * or partially written. Pre-existing [target] is backed up to
     * [PROJECT_JSON_BAK] before being overwritten.
     *
     * BUG-18.4 fix: the six `jsonFile.writeText(...)` sites that
     * previously wrote directly to `project.json` (or
     * `project_autosave.json`) all route through this helper so a power
     * loss or ANR-kill mid-write can never corrupt the project's manifest.
     */
    private fun writeJsonAtomic(target: File, text: String): Boolean {
        val parent = target.parentFile ?: return false
        parent.mkdirs()
        val tmp = File(parent, target.name + ".tmp")
        return try {
            FileOutputStream(tmp).use { fos ->
                fos.write(text.toByteArray())
                // fsync the temp file before the rename so the bytes hit disk.
                runCatching { fos.fd.sync() }
            }
            // Back up the previous version (best-effort) for recovery.
            if (target.exists()) {
                val bak = File(parent, target.name + ".bak")
                if (bak.exists()) bak.delete()
                target.renameTo(bak)
            }
            // POSIX rename guarantees atomicity within the same filesystem.
            if (!tmp.renameTo(target)) {
                // Fall back to copy + delete on filesystems where rename fails.
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "writeJsonAtomic failed for ${target.name}: ${e.message}")
            tmp.delete()
            false
        }
    }

    /**
     * Resolves [relativePath] to a [File] under [projectDir], rejecting
     * any path that escapes [projectDir] via `../`, absolute paths, or
     * symlinks. BUG-18.13 fix: prevents a malicious or corrupt
     * `project.json` / `.libelulart` package from reading or writing
     * arbitrary files outside the project directory.
     *
     * Returns null for unsafe paths (caller treats as missing tile/layer).
     */
    private fun resolveSafeChild(projectDir: File, relativePath: String): File? {
        if (relativePath.isBlank() || relativePath == "null") return null
        if (relativePath.startsWith("/")) return null
        val target = File(projectDir, relativePath)
        val canonicalProject = projectDir.canonicalPath
        val canonicalTarget = target.canonicalPath
        if (!canonicalTarget.startsWith(canonicalProject + File.separator) &&
            canonicalTarget != canonicalProject
        ) {
            Log.w(TAG, "Rejected path traversal: '$relativePath' resolves outside project dir")
            return null
        }
        return target
    }

    /**
     * Compact hex string (4 chars) of the [layerId] used in the tile
     * filename to disambiguate layers that share the same
     * (sceneIndex, blockIndex, layerIndex) triple after reordering /
     * undo / redo. BUG-18.6 fix.
     */
    private fun layerIdHash(layerId: Long): String {
        val bits = layerId.xor(layerId.ushr(32))
        return "%04x".format(bits.toInt() and 0xFFFF)
    }

    /**
     * Walks every `path` field in the project's `project.json` and
     * deletes any tile PNG files in [framesDir] that aren't referenced.
     * BUG-18.5 fix: drops orphan tiles left behind by previous saves
     * (e.g. after reordering layers, deleting blocks, or shrinking
     * rasters). Idempotent — runs as the final step of `saveProject`,
     * so a crash between the JSON write and this sweep still leaves a
     * loadable project (extra orphan files don't break loading).
     *
     * Only deletes files matching the project-specific tile-naming
     * pattern (`s${x}_b${y}_l${z}_*_t${col}_${row}.png`) so unrelated
     * files (e.g. exported snapshots, audio clips) are untouched.
     */
    private fun sweepOrphanTiles(projectDir: File, framesDir: File, projectJson: JSONObject) {
        if (!framesDir.exists()) return
        val referenced = HashSet<String>()
        val scenesArray = projectJson.optJSONArray("scenes") ?: return
        for (sceneIdx in 0 until scenesArray.length()) {
            val sceneObj = scenesArray.optJSONObject(sceneIdx) ?: continue
            val blocksArray = sceneObj.optJSONArray("blocks") ?: continue
            for (blockIdx in 0 until blocksArray.length()) {
                val blockObj = blocksArray.optJSONObject(blockIdx) ?: continue
                val frameObj = blockObj.optJSONObject("frame") ?: continue
                val layersArray = frameObj.optJSONArray("layers") ?: continue
                for (layerIdx in 0 until layersArray.length()) {
                    val layerObj = layersArray.optJSONObject(layerIdx) ?: continue
                    val tilesArray = layerObj.optJSONArray("tiles") ?: continue
                    for (tileIdx in 0 until tilesArray.length()) {
                        val tileObj = tilesArray.optJSONObject(tileIdx) ?: continue
                        val tilePath = tileObj.optString("path", "")
                        if (tilePath.isNotBlank()) referenced.add(File(tilePath).name)
                    }
                }
            }
        }
        val tileNameRegex = Regex("^s\\d+_b\\d+_l\\d+_h[0-9a-fA-F]{4}_t\\d+_\\d+\\.png$")
        val legacyTileNameRegex = Regex("^s\\d+_b\\d+_l\\d+_t\\d+_\\d+\\.png$")
        framesDir.listFiles { f -> f.isFile && f.name.endsWith(".png") }?.forEach { f ->
            val name = f.name
            val isTile = tileNameRegex.matches(name) || legacyTileNameRegex.matches(name)
            if (isTile && name !in referenced) {
                runCatching { f.delete() }
            }
        }
    }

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
