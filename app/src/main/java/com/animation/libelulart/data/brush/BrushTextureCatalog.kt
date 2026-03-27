package com.animation.libelulart.data.brush

import android.content.Context
import com.animation.libelulart.model.BrushTextureEntry
import com.animation.libelulart.model.BrushTextureSource
import java.io.File

class BrushTextureCatalog(context: Context) {

    private val appContext = context.applicationContext
    private val brushTextureStorage = BrushTextureStorage(appContext)

    fun loadEntries(): List<BrushTextureEntry> {
        val entries = mutableListOf<BrushTextureEntry>()
        entries += BrushTextureEntry(
            id = PROCEDURAL_ENTRY_ID,
            name = "Procedural",
            subtitle = "Sin textura",
            reference = null,
            source = BrushTextureSource.PROCEDURAL
        )
        entries += loadFactoryAssetEntries()
        entries += loadImportedEntries()
        return entries
    }

    private fun loadFactoryAssetEntries(): List<BrushTextureEntry> {
        val discoveredAssets = runCatching {
            appContext.assets.list(ASSET_DIRECTORY)
                ?.filter { fileName -> fileName.endsWith(".png", ignoreCase = true) || fileName.endsWith(".webp", ignoreCase = true) }
                ?.sorted()
                .orEmpty()
        }.getOrDefault(emptyList())

        val ordered = LinkedHashSet<String>()
        FACTORY_ASSET_ORDER.forEach { ordered += it }
        discoveredAssets.forEach { ordered += it }

        return ordered.map { assetFileName ->
            val metadata = textureMetadataFor(assetFileName.substringBeforeLast('.'))
            BrushTextureEntry(
                id = "factory:$assetFileName",
                name = metadata.first,
                subtitle = metadata.second,
                reference = "${BrushTextureReferenceLoader.ASSET_PREFIX}$ASSET_DIRECTORY/$assetFileName",
                source = BrushTextureSource.FACTORY_ASSET
            )
        }
    }

    private fun loadImportedEntries(): List<BrushTextureEntry> {
        return brushTextureStorage.listImportedTextures().map { file ->
            BrushTextureEntry(
                id = "imported:${file.name}",
                name = cleanTextureName(file.nameWithoutExtension),
                subtitle = "Importada",
                reference = file.absolutePath,
                source = BrushTextureSource.IMPORTED
            )
        }
    }

    private fun textureMetadataFor(baseName: String): Pair<String, String> {
        return when (baseName.lowercase()) {
            "ink_tip" -> "Ink Tip" to "Ink tip"
            "pencil_tip" -> "Pencil Grain" to "Pencil grain"
            "charcoal_tip" -> "Charcoal Edge" to "Charcoal edge"
            "watercolor_tip" -> "Water Wash" to "Wash edge"
            "polyhaven_polystyrene_tip" -> "Foam Grain" to "Paper grain"
            "polyhaven_bark_edge_tip" -> "Bark Edge" to "Charcoal edge"
            "polyhaven_fabric_grain_tip" -> "Fabric Grain" to "Dry grain"
            "polyhaven_leather_tip" -> "Leather Tooth" to "Ink tip"
            "polyhaven_rock_tip" -> "Rock Dust" to "Charcoal edge"
            "polyhaven_concrete_tip" -> "Concrete Grain" to "Pencil grain"
            else -> cleanTextureName(baseName) to "Factory tip"
        }
    }

    private fun cleanTextureName(raw: String): String {
        return raw
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.lowercase().replaceFirstChar { char ->
                    if (char.isLowerCase()) char.titlecase() else char.toString()
                }
            }
            .ifBlank { "Textura" }
    }

    companion object {
        private const val ASSET_DIRECTORY = "brushes"
        private const val PROCEDURAL_ENTRY_ID = "procedural"
        private val FACTORY_ASSET_ORDER = listOf(
            "pencil_tip.png",
            "ink_tip.png",
            "charcoal_tip.png",
            "watercolor_tip.png",
            "polyhaven_polystyrene_tip.png",
            "polyhaven_bark_edge_tip.png",
            "polyhaven_fabric_grain_tip.png",
            "polyhaven_leather_tip.png",
            "polyhaven_rock_tip.png",
            "polyhaven_concrete_tip.png"
        )
    }
}
