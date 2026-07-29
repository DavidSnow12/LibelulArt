package com.animation.libelulart.data.brush

import android.content.Context
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.LassoShape
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

class BrushPresetRepository(context: Context) {

    private val appContext = context.applicationContext
    private val ioLock = Any()

    fun initializeFactoryPresets(): List<BrushPreset> = synchronized(ioLock) {
        val existing = loadPresets()
        val existingFactoryKeys = existing.mapNotNull { it.factoryKey }.toSet()
        val missingPresets = factoryPresetDefinitions()
            .filterNot { it.factoryKey in existingFactoryKeys }
            .mapIndexed { index, definition ->
                BrushPreset(
                    id = "factory-${definition.factoryKey}",
                    name = definition.name,
                    color = definition.color,
                    tool = definition.tool,
                    size = definition.size,
                    opacity = definition.opacity,
                    pressureSizeEnabled = definition.pressureSizeEnabled,
                    pressureOpacityEnabled = definition.pressureOpacityEnabled,
                    stabilization = definition.stabilization,
                    smoothing = definition.smoothing,
                    shape = definition.shape,
                    spacing = definition.spacing,
                    customTexturePath = definition.textureReference,
                    factoryKey = definition.factoryKey,
                    createdAt = FACTORY_CREATED_AT_BASE + index
                )
            }

        if (missingPresets.isEmpty()) {
            return existing.sortedBy { it.createdAt }
        }

        val updated = existing.plus(missingPresets).sortedBy { it.createdAt }
        writePresets(updated)
        return updated
    }

    fun loadPresets(): List<BrushPreset> = synchronized(ioLock) {
        val file = presetFile()
        if (!file.exists()) return emptyList()
        return runCatching {
            parsePresetRoot(file.readText(), strict = false).sortedBy { it.createdAt }
        }.getOrDefault(emptyList())
    }

    fun savePreset(preset: BrushPreset): List<BrushPreset> = synchronized(ioLock) {
        val existing = loadPresets()
        val remaining = existing.filterNot { it.id == preset.id }
        val normalizedName = resolveUniqueName(
            candidate = sanitizePresetName(preset.name, allowFallback = true) ?: DEFAULT_PRESET_NAME,
            existingNames = remaining.map(BrushPreset::name)
        )
        val updated = remaining
            .plus(preset.copy(name = normalizedName))
            .sortedBy { it.createdAt }
        writePresets(updated)
        return updated
    }

    fun renamePreset(id: String, newName: String): List<BrushPreset> = synchronized(ioLock) {
        val presets = loadPresets()
        val target = presets.firstOrNull { it.id == id } ?: return presets
        require(!target.isFactoryPreset) { "Los presets de fabrica no se pueden renombrar" }
        val trimmed = newName.trim()
        require(trimmed.isNotEmpty()) { "El nombre del preset no puede estar vacio" }
        require(trimmed.length <= MAX_PRESET_NAME_LENGTH) {
            "El nombre del preset debe tener como maximo $MAX_PRESET_NAME_LENGTH caracteres"
        }

        val normalizedName = resolveUniqueName(
            candidate = trimmed,
            existingNames = presets
                .filterNot { it.id == id }
                .map(BrushPreset::name)
        )
        val updated = presets
            .map { preset ->
                if (preset.id == id) target.copy(name = normalizedName) else preset
            }
            .sortedBy { it.createdAt }
        writePresets(updated)
        return updated
    }

    fun deletePreset(presetId: String): List<BrushPreset> = synchronized(ioLock) {
        val presets = loadPresets()
        val target = presets.firstOrNull { it.id == presetId } ?: return presets
        require(!target.isFactoryPreset) { "Los presets de fabrica no se pueden borrar" }
        val updated = presets.filterNot { it.id == presetId }
        writePresets(updated)
        return updated
    }

    fun exportPresets(): String = synchronized(ioLock) {
        buildPayload(loadPresets()).toString(JSON_INDENT_SPACES)
    }

