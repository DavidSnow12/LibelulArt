package com.animation.libelulart.data.brush

import android.content.Context
import com.animation.libelulart.model.BrushTextureEntry
import com.animation.libelulart.model.BrushTextureSource
import com.animation.libelulart.model.BrushToolGroup
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

class BrushTextureCatalog(context: Context) {

    private val appContext = context.applicationContext
    private val brushTextureStorage = BrushTextureStorage(appContext)

    fun loadEntries(favoriteReferences: Set<String> = emptySet()): List<BrushTextureEntry> {
        val entries = mutableListOf<BrushTextureEntry>()
        entries += BrushTextureEntry(
            id = PROCEDURAL_ENTRY_ID,
            name = "Procedural",
            subtitle = "Sin textura",
            reference = null,
            source = BrushTextureSource.PROCEDURAL,
            isFavorite = false
        )
        entries += loadFactoryAssetEntries(favoriteReferences)
        entries += loadImportedEntries(favoriteReferences)
        return entries
    }

    private fun loadFactoryAssetEntries(favoriteReferences: Set<String>): List<BrushTextureEntry> {
        val manifestEntries = loadManifestEntries()
        if (manifestEntries.isNotEmpty()) {
            return manifestEntries.map { manifest ->
                BrushTextureEntry(
                    id = manifest.id,
                    name = manifest.displayName,
                    subtitle = manifest.subtitle,
                    reference = manifest.reference,
                    source = BrushTextureSource.FACTORY_ASSET,
                    toolGroup = manifest.group,
                    mood = manifest.mood,
                    license = manifest.license,
                    sourceUrl = manifest.sourceUrl,
                    attribution = manifest.attribution,
                    defaultForFactoryKeys = manifest.defaultForFactoryKeys,
                    isFavorite = manifest.reference in favoriteReferences
                )
            }
        }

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
            val reference = "${BrushTextureReferenceLoader.ASSET_PREFIX}$ASSET_DIRECTORY/$assetFileName"
            BrushTextureEntry(
                id = "factory:$assetFileName",
                name = metadata.first,
                subtitle = metadata.second,
                reference = reference,
                source = BrushTextureSource.FACTORY_ASSET,
                toolGroup = BrushToolGroup.TEXTURAS,
                mood = metadata.second,
                license = "CC0/Internal",
                sourceUrl = null,
                attribution = null,
                defaultForFactoryKeys = emptyList(),
                isFavorite = reference in favoriteReferences
            )
        }
    }

    private fun loadImportedEntries(favoriteReferences: Set<String>): List<BrushTextureEntry> {
        return brushTextureStorage.listImportedTextures().map { file ->
            BrushTextureEntry(
                id = "imported:${file.name}",
                name = cleanTextureName(file.nameWithoutExtension),
                subtitle = "Importada",
                reference = file.absolutePath,
                source = BrushTextureSource.IMPORTED,
                toolGroup = BrushToolGroup.IMPORTADAS,
                mood = "Importada",
                license = "Usuario",
                sourceUrl = null,
                attribution = null,
                defaultForFactoryKeys = emptyList(),
                isFavorite = file.absolutePath in favoriteReferences
            )
        }
    }

    private fun loadManifestEntries(): List<FactoryTextureManifestEntry> {
        return runCatching {
            appContext.assets.open(FACTORY_CATALOG_FILE).bufferedReader().use { reader ->
                val root = JSONObject(reader.readText())
                val array = root.optJSONArray("textures") ?: JSONArray()
                buildList {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        val assetFileName = item.optString("assetFileName").takeIf { it.isNotBlank() } ?: continue
                        val reference = "${BrushTextureReferenceLoader.ASSET_PREFIX}$ASSET_DIRECTORY/$assetFileName"
                        add(
                            FactoryTextureManifestEntry(
                                id = item.optString("id").ifBlank { "factory:$assetFileName" },
                                displayName = item.optString("displayName").ifBlank { cleanTextureName(assetFileName.substringBeforeLast('.')) },
                                subtitle = item.optString("subtitle").ifBlank { "Factory tip" },
                                reference = reference,
                                group = item.optString("group").takeIf { it.isNotBlank() }?.let {
                                    runCatching { BrushToolGroup.valueOf(it) }.getOrDefault(BrushToolGroup.TEXTURAS)
                                } ?: BrushToolGroup.TEXTURAS,
                                mood = item.optString("mood"),
                                license = item.optString("license"),
                                sourceUrl = item.optString("sourceUrl").takeIf { it.isNotBlank() && it != "null" },
                                attribution = item.optString("attribution").takeIf { it.isNotBlank() && it != "null" },
                                defaultForFactoryKeys = item.optJSONArray("defaultForFactoryKeys")?.let { keys ->
                                    buildList {
                                        for (keyIndex in 0 until keys.length()) {
                                            keys.optString(keyIndex).takeIf { it.isNotBlank() }?.let(::add)
                                        }
                                    }
                                }.orEmpty()
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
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
        private const val FACTORY_CATALOG_FILE = "$ASSET_DIRECTORY/factory_catalog.json"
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

    private data class FactoryTextureManifestEntry(
        val id: String,
        val displayName: String,
        val subtitle: String,
        val reference: String,
        val group: BrushToolGroup,
        val mood: String,
        val license: String,
        val sourceUrl: String?,
        val attribution: String?,
        val defaultForFactoryKeys: List<String>
    )
}
