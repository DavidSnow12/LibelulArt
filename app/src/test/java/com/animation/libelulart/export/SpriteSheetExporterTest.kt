package com.animation.libelulart.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.OutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SpriteSheetExporterTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun export_writesPngAtlasWithAutoGrid() {
        val frames = List(4) { i ->
            Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply {
                eraseColor(if (i % 2 == 0) Color.RED else Color.BLUE)
            }
        }
        val sink = ByteArrayOutputStream()
        val gateway = object : DocumentExportGateway {
            override fun treeRootDocumentUri(treeUri: Uri): Uri = treeUri
            override fun createDirectory(context: Context, parentTreeUri: Uri, displayName: String): Uri =
                Uri.parse("content://test/dir")
            override fun createChildDirectory(context: Context, parentDocumentUri: Uri, displayName: String): Uri =
                Uri.parse("content://test/child")
            override fun createDocument(
                context: Context,
                parentDocumentUri: Uri,
                mimeType: String,
                displayName: String
            ): Uri = Uri.parse("content://test/doc")
            override fun openOutputStream(context: Context, documentUri: Uri, mode: String): OutputStream = sink
        }
        val exporter = SpriteSheetExporter(context, gateway)
        val result = exporter.export(
            request = ExportRequest(
                format = ExportFormat.SPRITE_SHEET,
                projectName = "p",
                sceneScope = ExportSceneScope.CURRENT_SCENE,
                backgroundMode = ExportBackgroundMode.SOLID_COLOR,
                backgroundColor = Color.BLACK,
                videoCodecName = null,
                videoColorFormat = null,
                fps = 12,
                width = 8,
                height = 8,
                quality = ExportQualityPreset.MEDIUM,
                rangeStart = 0,
                rangeEnd = 3,
                destination = ExportDestination.Document(Uri.parse("content://test/out.png")),
                suggestedName = "sheet.png",
                spriteColumns = 0
            ),
            frames = frames
        )
        assertTrue(result.success)
        assertTrue(sink.size() > 32)
        // PNG signature
        val bytes = sink.toByteArray()
        assertEquals(0x89.toByte(), bytes[0])
        assertEquals('P'.code.toByte(), bytes[1])
        frames.forEach { if (!it.isRecycled) it.recycle() }
    }
}
