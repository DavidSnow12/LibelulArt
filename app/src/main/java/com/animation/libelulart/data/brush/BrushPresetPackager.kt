package com.animation.libelulart.data.brush

import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.LassoShape
import org.json.JSONObject
import java.util.UUID

object BrushPresetPackager {

    fun exportPreset(preset: BrushPreset): String {
        return JSONObject().apply {
            put("type", "libelulart_brush_preset")
            put("version", 1)
            put("preset", JSONObject().apply {
                put("id", preset.id)
                put("name", preset.name)
                put("color", preset.color)
                put("tool", preset.tool.name)
                put("size", preset.size.toDouble())
                put("opacity", preset.opacity.toDouble())
                put("pressureSizeEnabled", preset.pressureSizeEnabled)
                put("pressureOpacityEnabled", preset.pressureOpacityEnabled)
                put("stabilization", preset.stabilization.toDouble())
                put("smoothing", preset.smoothing.toDouble())
                put("shape", preset.shape.name)
                put("spacing", preset.spacing.toDouble())
                put("customTexturePath", preset.customTexturePath)
                put("pressureCurveX", preset.pressureCurveX.toDouble())
                put("pressureCurveY", preset.pressureCurveY.toDouble())
                put("fillTolerance", preset.fillTolerance)
                put("fillSampleMerged", preset.fillSampleMerged)
                put("fillEightConnected", preset.fillEightConnected)
                put("eraserHardness", preset.eraserHardness.toDouble())
                put("lassoShape", preset.lassoShape.name)
            })
        }.toString(4)
    }

    fun importPreset(json: String): BrushPreset? {
        return try {
            val root = JSONObject(json)
            val type = root.optString("type")
            if (type != "libelulart_brush_preset") return null

            val obj = root.getJSONObject("preset")
            val tool = runCatching { DrawingTool.valueOf(obj.optString("tool", DrawingTool.PEN.name)) }
                .getOrDefault(DrawingTool.PEN)
                // BUG-BR.8: keep ERASER alive on single-preset import roundtrip.
                .let { BrushPreset.normalizePersistableTool(it) }
            val shape = runCatching { BrushShape.valueOf(obj.optString("shape", BrushShape.ROUND.name)) }
                .getOrDefault(BrushShape.ROUND)
            val lassoShape = runCatching {
                LassoShape.valueOf(obj.optString("lassoShape", LassoShape.FREEHAND.name))
            }.getOrDefault(LassoShape.FREEHAND)

            val name = obj.optString("name", "Imported Brush").trim()
            val sanitizedName = if (name.isEmpty()) "Imported Brush" else name

            BrushPreset(
                id = UUID.randomUUID().toString(), // Always generate a new ID on import to avoid collisions
                name = sanitizedName,
                color = obj.optInt("color", -16777216),
                tool = tool,
                size = obj.optDouble("size", 8.0).toFloat(),
                opacity = obj.optDouble("opacity", 1.0).toFloat(),
                pressureSizeEnabled = obj.optBoolean("pressureSizeEnabled", true),
                pressureOpacityEnabled = obj.optBoolean("pressureOpacityEnabled", true),
                stabilization = obj.optDouble("stabilization", 0.0).toFloat(),
                smoothing = obj.optDouble("smoothing", 0.0).toFloat(),
                shape = shape,
                spacing = obj.optDouble("spacing", 0.0).toFloat(),
                customTexturePath = obj.optString("customTexturePath").takeIf { it.isNotBlank() },
                pressureCurveX = obj.optDouble("pressureCurveX", 0.5).toFloat(),
                pressureCurveY = obj.optDouble("pressureCurveY", 0.5).toFloat(),
                fillTolerance = obj.optInt("fillTolerance", 30).coerceIn(0, 255),
                fillSampleMerged = obj.optBoolean("fillSampleMerged", false),
                fillEightConnected = obj.optBoolean("fillEightConnected", false),
                eraserHardness = obj.optDouble("eraserHardness", 1.0).toFloat().coerceIn(0f, 1f),
                lassoShape = lassoShape,
                createdAt = System.currentTimeMillis()
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