    fun importPresets(json: String): ImportResult = synchronized(ioLock) {
        val current = loadPresets()
        val presetArray = runCatching {
            parsePresetArray(json)
        }.getOrElse { error ->
            return ImportResult(
                skipped = 0,
                errors = listOf(error.message ?: "El archivo no contiene un JSON valido de presets")
            )
        }

        if (presetArray.length() == 0) {
            return ImportResult(
                skipped = 0,
                errors = listOf("El archivo no contiene presets validos")
            )
        }

        val merged = current.toMutableList()
        var importedCount = 0
        var renamedCount = 0
        var skippedCount = 0
        val errors = mutableListOf<String>()

        for (index in 0 until presetArray.length()) {
            val item = presetArray.optJSONObject(index)
            if (item == null) {
                skippedCount++
                errors += "Preset omitido en la posicion ${index + 1}: entrada JSON invalida"
                continue
            }

            val rawFactoryKey = item.optString("factoryKey").takeIf { it.isNotBlank() }
            if (rawFactoryKey in RESERVED_FACTORY_PRESET_KEYS) {
                skippedCount++
                continue
            }

            val preset = brushPresetFromJson(item, strict = true)
            if (preset == null) {
                skippedCount++
                errors += "Preset omitido en la posicion ${index + 1}: nombre invalido"
                continue
            }

            if (preset.factoryKey in FACTORY_PRESET_KEYS) {
                skippedCount++
                continue
            }

            val resolvedId = if (merged.any { it.id == preset.id }) UUID.randomUUID().toString() else preset.id
            val resolvedName = resolveUniqueName(
                candidate = preset.name,
                existingNames = merged.map(BrushPreset::name)
            )
            if (!resolvedName.equals(preset.name.trim(), ignoreCase = false)) {
                renamedCount++
            }

            val importedPreset = preset.copy(
                id = resolvedId,
                name = resolvedName
            )
            merged += importedPreset
            importedCount++
        }

        if (importedCount > 0) {
            writePresets(merged.sortedBy { it.createdAt })
        }

        return ImportResult(
            imported = importedCount,
            renamed = renamedCount,
            skipped = skippedCount,
            errors = errors
        )
    }

    private fun writePresets(presets: List<BrushPreset>) {
        val file = presetFile()
        file.parentFile?.mkdirs()
        file.writeText(buildPayload(presets).toString(JSON_INDENT_SPACES))
    }

    private fun presetFile(): File = File(appContext.filesDir, BRUSH_PRESETS_JSON)

    private fun buildPayload(presets: List<BrushPreset>): JSONObject {
        val array = JSONArray()
        presets.forEach { preset ->
            array.put(brushPresetToJson(preset))
        }
        return JSONObject().apply {
            put("version", STORAGE_VERSION)
            put("presets", array)
        }
    }

    private fun parsePresetRoot(rawJson: String, strict: Boolean): List<BrushPreset> {
        val presetArray = parsePresetArray(rawJson)
        return buildList {
            for (index in 0 until presetArray.length()) {
                val item = presetArray.optJSONObject(index) ?: continue
                val preset = brushPresetFromJson(item, strict)
                if (preset != null) {
                    add(preset)
                }
            }
        }
    }

