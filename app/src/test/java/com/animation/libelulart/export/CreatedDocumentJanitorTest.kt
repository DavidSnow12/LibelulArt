package com.animation.libelulart.export

import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CreatedDocumentJanitorTest {

    private lateinit var gateway: FakeDocumentExportGateway
    private lateinit var context: android.content.Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        gateway = FakeDocumentExportGateway()
    }

    @After
    fun tearDown() {
        gateway.cleanup()
    }

    @Test
    fun rollback_deletesTrackedDocumentsUnlessCommitted() {
        val janitor = CreatedDocumentJanitor(context, gateway)
        val dir = janitor.track(
            gateway.createDirectory(context, gateway.rootTreeUri(), "partial")
        )
        val file = janitor.track(
            gateway.createDocument(context, dir, "image/png", "frame_0001.png")
        )
        assertTrue(gateway.fileFor(file).exists())
        janitor.rollbackIfNeeded()
        assertFalse(File(gateway.fileFor(gateway.rootTreeUri()), "partial").exists())
    }

    @Test
    fun commit_keepsDocuments() {
        val janitor = CreatedDocumentJanitor(context, gateway)
        val dir = janitor.track(
            gateway.createDirectory(context, gateway.rootTreeUri(), "kept")
        )
        janitor.commit()
        janitor.rollbackIfNeeded()
        assertTrue(gateway.fileFor(dir).exists())
    }
}
