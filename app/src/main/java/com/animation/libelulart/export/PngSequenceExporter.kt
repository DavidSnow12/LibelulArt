package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap

class PngSequenceExporter(
    private val context: Context,
    private val documentGateway: DocumentExportGateway = DocumentExportUtils
) {

    fun export(request: ExportRequest, frames: List<Bitmap>): ExportResult {
        return runCatching {
            if (frames.isEmpty()) {
                return ExportResult(success = false, errorMessage = "No hay frames para exportar")
            }

            val destination = request.destination as? ExportDestination.Directory
                ?: return ExportResult(success = false, errorMessage = "La secuencia PNG requiere elegir una carpeta")

            val exportDirUri = documentGateway.createDirectory(
                context = context,
                parentTreeUri = destination.uri,
                displayName = request.suggestedName
            )

            frames.forEachIndexed { index, bitmap ->
                writeFrameBitmap(
                    parentDocumentUri = exportDirUri,
                    frameIndex = index,
                    bitmap = bitmap
                )
            }

            ExportResult(
                success = true,
                outputUri = exportDirUri.toString(),
                displayName = request.suggestedName
            )
        }.getOrElse {
            ExportResult(success = false, errorMessage = it.message)
        }
    }

    fun exportSceneBatches(
        request: ExportRequest,
        sceneBatches: List<FrameRenderUtils.SceneFrameBatch>
    ): ExportResult {
        return runCatching {
            if (sceneBatches.isEmpty() || sceneBatches.all { it.frames.isEmpty() }) {
                return ExportResult(success = false, errorMessage = "No hay escenas con frames para exportar")
            }

            val destination = request.destination as? ExportDestination.Directory
                ?: return ExportResult(success = false, errorMessage = "La secuencia PNG requiere elegir una carpeta")

            val exportDirUri = documentGateway.createDirectory(
                context = context,
                parentTreeUri = destination.uri,
                displayName = request.suggestedName
            )

            val indexWidth = sceneBatches.size.toString().length.coerceAtLeast(2)
            sceneBatches.forEach { batch ->
                val sceneFolderName = buildSceneFolderName(
                    sceneIndex = batch.sceneIndex,
                    sceneName = batch.sceneName,
                    padWidth = indexWidth
                )
                val sceneDirUri = documentGateway.createChildDirectory(
                    context = context,
                    parentDocumentUri = exportDirUri,
                    displayName = sceneFolderName
                )
                batch.frames.forEachIndexed { frameIndex, bitmap ->
                    writeFrameBitmap(
                        parentDocumentUri = sceneDirUri,
                        frameIndex = frameIndex,
                        bitmap = bitmap
                    )
                }
            }

            ExportResult(
                success = true,
                outputUri = exportDirUri.toString(),
                displayName = request.suggestedName
            )
        }.getOrElse {
            ExportResult(success = false, errorMessage = it.message)
        }
    }

    private fun writeFrameBitmap(
        parentDocumentUri: android.net.Uri,
        frameIndex: Int,
        bitmap: Bitmap
    ) {
        val fileName = "frame_${(frameIndex + 1).toString().padStart(4, '0')}.png"
        val out = documentGateway.createDocument(
            context = context,
            parentDocumentUri = parentDocumentUri,
            mimeType = "image/png",
            displayName = fileName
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
