package com.animation.libelulart.export

import android.content.Context
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.TextLayerContent
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Sprint3 E-20: export a **Lottie-compatible** JSON skeleton from the project
 * timeline (text layers + solid placeholders + markers). Raster art is not
 * embedded; use PNG/MP4 for full-frame fidelity. Output opens in Lottie
 * viewers as structure/timing reference.
 */
class LottieExporter(
    private val context: Context,
    private val documentGateway: DocumentExportGateway = DocumentExportUtils
) {

    fun export(project: AnimationProject, request: ExportRequest): ExportResult {
        val destination = request.destination as? ExportDestination.Document
            ?: return ExportResult(success = false, errorMessage = "Lottie requiere un archivo de destino")

        return runCatching {
            val w = (request.outputWidth ?: request.width).coerceAtLeast(1)
            val h = (request.outputHeight ?: request.height).coerceAtLeast(1)
            val fps = request.fps.coerceAtLeast(1).toDouble()
            val scenes = when (request.sceneScope) {
                ExportSceneScope.CURRENT_SCENE -> {
                    val active = project.scenes.firstOrNull { it.id == project.activeSceneId }
                        ?: project.scenes.firstOrNull()
                    listOfNotNull(active)
                }
                ExportSceneScope.ALL_SCENES -> project.scenes
            }
            if (scenes.isEmpty()) {
                return ExportResult(success = false, errorMessage = "No hay escenas")
            }

            var globalFrames = 0
            val layers = JSONArray()
            val markers = JSONArray()
            var layerIndex = 0

            scenes.forEach { scene ->
                val sceneSlots = FrameRenderUtils.getTotalSlots(scene).coerceAtLeast(1)
                val sceneStart = globalFrames
                // Background solid
                layers.put(
                    solidLayer(
                        name = "bg_${scene.name}",
                        index = layerIndex++,
                        color = project.canvasColor,
                        w = w,
                        h = h,
                        ip = sceneStart,
                        op = sceneStart + sceneSlots
                    )
                )
                // Text layers from first block that has text (reference)
                scene.blocks.filter { !it.isAudio }.sortedBy { it.timeIndex }.forEach { block ->
                    val dur = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
                    val ip = sceneStart + block.timeIndex
                    val op = ip + dur
                    block.frame.layers.forEach { layer ->
                        val text = layer.textContent
                        if (text != null && layer.isVisible) {
                            layers.put(
                                textLayer(
                                    name = layer.name.ifBlank { "text" },
                                    index = layerIndex++,
                                    text = text,
                                    w = w,
                                    h = h,
                                    ip = ip,
                                    op = op
                                )
                            )
                        } else if (layer.isVisible && !layer.isGroupFolder) {
                            // Transparent placeholder shape for timing of drawing layers
                            layers.put(
                                nullLayer(
                                    name = layer.name.ifBlank { "layer" },
                                    index = layerIndex++,
                                    ip = ip,
                                    op = op
                                )
                            )
                        }
                    }
                }
                scene.markers.sortedBy { it.timeSlot }.forEach { marker ->
                    markers.put(
                        JSONObject().apply {
                            put("cm", marker.name.ifBlank { "marker" })
                            put("tm", sceneStart + marker.timeSlot)
                            put("dr", 0)
                        }
                    )
                }
                globalFrames += sceneSlots
            }

            val root = JSONObject().apply {
                put("v", "5.7.4")
                put("fr", fps)
                put("ip", 0)
                put("op", globalFrames)
                put("w", w)
                put("h", h)
                put("nm", request.projectName.ifBlank { project.name })
                put("ddd", 0)
                put("assets", JSONArray())
                put("layers", layers)
                put("markers", markers)
                put(
                    "meta",
                    JSONObject().apply {
                        put("g", "LibelulArt")
                        put("a", request.metadataAuthor)
                        put("k", request.metadataLicense)
                        put("d", request.metadataDescription)
                        put("tc", "#ffffff")
                    }
                )
            }

            documentGateway.openOutputStream(context, destination.uri).use { out ->
                out.write(root.toString(2).toByteArray(Charsets.UTF_8))
            }

            val meta = ExportSettingsResolver.resolvedExportMetadata(request, project.name)
            val side = ExportMetadataWriter.writeSidecars(
                context = context,
                primaryUri = destination.uri,
                suggestedName = request.suggestedName,
                meta = meta,
                extra = mapOf("format" to "lottie", "frames" to globalFrames, "fps" to fps)
            )

            ExportResult(
                success = true,
                outputUri = destination.uri.toString(),
                displayName = request.suggestedName,
                warnings = listOf(
                    "Lottie: estructura/texto/timing (sin rasters). $globalFrames frames @ ${fps.toInt()}fps"
                ) + side.warnings
            )
        }.getOrElse {
            ExportResult(success = false, errorMessage = it.message)
        }
    }

    private fun solidLayer(
        name: String,
        index: Int,
        color: Int,
        w: Int,
        h: Int,
        ip: Int,
        op: Int
    ): JSONObject {
        val r = ((color shr 16) and 0xFF) / 255.0
        val g = ((color shr 8) and 0xFF) / 255.0
        val b = (color and 0xFF) / 255.0
        return JSONObject().apply {
            put("ddd", 0)
            put("ind", index)
            put("ty", 1) // solid
            put("nm", name)
            put("sr", 1)
            put("ks", emptyTransform())
            put("ao", 0)
            put("sw", w)
            put("sh", h)
            put("sc", String.format("#%02X%02X%02X", (r * 255).roundToInt(), (g * 255).roundToInt(), (b * 255).roundToInt()))
            put("ip", ip)
            put("op", op)
            put("st", 0)
            put("bm", 0)
        }
    }

    private fun textLayer(
        name: String,
        index: Int,
        text: TextLayerContent,
        w: Int,
        h: Int,
        ip: Int,
        op: Int
    ): JSONObject {
        return JSONObject().apply {
            put("ddd", 0)
            put("ind", index)
            put("ty", 5) // text
            put("nm", name)
            put("sr", 1)
            put("ks", emptyTransform(px = w * 0.1f, py = h * 0.15f))
            put("ao", 0)
            put(
                "t",
                JSONObject().apply {
                    put(
                        "d",
                        JSONObject().apply {
                            put(
                                "k",
                                JSONArray().put(
                                    JSONObject().apply {
                                        put("s", JSONObject().apply {
                                            put("t", text.text)
                                            put("f", text.fontFamily.ifBlank { "Arial" })
                                            put("s", text.sizeSp.coerceAtLeast(8f))
                                            put("fc", jsonColor(text.color))
                                            put("j", 0)
                                            put("tr", 0)
                                            put("lh", text.sizeSp * 1.2)
                                            put("ls", 0)
                                        })
                                        put("t", 0)
                                    }
                                )
                            )
                        }
                    )
                    put("p", JSONObject())
                    put("m", JSONObject().put("g", 1).put("a", JSONObject().put("a", 0).put("k", JSONArray().put(0).put(0))))
                    put("a", JSONArray())
                }
            )
            put("ip", ip)
            put("op", op)
            put("st", 0)
            put("bm", 0)
            put("_canvas", JSONObject().put("w", w).put("h", h))
        }
    }

    private fun nullLayer(name: String, index: Int, ip: Int, op: Int): JSONObject {
        return JSONObject().apply {
            put("ddd", 0)
            put("ind", index)
            put("ty", 3) // null
            put("nm", name)
            put("sr", 1)
            put("ks", emptyTransform())
            put("ao", 0)
            put("ip", ip)
            put("op", op)
            put("st", 0)
            put("bm", 0)
        }
    }

    private fun emptyTransform(px: Float = 0f, py: Float = 0f): JSONObject {
        return JSONObject().apply {
            put("o", JSONObject().put("a", 0).put("k", 100))
            put("r", JSONObject().put("a", 0).put("k", 0))
            put("p", JSONObject().put("a", 0).put("k", JSONArray().put(px).put(py).put(0)))
            put("a", JSONObject().put("a", 0).put("k", JSONArray().put(0).put(0).put(0)))
            put("s", JSONObject().put("a", 0).put("k", JSONArray().put(100).put(100).put(100)))
        }
    }

    private fun jsonColor(argb: Int): JSONArray {
        val a = ((argb ushr 24) and 0xFF) / 255.0
        val r = ((argb ushr 16) and 0xFF) / 255.0
        val g = ((argb ushr 8) and 0xFF) / 255.0
        val b = (argb and 0xFF) / 255.0
        return JSONArray().put(r).put(g).put(b).put(a)
    }
}