    private fun parsePresetArray(rawJson: String): JSONArray {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return JSONArray()

        return when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> JSONObject(trimmed).optJSONArray("presets")
                ?: throw IllegalArgumentException("El JSON de presets no contiene el arreglo 'presets'")
            else -> throw IllegalArgumentException("Formato JSON de presets no reconocido")
        }
    }

    private fun brushPresetToJson(preset: BrushPreset): JSONObject {
        return JSONObject().apply {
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
            put("factoryKey", preset.factoryKey)
            put("pressureCurveX", preset.pressureCurveX.toDouble())
            put("pressureCurveY", preset.pressureCurveY.toDouble())
            put("sizeCurveX", preset.sizeCurveX.toDouble())
            put("sizeCurveY", preset.sizeCurveY.toDouble())
            put("opacityCurveX", preset.opacityCurveX.toDouble())
            put("opacityCurveY", preset.opacityCurveY.toDouble())
            put("flowCurveX", preset.flowCurveX.toDouble())
            put("flowCurveY", preset.flowCurveY.toDouble())
            put("scatterCurveX", preset.scatterCurveX.toDouble())
            put("scatterCurveY", preset.scatterCurveY.toDouble())
            put("rotationCurveX", preset.rotationCurveX.toDouble())
            put("rotationCurveY", preset.rotationCurveY.toDouble())
            put("velocitySizeAmount", preset.velocitySizeAmount.toDouble())
            put("tiltSizeAmount", preset.tiltSizeAmount.toDouble())
            put("scatterAmount", preset.scatterAmount.toDouble())
            put("sizeJitter", preset.sizeJitter.toDouble())
            put("rotationJitter", preset.rotationJitter.toDouble())
            put("stampCount", preset.stampCount)
            put("hueJitter", preset.hueJitter.toDouble())
            put("satJitter", preset.satJitter.toDouble())
            put("lumJitter", preset.lumJitter.toDouble())
            put("fillTolerance", preset.fillTolerance)
            put("fillSampleMerged", preset.fillSampleMerged)
            put("fillEightConnected", preset.fillEightConnected)
            put("eraserHardness", preset.eraserHardness.toDouble())
            put("lassoShape", preset.lassoShape.name)
            put("createdAt", preset.createdAt)
        }
    }

    private fun brushPresetFromJson(
        obj: JSONObject,
        strict: Boolean
    ): BrushPreset? {
        val tool = runCatching { DrawingTool.valueOf(obj.optString("tool", DrawingTool.PEN.name)) }
            .getOrDefault(DrawingTool.PEN)
            // BUG-BR.8: preserve ERASER pre-roundtrip (was previously demoted to PEN).
            .let { BrushPreset.normalizePersistableTool(it) }
        val shape = runCatching { BrushShape.valueOf(obj.optString("shape", BrushShape.ROUND.name)) }
            .getOrDefault(BrushShape.ROUND)
        val lassoShape = runCatching {
            LassoShape.valueOf(obj.optString("lassoShape", LassoShape.FREEHAND.name))
        }.getOrDefault(LassoShape.FREEHAND)

        val sanitizedName = sanitizePresetName(
            rawName = obj.optString("name"),
            allowFallback = !strict
        ) ?: return null

        return BrushPreset(
            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
            name = sanitizedName,
            color = obj.optInt("color", BrushPreset(name = "Preset").color),
            tool = tool,
            size = obj.optDouble("size", BrushPreset(name = "Preset").size.toDouble()).toFloat(),
            opacity = obj.optDouble("opacity", BrushPreset(name = "Preset").opacity.toDouble()).toFloat(),
            pressureSizeEnabled = obj.optBoolean("pressureSizeEnabled", true),
            pressureOpacityEnabled = obj.optBoolean("pressureOpacityEnabled", true),
            stabilization = obj.optDouble("stabilization", 0.0).toFloat(),
            smoothing = obj.optDouble("smoothing", 0.0).toFloat(),
            shape = shape,
            spacing = obj.optDouble("spacing", 0.0).toFloat(),
            customTexturePath = obj.optString("customTexturePath").takeIf { it.isNotBlank() },
            factoryKey = obj.optString("factoryKey").takeIf { it in FACTORY_PRESET_KEYS },
            pressureCurveX = obj.optDouble("pressureCurveX", 0.5).toFloat(),
            pressureCurveY = obj.optDouble("pressureCurveY", 0.5).toFloat(),
            sizeCurveX = obj.optDouble("sizeCurveX", obj.optDouble("pressureCurveX", 0.5)).toFloat(),
            sizeCurveY = obj.optDouble("sizeCurveY", obj.optDouble("pressureCurveY", 0.5)).toFloat(),
            opacityCurveX = obj.optDouble("opacityCurveX", obj.optDouble("pressureCurveX", 0.5)).toFloat(),
            opacityCurveY = obj.optDouble("opacityCurveY", obj.optDouble("pressureCurveY", 0.5)).toFloat(),
            flowCurveX = obj.optDouble("flowCurveX", 0.5).toFloat(),
            flowCurveY = obj.optDouble("flowCurveY", 0.5).toFloat(),
            scatterCurveX = obj.optDouble("scatterCurveX", 0.5).toFloat(),
            scatterCurveY = obj.optDouble("scatterCurveY", 0.5).toFloat(),
            rotationCurveX = obj.optDouble("rotationCurveX", 0.5).toFloat(),
            rotationCurveY = obj.optDouble("rotationCurveY", 0.5).toFloat(),
            velocitySizeAmount = obj.optDouble("velocitySizeAmount", 0.0).toFloat(),
            tiltSizeAmount = obj.optDouble("tiltSizeAmount", 0.0).toFloat(),
            scatterAmount = obj.optDouble("scatterAmount", 0.0).toFloat(),
            sizeJitter = obj.optDouble("sizeJitter", 0.0).toFloat(),
            rotationJitter = obj.optDouble("rotationJitter", 0.0).toFloat(),
            stampCount = obj.optInt("stampCount", 1).coerceIn(1, 8),
            hueJitter = obj.optDouble("hueJitter", 0.0).toFloat(),
            satJitter = obj.optDouble("satJitter", 0.0).toFloat(),
            lumJitter = obj.optDouble("lumJitter", 0.0).toFloat(),
            fillTolerance = obj.optInt("fillTolerance", 30).coerceIn(0, 255),
            fillSampleMerged = obj.optBoolean("fillSampleMerged", false),
            fillEightConnected = obj.optBoolean("fillEightConnected", false),
            eraserHardness = obj.optDouble("eraserHardness", 1.0).toFloat().coerceIn(0f, 1f),
            lassoShape = lassoShape,
            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
        )
    }

    private fun sanitizePresetName(
        rawName: String,
        allowFallback: Boolean
    ): String? {
        val trimmed = rawName.trim().take(MAX_PRESET_NAME_LENGTH)
        return when {
            trimmed.isNotEmpty() -> trimmed
            allowFallback -> DEFAULT_PRESET_NAME
            else -> null
        }
    }

    private fun resolveUniqueName(
        candidate: String,
        existingNames: List<String>
    ): String {
        val base = candidate.trim().ifBlank { DEFAULT_PRESET_NAME }.take(MAX_PRESET_NAME_LENGTH)
        val normalizedExisting = existingNames
            .map { it.trim().lowercase(Locale.ROOT) }
            .toSet()

        if (base.lowercase(Locale.ROOT) !in normalizedExisting) {
            return base
        }

        var suffixIndex = 2
        while (suffixIndex < 10_000) {
            val suffix = " ($suffixIndex)"
            val trimmedBase = base.take((MAX_PRESET_NAME_LENGTH - suffix.length).coerceAtLeast(1)).trimEnd()
            val resolved = "$trimmedBase$suffix"
            if (resolved.lowercase(Locale.ROOT) !in normalizedExisting) {
                return resolved
            }
            suffixIndex++
        }
        return "${base.take((MAX_PRESET_NAME_LENGTH - 6).coerceAtLeast(1)).trimEnd()} (${UUID.randomUUID().toString().take(4)})"
    }

    companion object {
        internal const val BRUSH_PRESETS_JSON = "brush_presets.json"
        private const val STORAGE_VERSION = 1
        private const val JSON_INDENT_SPACES = 2
        private const val DEFAULT_PRESET_NAME = "Preset"
        private const val FACTORY_TEXTURE_PREFIX = "asset://brushes/"
        private const val FACTORY_CREATED_AT_BASE = 1L
        internal const val MAX_PRESET_NAME_LENGTH = 48
        private val LEGACY_FACTORY_PRESET_KEYS = setOf(
            "hb_pencil",
            "watercolor_pro",
            "charcoal",
            "real_inking"
        )

        fun factorySortIndex(factoryKey: String?): Int {
            return FACTORY_PRESET_KEYS.indexOf(factoryKey).takeIf { it >= 0 } ?: Int.MAX_VALUE
        }

        private val FACTORY_PRESET_KEYS = listOf(
            "hb_sketch",
            "draft_2b",
            "clean_liner",
            "technical_pen",
            "brush_pen",
            "marker_fill",
            "dry_pencil",
            "charcoal_edge"
        )
        private val RESERVED_FACTORY_PRESET_KEYS = FACTORY_PRESET_KEYS.toSet() + LEGACY_FACTORY_PRESET_KEYS

        private fun factoryPresetDefinitions(): List<FactoryPresetDefinition> {
            return listOf(
                FactoryPresetDefinition(
                    factoryKey = "hb_sketch",
                    name = "HB Sketch",
                    tool = DrawingTool.PEN,
                    textureReference = "${FACTORY_TEXTURE_PREFIX}pencil_tip.png",
                    size = 4.5f,
                    opacity = 0.56f,
                    pressureSizeEnabled = true,
                    pressureOpacityEnabled = true,
                    stabilization = 0.1f,
                    smoothing = 0.08f,
                    shape = BrushShape.PENCIL,
                    spacing = 0.04f
                ),
                FactoryPresetDefinition(
                    factoryKey = "draft_2b",
                    name = "2B Draft",
                    tool = DrawingTool.PEN,
                    textureReference = "${FACTORY_TEXTURE_PREFIX}pencil_tip.png",
                    size = 7.5f,
                    opacity = 0.74f,
                    pressureSizeEnabled = true,
                    pressureOpacityEnabled = true,
                    stabilization = 0.06f,
                    smoothing = 0.06f,
                    shape = BrushShape.PENCIL,
                    spacing = 0.07f
                ),
                FactoryPresetDefinition(
                    factoryKey = "clean_liner",
                    name = "Clean Liner",
                    tool = DrawingTool.PEN,
                    textureReference = "${FACTORY_TEXTURE_PREFIX}ink_tip.png",
                    size = 4.2f,
                    opacity = 1f,
                    pressureSizeEnabled = true,
                    pressureOpacityEnabled = false,
                    stabilization = 0.48f,
                    smoothing = 0.16f,
                    shape = BrushShape.ROUND,
                    spacing = 0.03f
                ),
                FactoryPresetDefinition(
                    factoryKey = "technical_pen",
                    name = "Technical Pen",
                    tool = DrawingTool.PEN,
                    textureReference = null,
                    size = 3.2f,
                    opacity = 1f,
                    pressureSizeEnabled = false,
                    pressureOpacityEnabled = false,
                    stabilization = 0.3f,
                    smoothing = 0.08f,
                    shape = BrushShape.ROUND,
                    spacing = 0f
                ),
                FactoryPresetDefinition(
                    factoryKey = "brush_pen",
                    name = "Brush Pen",
                    tool = DrawingTool.BRUSH,
                    textureReference = "${FACTORY_TEXTURE_PREFIX}ink_tip.png",
                    size = 9.5f,
                    opacity = 0.9f,
                    pressureSizeEnabled = true,
                    pressureOpacityEnabled = true,
                    stabilization = 0.24f,
                    smoothing = 0.12f,
                    shape = BrushShape.CALLIGRAPHY,
                    spacing = 0.05f
                ),
                FactoryPresetDefinition(
                    factoryKey = "marker_fill",
                    name = "Marker Fill",
                    tool = DrawingTool.BRUSH,
                    textureReference = null,
                    size = 18f,
                    opacity = 0.78f,
                    pressureSizeEnabled = false,
                    pressureOpacityEnabled = false,
                    stabilization = 0.08f,
                    smoothing = 0.06f,
                    shape = BrushShape.MARKER,
                    spacing = 0.1f
                ),
                FactoryPresetDefinition(
                    factoryKey = "dry_pencil",
                    name = "Dry Pencil",
                    tool = DrawingTool.PEN,
                    textureReference = "${FACTORY_TEXTURE_PREFIX}charcoal_tip.png",
                    size = 6f,
                    opacity = 0.46f,
                    pressureSizeEnabled = true,
                    pressureOpacityEnabled = true,
                    stabilization = 0.04f,
                    smoothing = 0.06f,
                    shape = BrushShape.PENCIL,
                    spacing = 0.12f
                ),
                FactoryPresetDefinition(
                    factoryKey = "charcoal_edge",
                    name = "Charcoal Edge",
                    tool = DrawingTool.BRUSH,
                    textureReference = "${FACTORY_TEXTURE_PREFIX}charcoal_tip.png",
                    size = 16f,
                    opacity = 0.64f,
                    pressureSizeEnabled = true,
                    pressureOpacityEnabled = true,
                    stabilization = 0.05f,
                    smoothing = 0.07f,
                    shape = BrushShape.MARKER,
                    spacing = 0.18f
                )
            )
        }
    }

    private data class FactoryPresetDefinition(
        val factoryKey: String,
        val name: String,
        val color: Int = BrushPreset(name = "Preset").color,
        val tool: DrawingTool,
        val textureReference: String?,
        val size: Float,
        val opacity: Float,
        val pressureSizeEnabled: Boolean,
        val pressureOpacityEnabled: Boolean,
        val stabilization: Float,
        val smoothing: Float,
        val shape: BrushShape,
        val spacing: Float
    )
}
