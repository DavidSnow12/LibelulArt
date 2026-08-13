package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import com.animation.libelulart.model.AnimationProject

class PngSequenceExporter(
    private val context: Context,
    private val documentGateway: DocumentExportGateway = DocumentExportUtils
) {

    fun export(request: ExportRequest, frames: List<Bitmap>): ExportResult {
        return export(request, bitmapListAsFrameProvider(frames), ownsFrames = false)
    }

    fun export(
        request: ExportRequest,
        provider: ExportFrameProvider,
        ownsFrames: Boolean = true,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): ExportResult {
        val janitor = CreatedDocumentJanitor(context, documentGateway)
        return try {
            runCatching {
                if (provider.frameCount <= 0) {
                    return ExportResult(success = false, errorMessage = "No hay frames para exportar")
                }

                val destination = request.destination as? ExportDestination.Directory
                    ?: return ExportResult(success = false, errorMessage = "La secuencia PNG requiere elegir una carpeta")

                val exportDirUri = janitor.track(
                    documentGateway.createDirectory(
                        context = context,
                        parentTreeUri = destination.uri,
                        displayName = request.suggestedName
                    )
                )

                for (index in 0 until provider.frameCount) {
                    val bitmap = provider.createFrame(index)
                    try {
                        writeFrameBitmap(
                            parentDocumentUri = exportDirUri,
                            frameIndex = index,
                            bitmap = bitmap,
                            janitor = janitor
                        )
                    } finally {
                        if (ownsFrames && !bitmap.isRecycled) bitmap.recycle()
                    }
                    onProgress(index + 1, provider.frameCount)
                }

                janitor.commit()
                ExportResult(
                    success = true,
                    outputUri = exportDirUri.toString(),
                    displayName = request.suggestedName
                )
            }.getOrElse {
                if (it is ExportCancelledException) throw it
                ExportResult(success = false, errorMessage = it.message)
            }
        } finally {
            janitor.rollbackIfNeeded()
        }
    }

    fun exportAllScenesStreaming(
        request: ExportRequest,
        project: AnimationProject,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): ExportResult {
        val janitor = CreatedDocumentJanitor(context, documentGateway)
        return try {
        runCatching {
            val destination = request.destination as? ExportDestination.Directory
                ?: return ExportResult(success = false, errorMessage = "La secuencia PNG requiere elegir una carpeta")
            val totalSlots = FrameRenderUtils.getTotalSlots(project)
            if (totalSlots <= 0) {
                return ExportResult(success = false, errorMessage = "No hay escenas con frames para exportar")
            }
            val exportDirUri = janitor.track(
                documentGateway.createDirectory(
                    context = context,
                    parentTreeUri = destination.uri,
                    displayName = request.suggestedName
                )
            )
            val indexWidth = project.scenes.size.toString().length.coerceAtLeast(2)
            var cursor = 0
            var written = 0
            project.scenes.forEachIndexed { sceneIndex, scene ->
                val slots = FrameRenderUtils.getTotalSlots(scene)
                if (slots <= 0) return@forEachIndexed
                val sceneDirUri = janitor.track(
                    documentGateway.createChildDirectory(
                        context = context,
                        parentDocumentUri = exportDirUri,
                        displayName = buildSceneFolderName(sceneIndex, scene.name, indexWidth)
                    )
                )
                val provider = FrameRenderUtils.createFrameProvider(
                    project = project,
                    backgroundMode = request.backgroundMode,
                    backgroundColor = request.backgroundColor,
                    rangeStart = cursor,
                    rangeEnd = cursor + slots - 1,
                    outputFps = request.fps.coerceAtLeast(1),
                    sourceFps = request.sourceFps.takeIf { it > 0 } ?: project.fps.coerceAtLeast(1)
                )
                for (frameIndex in 0 until provider.frameCount) {
                    if (isCancelled()) throw ExportCancelledException()
                    val bitmap = provider.createFrame(frameIndex)
                    try {
                        writeFrameBitmap(sceneDirUri, frameIndex, bitmap, janitor)
                    } finally {
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                    written++
                    onProgress(written, totalSlots)
                }
                cursor += slots
            }
            janitor.commit()
            ExportResult(
                success = true,
                outputUri = exportDirUri.toString(),
                displayName = request.suggestedName
            )
        }.getOrElse {
            if (it is ExportCancelledException) throw it
            ExportResult(success = false, errorMessage = it.message)
        }
        } finally {
            janitor.rollbackIfNeeded()
        }
    }

    fun exportSceneBatches(
        request: ExportRequest,
        sceneBatches: List<FrameRenderUtils.SceneFrameBatch>
    ): ExportResult {
        val janitor = CreatedDocumentJanitor(context, documentGateway)
        return try {
        runCatching {
            if (sceneBatches.isEmpty() || sceneBatches.all { it.frames.isEmpty() }) {
                return ExportResult(success = false, errorMessage = "No hay escenas con frames para exportar")
            }

            val destination = request.destination as? ExportDestination.Directory
                ?: return ExportResult(success = false, errorMessage = "La secuencia PNG requiere elegir una carpeta")

            val exportDirUri = janitor.track(
                documentGateway.createDirectory(
                    context = context,
                    parentTreeUri = destination.uri,
                    displayName = request.suggestedName
                )
            )

            val indexWidth = sceneBatches.size.toString().length.coerceAtLeast(2)
            sceneBatches.forEach { batch ->
                val sceneFolderName = buildSceneFolderName(
                    sceneIndex = batch.sceneIndex,
                    sceneName = batch.sceneName,
                    padWidth = indexWidth
                )
                val sceneDirUri = janitor.track(
                    documentGateway.createChildDirectory(
                        context = context,
                        parentDocumentUri = exportDirUri,
                        displayName = sceneFolderName
                    )
                )
                batch.frames.forEachIndexed { frameIndex, bitmap ->
                    writeFrameBitmap(
                        parentDocumentUri = sceneDirUri,
                        frameIndex = frameIndex,
                        bitmap = bitmap,
                        janitor = janitor
                    )
                }
            }

            janitor.commit()
            ExportResult(
                success = true,
                outputUri = exportDirUri.toString(),
                displayName = request.suggestedName
            )
        }.getOrElse {
            if (it is ExportCancelledException) throw it
            ExportResult(success = false, errorMessage = it.message)
        }
        } finally {
            janitor.rollbackIfNeeded()
        }
    }

    private fun writeFrameBitmap(
        parentDocumentUri: android.net.Uri,
        frameIndex: Int,
        bitmap: Bitmap,
        janitor: CreatedDocumentJanitor
    ) {
        val fileName = "frame_${(frameIndex + 1).toString().padStart(4, '0')}.png"
        val out = janitor.track(
            documentGateway.createDocument(
                context = context,
                parentDocumentUri = parentDocumentUri,
                mimeType = "image/png",
                displayName = fileName
            )
        )
        documentGateway.openOutputStream(context, out).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
    }

    private fun buildSceneFolderName(
        sceneIndex: Int,
        sceneName: String,
        padWidth: Int
    ): String {
        val safeSceneName = ExportRequestValidator.sanitizeFileName(sceneName).ifBlank { "scene_${sceneIndex + 1}" }
        return "${(sceneIndex + 1).toString().padStart(padWidth, '0')}_$safeSceneName"
    }
}
