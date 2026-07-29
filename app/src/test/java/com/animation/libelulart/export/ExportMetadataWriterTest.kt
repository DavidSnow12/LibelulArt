package com.animation.libelulart.export

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExportMetadataWriterTest {

    @Test
    fun buildXmp_containsTitleAndAuthor() {
        val meta = ExportSettingsResolver.ResolvedExportMetadata(
            title = "Mi corto",
            author = "Ana",
            license = "CC-BY",
            description = "Prueba",
            copyright = "2026 Ana",
            software = "LibelulArt"
        )
        val xmp = ExportMetadataWriter.buildXmpPacket(meta)
        assertTrue(xmp.contains("Mi corto"))
        assertTrue(xmp.contains("Ana"))
        assertTrue(xmp.contains("CC-BY"))
        assertTrue(xmp.contains("x:xmpmeta"))
    }

    @Test
    fun buildJson_hasProfileFields() {
        val meta = ExportSettingsResolver.ResolvedExportMetadata(
            title = "T",
            author = "A",
            license = "L",
            description = "D",
            copyright = "C",
            software = "LibelulArt"
        )
        val json = ExportMetadataWriter.buildJsonProfile(meta, mapOf("fps" to 24))
        // Robolectric/org.json may stringify numbers; accept either.
        assertTrue("title", json.optString("title") == "T")
        assertTrue("author", json.optString("author") == "A")
        assertTrue("format", json.optString("format") == "libelulart-export-meta")
        val fps = when {
            json.has("fps") && !json.isNull("fps") -> json.opt("fps")
            else -> null
        }
        assertTrue("fps=$fps", fps == 24 || fps == 24L || fps?.toString() == "24")
    }

    @Test
    fun prependFfmetadata_addsGlobalTags() {
        val meta = ExportSettingsResolver.ResolvedExportMetadata(
            title = "Cap",
            author = "Bob",
            license = "",
            description = "",
            copyright = "",
            software = "LibelulArt"
        )
        val body = ExportMetadataWriter.prependFfmetadataGlobal(";FFMETADATA1\n\n[CHAPTER]\nTIMEBASE=1/1000000\n", meta)
        assertTrue(body.contains("title=Cap"))
        assertTrue(body.contains("artist=Bob"))
        assertTrue(body.contains("[CHAPTER]"))
    }
}
