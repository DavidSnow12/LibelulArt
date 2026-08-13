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
import com.animation.libelulart.model.FillStyle
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.Layer
import com.animation.libelulart.model.SelectionCombineMode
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
import com.animation.libelulart.model.CameraInterpolation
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
                val jsonFile = resolveProjectManifest(dir) ?: return@mapNotNull null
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
                        fps = obj.optInt("fps", 8).coerceAtLeast(1),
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

            timeIndices.take(HOME_PREVIEW_FRAME_CAP).mapNotNull { timeIndex ->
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
                // Autosave tiles live under autosave_frames/. Reusing those
                // sourceRef paths here would leave project.json pointing at
                // files that restore then deletes. Decode any off-dir source
                // into memory so layerToJson rewrites tiles under frames/.
                materializeExternalLayerSources(project, framesDir)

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
                    put("metadata", projectMetadataToJson(project.metadata))
                    put("referenceOverlay", referenceOverlayToJson(project.referenceOverlay))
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

    /**
     * If a layer still points at tiles outside [framesDir] (typically
     * `autosave_frames/` after crash restore), decode them now and drop
     * [Layer.sourceRef] so [layerToJson] writes a fresh copy under `frames/`.
     */
    private fun materializeExternalLayerSources(project: AnimationProject, framesDir: File) {
        val destPrefix = "${framesDir.name}/"
        project.scenes.forEach { scene ->
            scene.blocks.forEach { block ->
                block.frame.layers.forEach { layer ->
                    if (layerSourceLivesUnder(layer.sourceRef, destPrefix)) return@forEach
                    if (layer.sourceRef == null && layer.raster == null && layer.bitmap == null) {
                        return@forEach
                    }
                    WorkspaceCompositor.ensureLayerRaster(layer, project)
                    layer.sourceRef = null
                }
            }
        }
    }

    private fun layerSourceLivesUnder(sourceRef: LayerSourceRef?, destPrefix: String): Boolean {
        return when (sourceRef) {
            is LayerTileSource -> sourceRef.tiles.isNotEmpty() &&
                sourceRef.tiles.all { tile ->
                    tile.relativePath.startsWith(destPrefix) && tile.file.isFile
                }
            is LayerBitmapSource ->
                sourceRef.relativePath.startsWith(destPrefix) && sourceRef.file.isFile
            else -> true
        }
    }

    fun loadProject(projectId: String): AnimationProject? {
        return withProjectIoLock {
            runCatching {
                val projectDir = File(projectsRoot, projectId)
                val jsonFile = resolveProjectManifest(projectDir)
                    ?: return@withProjectIoLock null

                val obj = parseProjectManifest(jsonFile, projectDir) ?: return@withProjectIoLock null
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
                    fps = obj.optInt("fps", 8).coerceAtLeast(1),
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
                    eraserToolSettings = eraserToolSettings,
                    metadata = projectMetadataFromJson(obj.optJSONObject("metadata")),
                    referenceOverlay = referenceOverlayFromJson(obj.optJSONObject("referenceOverlay"))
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
                        if (clip.fadeInMs > 0L) put("fadeInMs", clip.fadeInMs)
                        if (clip.fadeOutMs > 0L) put("fadeOutMs", clip.fadeOutMs)
                    })
                }
            })
            // Fase 9: camera keyframes (opt-in; empty = identity)
            put("cameraKeyframes", JSONArray().apply {
                scene.cameraKeyframes.forEach { kf ->
                    put(cameraKeyframeToJson(kf))
                }
            })
            // Sprint2 T-5: per-scene onion skin
            put("onionSkinSettings", onionSkinSettingsToJson(scene.onionSkinSettings))
        }
    }

    private fun onionSkinSettingsToJson(settings: com.animation.libelulart.model.OnionSkinSettings): JSONObject {
        return JSONObject().apply {
            put("enabled", settings.enabled)
            put("previousFrames", settings.previousFrames)
            put("nextFrames", settings.nextFrames)
            put("previousOpacity", settings.previousOpacity.toDouble())
            put("nextOpacity", settings.nextOpacity.toDouble())
            put("previousColor", settings.previousColor)
            put("nextColor", settings.nextColor)
            put("showCameraSilhouette", settings.showCameraSilhouette)
            put("alwaysOnTop", settings.alwaysOnTop)
            put("colorMatchLine", settings.colorMatchLine)
            put("keyframesOnly", settings.keyframesOnly)
        }
    }

    private fun onionSkinSettingsFromJson(obj: JSONObject?): com.animation.libelulart.model.OnionSkinSettings {
        val fallback = com.animation.libelulart.model.OnionSkinSettings()
        if (obj == null) return fallback
        return com.animation.libelulart.model.OnionSkinSettings(
            enabled = obj.optBoolean("enabled", fallback.enabled),
            previousFrames = obj.optInt("previousFrames", fallback.previousFrames).coerceIn(0, 20),
            nextFrames = obj.optInt("nextFrames", fallback.nextFrames).coerceIn(0, 20),
            previousOpacity = obj.optDouble("previousOpacity", fallback.previousOpacity.toDouble()).toFloat().coerceIn(0f, 1f),
            nextOpacity = obj.optDouble("nextOpacity", fallback.nextOpacity.toDouble()).toFloat().coerceIn(0f, 1f),
            previousColor = obj.optInt("previousColor", fallback.previousColor),
            nextColor = obj.optInt("nextColor", fallback.nextColor),
            showCameraSilhouette = obj.optBoolean("showCameraSilhouette", fallback.showCameraSilhouette),
            alwaysOnTop = obj.optBoolean("alwaysOnTop", fallback.alwaysOnTop),
            colorMatchLine = obj.optBoolean("colorMatchLine", fallback.colorMatchLine),
            keyframesOnly = obj.optBoolean("keyframesOnly", fallback.keyframesOnly)
        )
    }

    private fun cameraKeyframeToJson(kf: CameraKeyframe): JSONObject =
        JSONObject().apply {
            put("id", kf.id)
            put("timeSlot", kf.timeSlot)
            put("panX", kf.panX.toDouble())
            put("panY", kf.panY.toDouble())
            put("zoom", kf.zoom.toDouble())
            put("rotationDeg", kf.rotationDeg.toDouble())
            put("interpolation", kf.interpolation.name)
            // T-6: cubic-bezier handles + optional per-axis overrides.
            put("easeX1", kf.easeX1.toDouble())
            put("easeY1", kf.easeY1.toDouble())
            put("easeX2", kf.easeX2.toDouble())
            put("easeY2", kf.easeY2.toDouble())
            kf.zoomInterpolation?.let { put("zoomInterpolation", it.name) }
            kf.rotationInterpolation?.let { put("rotationInterpolation", it.name) }
        }

    private fun cameraKeyframeFromJson(obj: JSONObject): CameraKeyframe =
        CameraKeyframe(
            id = obj.optLong("id", System.nanoTime()),
            timeSlot = obj.optInt("timeSlot", 0).coerceAtLeast(0),
            panX = obj.optDouble("panX", 0.0).toFloat(),
            panY = obj.optDouble("panY", 0.0).toFloat(),
            zoom = obj.optDouble("zoom", 1.0).toFloat().coerceAtLeast(0.01f),
            rotationDeg = obj.optDouble("rotationDeg", 0.0).toFloat(),
            interpolation = CameraInterpolation.fromStorage(
                obj.optString("interpolation", "SMOOTH")
            ),
            easeX1 = obj.optDouble("easeX1", 0.42).toFloat(),
            easeY1 = obj.optDouble("easeY1", 0.0).toFloat(),
            easeX2 = obj.optDouble("easeX2", 0.58).toFloat(),
            easeY2 = obj.optDouble("easeY2", 1.0).toFloat(),
            zoomInterpolation = if (obj.has("zoomInterpolation") && !obj.isNull("zoomInterpolation")) {
                CameraInterpolation.fromStorage(obj.optString("zoomInterpolation"))
            } else {
                null
            },
            rotationInterpolation = if (obj.has("rotationInterpolation") && !obj.isNull("rotationInterpolation")) {
                CameraInterpolation.fromStorage(obj.optString("rotationInterpolation"))
            } else {
                null
            }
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
            // Sprint2 T-10: optional color label (omit 0 for compact legacy-friendly saves)
            if (block.labelColor != 0) {
                put("labelColor", block.labelColor)
            }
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
            put("isAlphaLocked", layer.isAlphaLocked)
            put("blendMode", layer.blendMode.name)
            // Sprint4 U-5 / Fase 3: layer groups (legacy-safe optional fields)
            if (layer.parentGroupId != null) {
                put("parentGroupId", layer.parentGroupId)
            }
            if (layer.isGroupFolder) {
                put("isGroupFolder", true)
            }
            if (!layer.isGroupExpanded) {
                put("isGroupExpanded", false)
            }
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
            put("scaleX", content.scaleX.toDouble())
            put("scaleY", content.scaleY.toDouble())
            put("rotationDeg", content.rotationDeg.toDouble())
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
            maxLines = obj.optInt("maxLines", 0),
            scaleX = obj.optDouble("scaleX", 1.0).toFloat().coerceIn(0.05f, 8f),
            scaleY = obj.optDouble("scaleY", 1.0).toFloat().coerceIn(0.05f, 8f),
            rotationDeg = obj.optDouble("rotationDeg", 0.0).toFloat()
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
                        durationMs = clipObj.optLong("durationMs", 0L),
                        fadeInMs = clipObj.optLong("fadeInMs", 0L),
                        fadeOutMs = clipObj.optLong("fadeOutMs", 0L)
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
        val onionSkinSettings = onionSkinSettingsFromJson(obj.optJSONObject("onionSkinSettings"))

        val legacyLayersArray = obj.optJSONArray("layers")
        if (legacyLayersArray != null && legacyLayersArray.length() > 0) {
            return legacySceneFromJson(obj, legacyLayersArray, projectDir, geometry)
                .copy(
                    markers = markers,
                    audioClips = audioClips,
                    cameraKeyframes = cameraKeyframes,
                    onionSkinSettings = onionSkinSettings
                )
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
                cameraKeyframes = cameraKeyframes,
                onionSkinSettings = onionSkinSettings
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
                cameraKeyframes = cameraKeyframes,
                onionSkinSettings = onionSkinSettings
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
            cameraKeyframes = cameraKeyframes,
            onionSkinSettings = onionSkinSettings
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
            audioClipId = if (obj.has("audioClipId")) obj.getLong("audioClipId") else null,
            labelColor = obj.optInt("labelColor", 0)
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

        val parentGroupId = if (obj.has("parentGroupId") && !obj.isNull("parentGroupId")) {
            obj.optLong("parentGroupId")
        } else {
            null
        }
        return Layer(
            id = obj.optLong("id", System.nanoTime()),
            name = obj.optString("name", "Drawing"),
            opacity = obj.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f),
            isVisible = obj.optBoolean("isVisible", true),
            isLocked = obj.optBoolean("isLocked", false),
            isAlphaLocked = obj.optBoolean("isAlphaLocked", false),
            sourceRef = sourceRef,
            blendMode = blendMode,
            textContent = textContentFromJson(obj),
            filter = filter,
            parentGroupId = parentGroupId,
            isGroupFolder = obj.optBoolean("isGroupFolder", false),
            isGroupExpanded = obj.optBoolean("isGroupExpanded", true)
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
        if (bitmap.isRecycled) return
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
            put("sizeCurveX", settings.sizeCurveX)
            put("sizeCurveY", settings.sizeCurveY)
            put("opacityCurveX", settings.opacityCurveX)
            put("opacityCurveY", settings.opacityCurveY)
            put("flowCurveX", settings.flowCurveX)
            put("flowCurveY", settings.flowCurveY)
            put("scatterCurveX", settings.scatterCurveX)
            put("scatterCurveY", settings.scatterCurveY)
            put("rotationCurveX", settings.rotationCurveX)
            put("rotationCurveY", settings.rotationCurveY)
            put("velocitySizeAmount", settings.velocitySizeAmount.toDouble())
            put("tiltSizeAmount", settings.tiltSizeAmount.toDouble())
            put("scatterAmount", settings.scatterAmount.toDouble())
            put("sizeJitter", settings.sizeJitter.toDouble())
            put("rotationJitter", settings.rotationJitter.toDouble())
            put("stampCount", settings.stampCount)
            put("hueJitter", settings.hueJitter.toDouble())
            put("satJitter", settings.satJitter.toDouble())
            put("lumJitter", settings.lumJitter.toDouble())
            put("dualBrushAmount", settings.dualBrushAmount.toDouble())
            put("wetEdge", settings.wetEdge.toDouble())
            put("bezierPenMode", settings.bezierPenMode)
            put("pathSmoothAmount", settings.pathSmoothAmount.toDouble())
            put("strokeBlendMode", settings.strokeBlendMode.name)
            put("smudgeStrength", settings.smudgeStrength.toDouble())
            put("fillTolerance", settings.fillTolerance)
            put("fillSampleMerged", settings.fillSampleMerged)
            put("fillEightConnected", settings.fillEightConnected)
            put("eraserHardness", settings.eraserHardness.toDouble())
            put("lassoShape", settings.lassoShape.name)
            put("selectionCombineMode", settings.selectionCombineMode.name)
            put("fillStyle", settings.fillStyle.name)
            put("gradientColorEnd", settings.gradientColorEnd)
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
        val lassoShape = runCatching {
            com.animation.libelulart.model.LassoShape.valueOf(
                obj.optString("lassoShape", fallback.lassoShape.name)
            )
        }.getOrDefault(fallback.lassoShape)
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
            pressureCurveY = obj.optDouble("pressureCurveY", fallback.pressureCurveY.toDouble()).toFloat(),
            sizeCurveX = obj.optDouble(
                "sizeCurveX",
                obj.optDouble("pressureCurveX", fallback.sizeCurveX.toDouble())
            ).toFloat(),
            sizeCurveY = obj.optDouble(
                "sizeCurveY",
                obj.optDouble("pressureCurveY", fallback.sizeCurveY.toDouble())
            ).toFloat(),
            opacityCurveX = obj.optDouble(
                "opacityCurveX",
                obj.optDouble("pressureCurveX", fallback.opacityCurveX.toDouble())
            ).toFloat(),
            opacityCurveY = obj.optDouble(
                "opacityCurveY",
                obj.optDouble("pressureCurveY", fallback.opacityCurveY.toDouble())
            ).toFloat(),
            flowCurveX = obj.optDouble("flowCurveX", fallback.flowCurveX.toDouble()).toFloat(),
            flowCurveY = obj.optDouble("flowCurveY", fallback.flowCurveY.toDouble()).toFloat(),
            scatterCurveX = obj.optDouble("scatterCurveX", fallback.scatterCurveX.toDouble()).toFloat(),
            scatterCurveY = obj.optDouble("scatterCurveY", fallback.scatterCurveY.toDouble()).toFloat(),
            rotationCurveX = obj.optDouble("rotationCurveX", fallback.rotationCurveX.toDouble()).toFloat(),
            rotationCurveY = obj.optDouble("rotationCurveY", fallback.rotationCurveY.toDouble()).toFloat(),
            velocitySizeAmount = obj.optDouble("velocitySizeAmount", fallback.velocitySizeAmount.toDouble()).toFloat(),
            tiltSizeAmount = obj.optDouble("tiltSizeAmount", fallback.tiltSizeAmount.toDouble()).toFloat(),
            scatterAmount = obj.optDouble("scatterAmount", fallback.scatterAmount.toDouble()).toFloat(),
            sizeJitter = obj.optDouble("sizeJitter", fallback.sizeJitter.toDouble()).toFloat(),
            rotationJitter = obj.optDouble("rotationJitter", fallback.rotationJitter.toDouble()).toFloat(),
            stampCount = obj.optInt("stampCount", fallback.stampCount).coerceIn(1, 8),
            hueJitter = obj.optDouble("hueJitter", fallback.hueJitter.toDouble()).toFloat(),
            satJitter = obj.optDouble("satJitter", fallback.satJitter.toDouble()).toFloat(),
            lumJitter = obj.optDouble("lumJitter", fallback.lumJitter.toDouble()).toFloat(),
            dualBrushAmount = obj.optDouble("dualBrushAmount", fallback.dualBrushAmount.toDouble()).toFloat(),
            wetEdge = obj.optDouble("wetEdge", fallback.wetEdge.toDouble()).toFloat(),
            bezierPenMode = obj.optBoolean("bezierPenMode", fallback.bezierPenMode),
            pathSmoothAmount = obj.optDouble("pathSmoothAmount", fallback.pathSmoothAmount.toDouble()).toFloat(),
            strokeBlendMode = runCatching {
                LayerBlendMode.valueOf(obj.optString("strokeBlendMode", fallback.strokeBlendMode.name))
            }.getOrDefault(fallback.strokeBlendMode),
            smudgeStrength = obj.optDouble("smudgeStrength", fallback.smudgeStrength.toDouble()).toFloat(),
            fillTolerance = obj.optInt("fillTolerance", fallback.fillTolerance).coerceIn(0, 255),
            fillSampleMerged = obj.optBoolean("fillSampleMerged", fallback.fillSampleMerged),
            fillEightConnected = obj.optBoolean("fillEightConnected", fallback.fillEightConnected),
            eraserHardness = obj.optDouble("eraserHardness", fallback.eraserHardness.toDouble())
                .toFloat()
                .coerceIn(0f, 1f),
            lassoShape = lassoShape,
            selectionCombineMode = runCatching {
                SelectionCombineMode.valueOf(
                    obj.optString("selectionCombineMode", fallback.selectionCombineMode.name)
                )
            }.getOrDefault(fallback.selectionCombineMode),
            fillStyle = runCatching {
                FillStyle.valueOf(obj.optString("fillStyle", fallback.fillStyle.name))
            }.getOrDefault(fallback.fillStyle),
            gradientColorEnd = obj.optInt("gradientColorEnd", fallback.gradientColorEnd)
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

    /**
     * Process-lifetime editor lock. Written with [commit] so a crash mid-session
     * is still visible on the next launch. A leftover dirty flag without this
     * lock is a stale false-positive, not a crash.
     */
    fun setEditorSessionOpen(projectId: String, open: Boolean) {
        if (projectId.isBlank()) return
        prefs.edit().putBoolean("session_$projectId", open).commit()
    }

    fun isEditorSessionOpen(projectId: String): Boolean {
        if (projectId.isBlank()) return false
        return prefs.getBoolean("session_$projectId", false)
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
                File(projectDir, AUTOSAVE_HISTORY_DIR).deleteRecursively()
            }
        }
    }

    /**
     * Sprint3 E-22: snapshot metadata for rotated autosave history.
     */
    data class AutosaveHistoryEntry(
        val slot: Int,
        val savedAtMs: Long,
        val label: String
    )

    /**
     * Sprint3 E-22: list autosave history slots (newest first).
     * Also surfaces the legacy single `project_autosave.json` as slot -1.
     */
    fun listAutosaveHistory(projectId: String): List<AutosaveHistoryEntry> {
        val projectDir = File(projectsRoot, projectId)
        val entries = mutableListOf<AutosaveHistoryEntry>()
        val legacy = File(projectDir, "project_autosave.json")
        if (legacy.exists()) {
            entries += AutosaveHistoryEntry(
                slot = -1,
                savedAtMs = legacy.lastModified(),
                label = "Último autosave"
            )
        }
        val historyRoot = File(projectDir, AUTOSAVE_HISTORY_DIR)
        if (historyRoot.isDirectory) {
            historyRoot.listFiles { f -> f.isDirectory && f.name.startsWith("slot_") }?.forEach { dir ->
                val slot = dir.name.removePrefix("slot_").toIntOrNull() ?: return@forEach
                val json = File(dir, "project_autosave.json")
                if (json.exists()) {
                    entries += AutosaveHistoryEntry(
                        slot = slot,
                        savedAtMs = json.lastModified(),
                        label = "Snapshot $slot"
                    )
                }
            }
        }
        return entries.sortedByDescending { it.savedAtMs }
    }

    /**
     * Sprint3 E-22: restore a specific history slot (-1 = legacy latest).
     */
    fun loadAutosaveHistorySlot(projectId: String, slot: Int): AnimationProject? {
        if (slot < 0) return loadProjectAutosave(projectId)
        return withProjectIoLock {
            runCatching {
                val slotDir = File(File(projectsRoot, projectId), "$AUTOSAVE_HISTORY_DIR/slot_$slot")
                val jsonFile = File(slotDir, "project_autosave.json")
                if (!jsonFile.exists()) return@withProjectIoLock null
                // Temporarily read from slot directory as projectDir so relative
                // frame paths under autosave_frames resolve.
                loadProjectFromJsonFile(jsonFile, slotDir)
            }.getOrNull()
        }
    }

    fun saveProjectAutosave(projectId: String, project: AnimationProject): Boolean {
        return withProjectIoLock {
            runCatching {
                val projectDir = File(projectsRoot, projectId)
                // Sprint3 E-22: rotate into history before overwriting latest.
                rotateAutosaveHistory(projectDir)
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
                    put("metadata", projectMetadataToJson(project.metadata))
                    put("referenceOverlay", referenceOverlayToJson(project.referenceOverlay))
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
                loadProjectFromJsonFile(jsonFile, projectDir)
            }.getOrNull()
        }
    }

    /**
     * Shared project JSON → model path used by normal autosave and history slots.
     * [assetRoot] is the directory that owns relative frame paths.
     */
    private fun loadProjectFromJsonFile(jsonFile: File, assetRoot: File): AnimationProject? {
        val obj = JSONObject(jsonFile.readText())
        val geometry = geometryFromJson(obj)
        val scenesArray = obj.optJSONArray("scenes") ?: JSONArray()
        val scenes = mutableListOf<Scene>()
        for (i in 0 until scenesArray.length()) {
            val sceneObj = scenesArray.getJSONObject(i)
            scenes.add(sceneFromJson(sceneObj, assetRoot, geometry))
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

        return AnimationProject(
            id = obj.optLong("id", System.nanoTime()),
            name = obj.optString("name", "Proyecto"),
            scenes = if (scenes.isEmpty()) mutableListOf(Scene()) else scenes,
            activeSceneId = obj.optLong("activeSceneId").takeIf { it != 0L },
            fps = obj.optInt("fps", 8).coerceAtLeast(1),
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
            eraserToolSettings = eraserToolSettings,
            metadata = projectMetadataFromJson(obj.optJSONObject("metadata")),
            referenceOverlay = referenceOverlayFromJson(obj.optJSONObject("referenceOverlay"))
        )
    }

    private fun referenceOverlayToJson(
        state: com.animation.libelulart.model.ReferenceOverlayState
    ): JSONObject {
        return JSONObject().apply {
            put("enabled", state.enabled)
            put("opacity", state.opacity.toDouble())
            put("onTop", state.onTop)
            put("displayMode", state.displayMode.name)
            put("floatLeftFrac", state.floatLeftFrac.toDouble())
            put("floatTopFrac", state.floatTopFrac.toDouble())
            put("floatWidthFrac", state.floatWidthFrac.toDouble())
            put("floatHeightFrac", state.floatHeightFrac.toDouble())
            put("floatZoom", state.floatZoom.toDouble())
            put("floatPanX", state.floatPanX.toDouble())
            put("floatPanY", state.floatPanY.toDouble())
            put("canvasOffsetX", state.canvasOffsetX.toDouble())
            put("canvasOffsetY", state.canvasOffsetY.toDouble())
            put("canvasScale", state.canvasScale.toDouble())
        }
    }

    /**
     * Missing field (legacy projects) → enabled=true so an existing
     * `reference_overlay.jpg` still appears after reopen.
     */
    private fun referenceOverlayFromJson(
        obj: JSONObject?
    ): com.animation.libelulart.model.ReferenceOverlayState {
        if (obj == null) {
            return com.animation.libelulart.model.ReferenceOverlayState(enabled = true)
        }
        val mode = runCatching {
            com.animation.libelulart.model.ReferenceDisplayMode.valueOf(
                obj.optString("displayMode", "FLOATING")
            )
        }.getOrDefault(com.animation.libelulart.model.ReferenceDisplayMode.FLOATING)
        return com.animation.libelulart.model.ReferenceOverlayState(
            enabled = obj.optBoolean("enabled", true),
            opacity = obj.optDouble("opacity", 0.45).toFloat().coerceIn(0.05f, 1f),
            onTop = obj.optBoolean("onTop", false),
            displayMode = mode,
            floatLeftFrac = obj.optDouble("floatLeftFrac", 0.56).toFloat(),
            floatTopFrac = obj.optDouble("floatTopFrac", 0.06).toFloat(),
            floatWidthFrac = obj.optDouble("floatWidthFrac", 0.40).toFloat(),
            floatHeightFrac = obj.optDouble("floatHeightFrac", 0.44).toFloat(),
            floatZoom = obj.optDouble("floatZoom", 1.0).toFloat().coerceIn(0.5f, 8f),
            floatPanX = obj.optDouble("floatPanX", 0.0).toFloat(),
            floatPanY = obj.optDouble("floatPanY", 0.0).toFloat(),
            canvasOffsetX = obj.optDouble("canvasOffsetX", 0.0).toFloat(),
            canvasOffsetY = obj.optDouble("canvasOffsetY", 0.0).toFloat(),
            canvasScale = obj.optDouble("canvasScale", 1.0).toFloat().coerceIn(0.1f, 8f)
        )
    }

    private fun projectMetadataToJson(meta: com.animation.libelulart.model.ProjectMetadata): JSONObject {
        return JSONObject().apply {
            put("title", meta.title)
            put("author", meta.author)
            put("license", meta.license)
            put("description", meta.description)
            put("copyright", meta.copyright)
            put("software", meta.software)
        }
    }

    private fun projectMetadataFromJson(obj: JSONObject?): com.animation.libelulart.model.ProjectMetadata {
        val fallback = com.animation.libelulart.model.ProjectMetadata()
        if (obj == null) return fallback
        return com.animation.libelulart.model.ProjectMetadata(
            title = obj.optString("title", fallback.title),
            author = obj.optString("author", fallback.author),
            license = obj.optString("license", fallback.license),
            description = obj.optString("description", fallback.description),
            copyright = obj.optString("copyright", fallback.copyright),
            software = obj.optString("software", fallback.software)
        )
    }

    /**
     * Sprint3 E-22: keep last [AUTOSAVE_HISTORY_SLOTS] full snapshots under
     * `autosave_history/slot_N/` before overwriting the latest autosave.
     */
    private fun rotateAutosaveHistory(projectDir: File) {
        val legacyJson = File(projectDir, "project_autosave.json")
        if (!legacyJson.exists()) return
        val historyRoot = File(projectDir, AUTOSAVE_HISTORY_DIR)
        historyRoot.mkdirs()
        // Find next free slot id (monotonic) and prune oldest.
        val existing = historyRoot.listFiles { f -> f.isDirectory && f.name.startsWith("slot_") }
            ?.mapNotNull { it.name.removePrefix("slot_").toIntOrNull() }
            ?.sorted()
            .orEmpty()
        val nextSlot = (existing.maxOrNull() ?: -1) + 1
        val dest = File(historyRoot, "slot_$nextSlot")
        dest.mkdirs()
        runCatching {
            legacyJson.copyTo(File(dest, "project_autosave.json"), overwrite = true)
            val frames = File(projectDir, "autosave_frames")
            if (frames.exists()) {
                val destFrames = File(dest, "autosave_frames")
                destFrames.mkdirs()
                frames.copyRecursively(destFrames, overwrite = true)
            }
        }
        // Prune to max slots (keep newest).
        val allSlots = historyRoot.listFiles { f -> f.isDirectory && f.name.startsWith("slot_") }
            ?.sortedByDescending { it.name.removePrefix("slot_").toIntOrNull() ?: 0 }
            .orEmpty()
        allSlots.drop(AUTOSAVE_HISTORY_SLOTS).forEach { old ->
            runCatching { old.deleteRecursively() }
        }
    }

    private companion object {
        const val KEY_LAST_PROJECT_ID = "last_project_id"
        const val PROJECT_JSON = "project.json"
        const val AUTOSAVE_HISTORY_DIR = "autosave_history"
        /** Sprint3 E-22: keep N rotated full snapshots beyond the live autosave. */
        const val AUTOSAVE_HISTORY_SLOTS = 5
        const val PROJECT_JSON_BAK = "project.json.bak"
        const val PROJECT_JSON_TMP = "project.json.tmp"
        const val CURRENT_SCHEMA_VERSION = 1
        /** Home cards must not composite every slot of a long timeline. */
        private const val HOME_PREVIEW_FRAME_CAP = 12
        private const val TAG = "ProjectFileRepository"
        private val sharedProjectIoLock = Any()
    }

    /**
     * Prefer the live manifest; if a crash left only the `.bak`, recover it.
     */
    private fun resolveProjectManifest(projectDir: File): File? {
        val jsonFile = File(projectDir, PROJECT_JSON)
        if (jsonFile.exists()) return jsonFile
        val bak = File(projectDir, PROJECT_JSON_BAK)
        return bak.takeIf { it.exists() }
    }

    /**
     * Parse [primary]; if it is truncated, fall back to the sibling `.bak`.
     */
    private fun parseProjectManifest(primary: File, projectDir: File): JSONObject? {
        runCatching { JSONObject(primary.readText()) }.getOrNull()?.let { return it }
        if (primary.name == PROJECT_JSON) {
            val bak = File(projectDir, PROJECT_JSON_BAK)
            if (bak.exists() && bak != primary) {
                Log.w(TAG, "project.json unreadable, falling back to ${bak.name}")
                return runCatching { JSONObject(bak.readText()) }.getOrNull()
            }
        }
        return null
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
        val bak = File(parent, target.name + ".bak")
        return try {
            FileOutputStream(tmp).use { fos ->
                fos.write(text.toByteArray())
                // fsync the temp file before the rename so the bytes hit disk.
                runCatching { fos.fd.sync() }
            }
            // Back up the previous version (best-effort) for recovery.
            if (target.exists()) {
                if (bak.exists()) bak.delete()
                if (!target.renameTo(bak)) {
                    target.copyTo(bak, overwrite = true)
                }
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
            // Never leave the user with neither live nor backup manifest.
            if (!target.exists() && bak.exists()) {
                runCatching { bak.copyTo(target, overwrite = true) }
            }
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
