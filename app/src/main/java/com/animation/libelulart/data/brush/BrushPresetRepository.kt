package com.animation.libelulart.data.brush

import android.content.Context
import com.animation.libelulart.model.BrushEngineProfile
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushStrokeIntervalMode
import com.animation.libelulart.model.BrushTipAngleMode
import com.animation.libelulart.model.BrushTipRepeatMethod
import com.animation.libelulart.model.BrushTextureApplicationMode
import com.animation.libelulart.model.BrushTextureBlendMode
import com.animation.libelulart.model.BrushTiltResponseProfile
import com.animation.libelulart.model.BrushToolGroup
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.resolveBrushEngineProfile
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
        val existingFactoryByKey = existing
            .mapNotNull { preset -> preset.factoryKey?.let { it to preset } }
            .toMap()

        val refreshedFactoryPresets = factoryPresetDefinitions().mapIndexed { index, definition ->
            val previous = existingFactoryByKey[definition.factoryKey]
            definition.toPreset(
                createdAt = previous?.createdAt ?: FACTORY_CREATED_AT_BASE + index,
                isFavorite = previous?.isFavorite ?: false
            ).mergeEditableState(previous)
        }
        val updated = refreshedFactoryPresets
            .sortedBy { it.createdAt }

        if (updated == existing) {
            return existing.sortedBy { it.createdAt }
        }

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

    fun updateFavorite(id: String, isFavorite: Boolean): List<BrushPreset> = synchronized(ioLock) {
        val presets = loadPresets()
        if (presets.none { it.id == id }) return presets
        val updated = presets
            .map { preset ->
                if (preset.id == id) preset.copy(isFavorite = isFavorite) else preset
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

    fun updateFactorySlot(preset: BrushPreset): List<BrushPreset> = synchronized(ioLock) {
        require(preset.factoryKey in FACTORY_PRESET_KEYS) { "El slot de fabrica no es valido" }
        val presets = loadPresets()
        val existingByKey = presets
            .mapNotNull { candidate -> candidate.factoryKey?.let { it to candidate } }
            .toMap()
        val current = existingByKey[preset.factoryKey]
        val updatedFactoryPresets = factoryPresetDefinitions().mapIndexed { index, candidate ->
            when (candidate.factoryKey) {
                preset.factoryKey -> candidate.toPreset(
                    createdAt = current?.createdAt ?: FACTORY_CREATED_AT_BASE + index,
                    isFavorite = preset.isFavorite
                ).mergeEditableState(preset)

                else -> candidate.toPreset(
                    createdAt = existingByKey[candidate.factoryKey]?.createdAt ?: FACTORY_CREATED_AT_BASE + index,
                    isFavorite = existingByKey[candidate.factoryKey]?.isFavorite ?: false
                ).mergeEditableState(existingByKey[candidate.factoryKey])
            }
        }.sortedBy { it.createdAt }
        writePresets(updatedFactoryPresets)
        return updatedFactoryPresets
    }

    fun resetFactoryPreset(factoryKey: String): List<BrushPreset> = synchronized(ioLock) {
        require(factoryKey in FACTORY_PRESET_KEYS) { "El slot de fabrica no es valido" }
        val presets = loadPresets()
        val existingByKey = presets
            .mapNotNull { candidate -> candidate.factoryKey?.let { it to candidate } }
            .toMap()
        val updated = factoryPresetDefinitions().mapIndexed { index, definition ->
            val previous = existingByKey[definition.factoryKey]
            if (definition.factoryKey == factoryKey) {
                definition.toPreset(
                    createdAt = previous?.createdAt ?: FACTORY_CREATED_AT_BASE + index,
                    isFavorite = previous?.isFavorite ?: false
                )
            } else {
                definition.toPreset(
                    createdAt = previous?.createdAt ?: FACTORY_CREATED_AT_BASE + index,
                    isFavorite = previous?.isFavorite ?: false
                ).mergeEditableState(previous)
            }
        }.sortedBy { it.createdAt }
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
            put("flow", preset.flow.toDouble())
            put("hardness", preset.hardness.toDouble())
            put("textureStrength", preset.textureStrength.toDouble())
            put("pressureSizeEnabled", preset.pressureSizeEnabled)
            put("pressureOpacityEnabled", preset.pressureOpacityEnabled)
            put("stabilization", preset.stabilization.toDouble())
            put("smoothing", preset.smoothing.toDouble())
            put("shape", preset.shape.name)
            put("spacing", preset.spacing.toDouble())
            put("customTexturePath", preset.customTexturePath)
            put("brushTipReference", preset.brushTipReference)
            put("paperTextureReference", preset.paperTextureReference)
            put("textureApplicationMode", preset.textureApplicationMode.name)
            put("textureBlendMode", preset.textureBlendMode.name)
            put("tipDensity", preset.tipDensity.toDouble())
            put("tiltResponseProfile", preset.tiltResponseProfile.name)
            put("adjustDensityByGap", preset.adjustDensityByGap)
            put("textureDensity", preset.textureDensity.toDouble())
            put("textureEmphasizeDensity", preset.textureEmphasizeDensity)
            put("textureBrightness", preset.textureBrightness.toDouble())
            put("textureContrast", preset.textureContrast.toDouble())
            put("textureScaleRatio", preset.textureScaleRatio.toDouble())
            put("textureRotationAngle", preset.textureRotationAngle.toDouble())
            put("strokeIntervalMode", preset.strokeIntervalMode.name)
            put("fixedStrokeInterval", preset.fixedStrokeInterval.toDouble())
            put("continuousSpraying", preset.continuousSpraying)
            put("tipAngleMode", preset.tipAngleMode.name)
            put("tipRepeatMethod", preset.tipRepeatMethod.name)
            put("engineProfile", preset.engineProfile.name)
            put("toolGroup", preset.toolGroup)
            put("isFavorite", preset.isFavorite)
            put("factoryKey", preset.factoryKey)
            put("createdAt", preset.createdAt)
        }
    }

    private fun brushPresetFromJson(
        obj: JSONObject,
        strict: Boolean
    ): BrushPreset? {
        val tool = runCatching { DrawingTool.valueOf(obj.optString("tool", DrawingTool.PEN.name)) }
            .getOrDefault(DrawingTool.PEN)
            .let { if (it == DrawingTool.BRUSH) DrawingTool.BRUSH else DrawingTool.PEN }
        val shape = runCatching { BrushShape.valueOf(obj.optString("shape", BrushShape.ROUND.name)) }
            .getOrDefault(BrushShape.ROUND)

        val sanitizedName = sanitizePresetName(
            rawName = obj.optString("name"),
            allowFallback = !strict
        ) ?: return null
        val factoryKey = obj.optString("factoryKey").takeIf { it in KNOWN_FACTORY_PRESET_KEYS }
        val textureApplicationMode = obj.optString("textureApplicationMode").takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { BrushTextureApplicationMode.valueOf(raw) }.getOrNull()
        } ?: BrushTextureApplicationMode.PER_STROKE
        val textureBlendMode = obj.optString("textureBlendMode").takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { BrushTextureBlendMode.valueOf(raw) }.getOrNull()
        } ?: BrushTextureBlendMode.NORMAL
        val tiltResponseProfile = obj.optString("tiltResponseProfile").takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { BrushTiltResponseProfile.valueOf(raw) }.getOrNull()
        } ?: BrushTiltResponseProfile.NONE
        val strokeIntervalMode = obj.optString("strokeIntervalMode").takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { BrushStrokeIntervalMode.valueOf(raw) }.getOrNull()
        } ?: BrushStrokeIntervalMode.NORMAL
        val tipAngleMode = obj.optString("tipAngleMode").takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { BrushTipAngleMode.valueOf(raw) }.getOrNull()
        } ?: BrushTipAngleMode.STROKE_DIRECTION
        val tipRepeatMethod = obj.optString("tipRepeatMethod").takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { BrushTipRepeatMethod.valueOf(raw) }.getOrNull()
        } ?: BrushTipRepeatMethod.REPEAT
        val engineProfile = resolveBrushEngineProfile(
            engineProfile = obj.optString("engineProfile").takeIf { it.isNotBlank() }?.let { raw ->
                runCatching { BrushEngineProfile.valueOf(raw) }.getOrNull()
            },
            factoryKey = factoryKey,
            tool = tool,
            shape = shape
        )

        return BrushPreset(
            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
            name = sanitizedName,
            color = obj.optInt("color", BrushPreset(name = "Preset").color),
            tool = tool,
            size = obj.optDouble("size", BrushPreset(name = "Preset").size.toDouble()).toFloat(),
            opacity = obj.optDouble("opacity", BrushPreset(name = "Preset").opacity.toDouble()).toFloat(),
            flow = obj.optDouble("flow", BrushPreset(name = "Preset").flow.toDouble()).toFloat(),
            hardness = obj.optDouble("hardness", BrushPreset(name = "Preset").hardness.toDouble()).toFloat(),
            textureStrength = obj.optDouble("textureStrength", BrushPreset(name = "Preset").textureStrength.toDouble()).toFloat(),
            pressureSizeEnabled = obj.optBoolean("pressureSizeEnabled", true),
            pressureOpacityEnabled = obj.optBoolean("pressureOpacityEnabled", true),
            stabilization = obj.optDouble("stabilization", 0.0).toFloat(),
            smoothing = obj.optDouble("smoothing", 0.0).toFloat(),
            shape = shape,
            spacing = obj.optDouble("spacing", 0.0).toFloat(),
            customTexturePath = obj.optString("customTexturePath").takeIf { it.isNotBlank() },
            brushTipReference = obj.optString("brushTipReference").takeIf { it.isNotBlank() },
            paperTextureReference = obj.optString("paperTextureReference").takeIf { it.isNotBlank() },
            textureApplicationMode = textureApplicationMode,
            textureBlendMode = textureBlendMode,
            tipDensity = obj.optDouble("tipDensity", BrushPreset(name = "Preset").tipDensity.toDouble()).toFloat(),
            tiltResponseProfile = tiltResponseProfile,
            adjustDensityByGap = obj.optBoolean("adjustDensityByGap", BrushPreset(name = "Preset").adjustDensityByGap),
            textureDensity = obj.optDouble("textureDensity", BrushPreset(name = "Preset").textureDensity.toDouble()).toFloat(),
            textureEmphasizeDensity = obj.optBoolean(
                "textureEmphasizeDensity",
                BrushPreset(name = "Preset").textureEmphasizeDensity
            ),
            textureBrightness = obj.optDouble("textureBrightness", BrushPreset(name = "Preset").textureBrightness.toDouble()).toFloat(),
            textureContrast = obj.optDouble("textureContrast", BrushPreset(name = "Preset").textureContrast.toDouble()).toFloat(),
            textureScaleRatio = obj.optDouble("textureScaleRatio", BrushPreset(name = "Preset").textureScaleRatio.toDouble()).toFloat(),
            textureRotationAngle = obj.optDouble("textureRotationAngle", BrushPreset(name = "Preset").textureRotationAngle.toDouble()).toFloat(),
            strokeIntervalMode = strokeIntervalMode,
            fixedStrokeInterval = obj.optDouble("fixedStrokeInterval", BrushPreset(name = "Preset").fixedStrokeInterval.toDouble()).toFloat(),
            continuousSpraying = obj.optBoolean("continuousSpraying", BrushPreset(name = "Preset").continuousSpraying),
            tipAngleMode = tipAngleMode,
            tipRepeatMethod = tipRepeatMethod,
            engineProfile = engineProfile,
            toolGroup = obj.optString("toolGroup").takeIf { it.isNotBlank() },
            isFavorite = obj.optBoolean("isFavorite", false),
            factoryKey = factoryKey,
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
        private const val STORAGE_VERSION = 2
        private const val JSON_INDENT_SPACES = 2
        private const val DEFAULT_PRESET_NAME = "Preset"
        private const val FACTORY_TEXTURE_PREFIX = "asset://brushes/"
        private const val INTERNAL_TEXTURE_PREFIX = "asset://brushes/internal/"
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
            "real_pencil",
            "clean_liner",
            "g_pen",
            "brush_pen",
            "marker_fill"
        )
        private val RETIRED_FACTORY_PRESET_KEYS = setOf(
            "draft_2b",
            "dry_pencil",
            "charcoal_edge",
            "turnip_pen",
            "technical_pen",
            "studio_brush",
            "script_nib",
            "dry_marker"
        )
        private val KNOWN_FACTORY_PRESET_KEYS = FACTORY_PRESET_KEYS.toSet() + RETIRED_FACTORY_PRESET_KEYS
        private val RESERVED_FACTORY_PRESET_KEYS = KNOWN_FACTORY_PRESET_KEYS + LEGACY_FACTORY_PRESET_KEYS

        private fun factoryPresetDefinitions(): List<FactoryPresetDefinition> {
            return listOf(
                FactoryPresetDefinition(
                    factoryKey = "hb_sketch",
                    name = "HB Sketch",
                    engineProfile = BrushEngineProfile.HB_SKETCH,
                    tool = DrawingTool.PEN,
                    textureReference = null,
                    brushTipReference = "${INTERNAL_TEXTURE_PREFIX}graphite_sharp_tip.png",
                    paperTextureReference = "${INTERNAL_TEXTURE_PREFIX}paper_tooth_fine.png",
                    size = 5.2f,
                    opacity = 0.34f,
                    flow = 0.48f,
                    hardness = 0.68f,
                    textureStrength = 0.58f,
                    pressureSizeEnabled = true,
                    pressureOpacityEnabled = true,
                    stabilization = 0.08f,
                    smoothing = 0.06f,
                    shape = BrushShape.PENCIL,
                    spacing = 0.04f,
                    textureApplicationMode = BrushTextureApplicationMode.PER_STAMP,
                    textureBlendMode = BrushTextureBlendMode.MULTIPLY,
                    tipDensity = 0.42f,
                    tiltResponseProfile = BrushTiltResponseProfile.GRAPHITE_SHADE,
                    adjustDensityByGap = true,
                    textureDensity = 0.56f,
                    textureBrightness = -0.02f,
                    textureContrast = 0.06f,
                    textureScaleRatio = 0.88f,
                    strokeIntervalMode = BrushStrokeIntervalMode.FIXED,
                    fixedStrokeInterval = 0.038f,
                    tipAngleMode = BrushTipAngleMode.STROKE_DIRECTION,
                    tipRepeatMethod = BrushTipRepeatMethod.REPEAT,
                    toolGroup = BrushToolGroup.BOCETO
                ),
                FactoryPresetDefinition(
                    factoryKey = "real_pencil",
                    name = "Real Pencil",
                    engineProfile = BrushEngineProfile.REAL_PENCIL,
                    tool = DrawingTool.PEN,
                    textureReference = null,
                    brushTipReference = "${INTERNAL_TEXTURE_PREFIX}graphite_hybrid_tip.png",
                    paperTextureReference = "${INTERNAL_TEXTURE_PREFIX}paper_tooth_mid.png",
                    size = 11.4f,
                    opacity = 0.56f,
                    flow = 0.78f,
                    hardness = 0.74f,
                    textureStrength = 0.62f,
                    pressureSizeEnabled = true,
                    pressureOpacityEnabled = true,
                    stabilization = 0.05f,
                    smoothing = 0.05f,
                    shape = BrushShape.PENCIL,
                    spacing = 0.025f,
                    textureApplicationMode = BrushTextureApplicationMode.PER_STAMP,
                    textureBlendMode = BrushTextureBlendMode.NORMAL,
                    tipDensity = 0.72f,
                    tiltResponseProfile = BrushTiltResponseProfile.GRAPHITE_SHADE,
                    adjustDensityByGap = true,
                    textureDensity = 0.64f,
                    textureBrightness = 0f,
                    textureContrast = 0.04f,
                    textureScaleRatio = 0.96f,
                    strokeIntervalMode = BrushStrokeIntervalMode.FIXED,
                    fixedStrokeInterval = 0.04f,
                    tipAngleMode = BrushTipAngleMode.STROKE_DIRECTION,
                    tipRepeatMethod = BrushTipRepeatMethod.REPEAT,
                    toolGroup = BrushToolGroup.BOCETO
                ),
                FactoryPresetDefinition(
                    factoryKey = "clean_liner",
                    name = "Ink Default",
                    engineProfile = BrushEngineProfile.CLEAN_LINER,
                    tool = DrawingTool.PEN,
                    textureReference = "${FACTORY_TEXTURE_PREFIX}ink_tip.png",
                    size = 5.4f,
                    opacity = 1f,
                    flow = 1f,
                    hardness = 0.96f,
                    textureStrength = 0.24f,
                    pressureSizeEnabled = true,
                    pressureOpacityEnabled = false,
                    stabilization = 0.48f,
                    smoothing = 0.16f,
                    shape = BrushShape.ROUND,
                    spacing = 0.03f,
                    toolGroup = BrushToolGroup.INKING
                ),
                FactoryPresetDefinition(
                    factoryKey = "g_pen",
                    name = "G Pen",
                    engineProfile = BrushEngineProfile.G_PEN,
                    tool = DrawingTool.PEN,
                    textureReference = null,
                    size = 6f,
                    opacity = 1f,
                    flow = 1f,
                    hardness = 0.94f,
                    textureStrength = 0f,
                    pressureSizeEnabled = true,
                    pressureOpacityEnabled = false,
                    stabilization = 0.28f,
                    smoothing = 0.08f,
                    shape = BrushShape.ROUND,
                    spacing = 0.01f,
                    toolGroup = BrushToolGroup.INKING
                ),
                FactoryPresetDefinition(
                    factoryKey = "brush_pen",
                    name = "Brush Pen",
                    engineProfile = BrushEngineProfile.BRUSH_PEN,
                    tool = DrawingTool.BRUSH,
                    textureReference = "${FACTORY_TEXTURE_PREFIX}polyhaven_leather_tip.png",
                    size = 15.5f,
                    opacity = 0.9f,
                    flow = 0.86f,
                    hardness = 0.72f,
                    textureStrength = 0.66f,
                    pressureSizeEnabled = true,
                    pressureOpacityEnabled = true,
                    stabilization = 0.2f,
                    smoothing = 0.1f,
                    shape = BrushShape.CALLIGRAPHY,
                    spacing = 0.04f,
                    toolGroup = BrushToolGroup.INKING
                ),
                FactoryPresetDefinition(
                    factoryKey = "marker_fill",
                    name = "Marker Fill",
                    engineProfile = BrushEngineProfile.MARKER_FILL,
                    tool = DrawingTool.BRUSH,
                    textureReference = null,
                    size = 32f,
                    opacity = 0.8f,
                    flow = 0.94f,
                    hardness = 0.72f,
                    textureStrength = 0f,
                    pressureSizeEnabled = false,
                    pressureOpacityEnabled = false,
                    stabilization = 0.08f,
                    smoothing = 0.06f,
                    shape = BrushShape.MARKER,
                    spacing = 0.1f,
                    toolGroup = BrushToolGroup.MARKERS
                )
            )
        }
    }

    private data class FactoryPresetDefinition(
        val factoryKey: String,
        val name: String,
        val color: Int = BrushPreset(name = "Preset").color,
        val engineProfile: BrushEngineProfile,
        val tool: DrawingTool,
        val textureReference: String?,
        val brushTipReference: String? = null,
        val paperTextureReference: String? = null,
        val size: Float,
        val opacity: Float,
        val flow: Float = BrushPreset(name = "Preset").flow,
        val hardness: Float = BrushPreset(name = "Preset").hardness,
        val textureStrength: Float = BrushPreset(name = "Preset").textureStrength,
        val pressureSizeEnabled: Boolean,
        val pressureOpacityEnabled: Boolean,
        val stabilization: Float,
        val smoothing: Float,
        val shape: BrushShape,
        val spacing: Float,
        val textureApplicationMode: BrushTextureApplicationMode = BrushTextureApplicationMode.PER_STROKE,
        val textureBlendMode: BrushTextureBlendMode = BrushTextureBlendMode.NORMAL,
        val tipDensity: Float = BrushPreset(name = "Preset").tipDensity,
        val tiltResponseProfile: BrushTiltResponseProfile = BrushTiltResponseProfile.NONE,
        val adjustDensityByGap: Boolean = BrushPreset(name = "Preset").adjustDensityByGap,
        val textureDensity: Float = BrushPreset(name = "Preset").textureDensity,
        val textureEmphasizeDensity: Boolean = BrushPreset(name = "Preset").textureEmphasizeDensity,
        val textureBrightness: Float = BrushPreset(name = "Preset").textureBrightness,
        val textureContrast: Float = BrushPreset(name = "Preset").textureContrast,
        val textureScaleRatio: Float = BrushPreset(name = "Preset").textureScaleRatio,
        val textureRotationAngle: Float = BrushPreset(name = "Preset").textureRotationAngle,
        val strokeIntervalMode: BrushStrokeIntervalMode = BrushPreset(name = "Preset").strokeIntervalMode,
        val fixedStrokeInterval: Float = BrushPreset(name = "Preset").fixedStrokeInterval,
        val continuousSpraying: Boolean = BrushPreset(name = "Preset").continuousSpraying,
        val tipAngleMode: BrushTipAngleMode = BrushPreset(name = "Preset").tipAngleMode,
        val tipRepeatMethod: BrushTipRepeatMethod = BrushPreset(name = "Preset").tipRepeatMethod,
        val toolGroup: BrushToolGroup
    ) {
        fun toPreset(
            createdAt: Long,
            isFavorite: Boolean
        ): BrushPreset {
            return BrushPreset(
                id = "factory-$factoryKey",
                name = name,
                color = color,
                tool = tool,
                size = size,
                opacity = opacity,
                flow = flow,
                hardness = hardness,
                textureStrength = textureStrength,
                pressureSizeEnabled = pressureSizeEnabled,
                pressureOpacityEnabled = pressureOpacityEnabled,
                stabilization = stabilization,
                smoothing = smoothing,
                shape = shape,
                spacing = spacing,
                customTexturePath = textureReference,
                brushTipReference = brushTipReference,
                paperTextureReference = paperTextureReference,
                textureApplicationMode = textureApplicationMode,
                textureBlendMode = textureBlendMode,
                tipDensity = tipDensity,
                tiltResponseProfile = tiltResponseProfile,
                adjustDensityByGap = adjustDensityByGap,
                textureDensity = textureDensity,
                textureEmphasizeDensity = textureEmphasizeDensity,
                textureBrightness = textureBrightness,
                textureContrast = textureContrast,
                textureScaleRatio = textureScaleRatio,
                textureRotationAngle = textureRotationAngle,
                strokeIntervalMode = strokeIntervalMode,
                fixedStrokeInterval = fixedStrokeInterval,
                continuousSpraying = continuousSpraying,
                tipAngleMode = tipAngleMode,
                tipRepeatMethod = tipRepeatMethod,
                engineProfile = engineProfile,
                toolGroup = toolGroup.name,
                isFavorite = isFavorite,
                factoryKey = factoryKey,
                createdAt = createdAt
            )
        }
    }

    private fun BrushPreset.mergeEditableState(previous: BrushPreset?): BrushPreset {
        if (previous == null) return this
        return copy(
            color = previous.color,
            tool = previous.tool,
            size = previous.size,
            opacity = previous.opacity,
            flow = previous.flow,
            hardness = previous.hardness,
            textureStrength = previous.textureStrength,
            pressureSizeEnabled = previous.pressureSizeEnabled,
            pressureOpacityEnabled = previous.pressureOpacityEnabled,
            stabilization = previous.stabilization,
            smoothing = previous.smoothing,
            shape = previous.shape,
            spacing = previous.spacing,
            customTexturePath = previous.customTexturePath.takeIf(::isRetainedReference) ?: customTexturePath,
            brushTipReference = previous.brushTipReference.takeIf(::isRetainedReference) ?: brushTipReference,
            paperTextureReference = previous.paperTextureReference.takeIf(::isRetainedReference) ?: paperTextureReference,
            textureApplicationMode = previous.textureApplicationMode,
            textureBlendMode = previous.textureBlendMode,
            tipDensity = previous.tipDensity,
            tiltResponseProfile = previous.tiltResponseProfile,
            adjustDensityByGap = previous.adjustDensityByGap,
            textureDensity = previous.textureDensity,
            textureEmphasizeDensity = previous.textureEmphasizeDensity,
            textureBrightness = previous.textureBrightness,
            textureContrast = previous.textureContrast,
            textureScaleRatio = previous.textureScaleRatio,
            textureRotationAngle = previous.textureRotationAngle,
            strokeIntervalMode = previous.strokeIntervalMode,
            fixedStrokeInterval = previous.fixedStrokeInterval,
            continuousSpraying = previous.continuousSpraying,
            tipAngleMode = previous.tipAngleMode,
            tipRepeatMethod = previous.tipRepeatMethod,
            engineProfile = previous.engineProfile,
            toolGroup = previous.toolGroup,
            isFavorite = previous.isFavorite,
            createdAt = previous.createdAt
        )
    }

    private fun isRetainedReference(reference: String?): Boolean {
        val normalized = reference?.takeIf { it.isNotBlank() } ?: return false
        return normalized.startsWith(BrushTextureReferenceLoader.ASSET_PREFIX) || File(normalized).exists()
    }
}

