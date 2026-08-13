package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import com.animation.libelulart.model.AnimationProject
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Sprint3 E-10: folder bundle (`.libelulart-export` style):
 *
 * ```
 * <suggestedName>/
 *   manifest.json
 *   scenes/
 *     01_SceneName/
 *       thumbnail.png
 *       strip.png
 *       frames/frame_0001.png …
 * ```
 *
 * MP4-per-scene is optional later (SAF + MediaMuxer path); PNG frames keep
 * the bundle fully self-contained and rebuildable offline.
 */
class ExportBundleExporter(
    private val context: Context,
    private val documentGateway: DocumentExportGateway = DocumentExportUtils
) {

    fun export(
        project: AnimationProject,
        request: ExportRequest,
        onProgress: (fraction: Float, status: String) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): ExportResult {
        val destination = request.destination as? ExportDestination.Directory
            ?: return ExportResult(success = false, errorMessage = "El bundle requiere una carpeta de destino")

        val janitor = CreatedDocumentJanitor(context, documentGateway)
        return try {
        runCatching {
            onProgress(0.05f, "Creando bundle…")
            val rootName = request.suggestedName
                .removeSuffix(".libelulart-export")
                .ifBlank { "${request.projectName}_bundle" }
            val root = janitor.track(
                documentGateway.createDirectory(
                    context = context,
                    parentTreeUri = destination.uri,
                    displayName = rootName
                )
            )
            val scenesRoot = janitor.track(
                documentGateway.createChildDirectory(
                    context = context,
                    parentDocumentUri = root,
                    displayName = "scenes"
                )
            )

            val scenes = when (request.sceneScope) {
                ExportSceneScope.CURRENT_SCENE -> {
                    val active = project.scenes.firstOrNull { it.id == project.activeSceneId }
                        ?: project.scenes.firstOrNull()
                    listOfNotNull(active)
                }
                ExportSceneScope.ALL_SCENES -> project.scenes
            }
            if (scenes.isEmpty()) {
                return ExportResult(success = false, errorMessage = "No hay escenas para exportar")
            }

            val pad = scenes.size.toString().length.coerceAtLeast(2)
            val manifestScenes = JSONArray()
            val warnings = mutableListOf<String>()

            scenes.forEachIndexed { index, scene ->
                if (isCancelled()) throw ExportCancelledException()
                val fracBase = 0.08f + 0.85f * (index.toFloat() / scenes.size.coerceAtLeast(1))
                onProgress(fracBase, "Escena ${index + 1}/${scenes.size}…")

                val folderName = "${(index + 1).toString().padStart(pad, '0')}_" +
                    ExportRequestValidator.sanitizeFileName(scene.name).ifBlank { "scene" }
                val sceneDir = janitor.track(
                    documentGateway.createChildDirectory(
                        context = context,
                        parentDocumentUri = scenesRoot,
                        displayName = folderName
                    )
                )
                val framesDir = janitor.track(
                    documentGateway.createChildDirectory(
                        context = context,
                        parentDocumentUri = sceneDir,
                        displayName = "frames"
                    )
                )

                val singleSceneProject = project.copy(
                    scenes = mutableListOf(scene),
                    activeSceneId = scene.id
                )
                val provider = FrameRenderUtils.createFrameProvider(
                    project = singleSceneProject,
                    backgroundMode = ExportBackgroundMode.SOLID_COLOR,
                    backgroundColor = request.backgroundColor,
                    rangeStart = 0,
                    rangeEnd = (FrameRenderUtils.getTotalSlots(scene) - 1).coerceAtLeast(0),
                    outputFps = request.fps.coerceAtLeast(1),
                    sourceFps = project.fps.coerceAtLeast(1)
                )
                if (provider.frameCount <= 0) {
                    warnings.add("Escena sin frames: ${scene.name}")
                    return@forEachIndexed
                }

                // Cap frames written for huge scenes (still keep full strip of ≤12).
                val maxWrite = 300
                val step = if (provider.frameCount > maxWrite) {
                    (provider.frameCount + maxWrite - 1) / maxWrite
                } else {
                    1
                }
                if (step > 1) {
                    warnings.add(
                        "${scene.name}: ${provider.frameCount} frames → submuestreo cada $step (máx $maxWrite)"
                    )
                }

                var written = 0
                val stripSources = ArrayList<Bitmap>()
                var i = 0
                while (i < provider.frameCount) {
                    if (isCancelled()) throw ExportCancelledException()
                    val frame = provider.createFrame(i)
                    try {
                        if (written == 0) {
                            writePng(sceneDir, "thumbnail.png", frame, janitor)
                        }
                        if (stripSources.size < 12) {
                            stripSources += frame.copy(Bitmap.Config.ARGB_8888, false)
                        }
                        val name = "frame_${(written + 1).toString().padStart(4, '0')}.png"
                        writePng(framesDir, name, frame, janitor)
                        written++
                    } finally {
                        if (!frame.isRecycled) frame.recycle()
                    }
                    i += step
                }

                try {
                    val strip = buildStrip(stripSources, maxCell = 160)
                    writePng(sceneDir, "strip.png", strip, janitor)
                    if (!strip.isRecycled) strip.recycle()
                } finally {
                    stripSources.forEach { if (!it.isRecycled) it.recycle() }
                }

                manifestScenes.put(
                    JSONObject().apply {
                        put("id", scene.id)
                        put("name", scene.name)
                        put("folder", folderName)
                        put("sourceFrameCount", provider.frameCount)
                        put("writtenFrameCount", written)
                        put("sampleStep", step)
                        put("thumbnail", "thumbnail.png")
                        put("strip", "strip.png")
                        put("framesDir", "frames")
                    }
                )
            }

            val manifest = JSONObject().apply {
                put("format", "libelulart-export")
                put("version", 1)
                put("projectName", project.name)
                put("projectId", project.id)
                put("fps", project.fps)
                put("canvasWidth", project.canvasWidth)
                put("canvasHeight", project.canvasHeight)
                put("exportedAt", System.currentTimeMillis())
                put("scenes", manifestScenes)
            }
            val manifestDoc = janitor.track(
                documentGateway.createDocument(
                    context = context,
                    parentDocumentUri = root,
                    mimeType = "application/json",
                    displayName = "manifest.json"
                )
            )
            documentGateway.openOutputStream(context, manifestDoc).use { out ->
                out.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
            }

            onProgress(1f, "Listo")
            janitor.commit()
            ExportResult(
                success = true,
                outputUri = root.toString(),
                displayName = rootName,
                warnings = warnings
            )
        }.getOrElse {
            if (it is ExportCancelledException) throw it
            ExportResult(success = false, errorMessage = it.message)
        }
        } finally {
            janitor.rollbackIfNeeded()
        }
    }

    private fun writePng(
        parent: android.net.Uri,
        name: String,
        bitmap: Bitmap,
        janitor: CreatedDocumentJanitor
    ) {
        val doc = janitor.track(
            documentGateway.createDocument(
                context = context,
                parentDocumentUri = parent,
                mimeType = "image/png",
                displayName = name
            )
        )
        documentGateway.openOutputStream(context, doc).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    private fun buildStrip(frames: List<Bitmap>, maxCell: Int): Bitmap {
        if (frames.isEmpty()) {
            return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }
        val cell = maxCell.coerceAtLeast(32)
        val w = cell * frames.size
        val h = cell
        val sheet = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        frames.forEachIndexed { i, frame ->
            val scale = minOf(cell.toFloat() / frame.width, cell.toFloat() / frame.height)
            val dw = (frame.width * scale).roundToInt().coerceAtLeast(1)
            val dh = (frame.height * scale).roundToInt().coerceAtLeast(1)
            val left = i * cell + (cell - dw) / 2
            val top = (cell - dh) / 2
            canvas.drawBitmap(
                frame,
                Rect(0, 0, frame.width, frame.height),
                Rect(left, top, left + dw, top + dh),
                null
            )
        }
        return sheet
    }
}
