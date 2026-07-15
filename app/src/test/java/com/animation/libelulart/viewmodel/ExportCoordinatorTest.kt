package com.animation.libelulart.viewmodel

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.export.AlphaVideoCapability
import com.animation.libelulart.export.ExportFormat
import com.animation.libelulart.export.PendingExportRequest
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression tests for ExportCoordinator.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExportCoordinatorTest {

    private val application: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun testExportPreparationAndFlow() {
        val viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "Export Flow Test")

        // 1. Check frame count for export
        val totalFrames = viewModel.getExportFrameCount(com.animation.libelulart.export.ExportSceneScope.ALL_SCENES)
        assertTrue(totalFrames >= 1)

        // 2. Prepare export for each supported format
        val formats = listOf(
            ExportFormat.PNG_SEQUENCE,
            ExportFormat.MP4_H264,
            ExportFormat.GIF
        )

        val expectedSuffixByFormat = mapOf(
            ExportFormat.PNG_SEQUENCE to Regex("TestExport_png_\\d{8}_\\d{6}"),
            ExportFormat.MP4_H264 to Regex("TestExport_mp4_\\d{8}_\\d{6}\\.mp4"),
            ExportFormat.GIF to Regex("TestExport_gif_\\d{8}_\\d{6}\\.gif")
        )

        for (format in formats) {
            val pendingRequest = PendingExportRequest(
                format = format,
                projectName = "TestExport",
                fps = 12,
                width = 1920,
                height = 1080
            )
            val prepared = viewModel.prepareExport(pendingRequest)
            assertNotNull("Prepared request should not be null for format $format", prepared)
            val suggested = prepared?.suggestedName
            val pattern = expectedSuffixByFormat.getValue(format)
            assertTrue(
                "suggestedName for $format should match $pattern but was '$suggested'",
                suggested != null && pattern.matches(suggested)
            )
        }

        // 3. Transparent MP4 (VIDEO_ALPHA_EXPERIMENTAL) behavior depending on capabilities
        // By default, alphaVideoCapability is Unknown, prepareExport should return null
        val pendingAlphaRequest = PendingExportRequest(
            format = ExportFormat.VIDEO_ALPHA_EXPERIMENTAL,
            projectName = "TestAlpha",
            fps = 12,
            width = 1920,
            height = 1080
        )
        val preparedAlpha = viewModel.prepareExport(pendingAlphaRequest)
        assertNull(preparedAlpha)

        // 4. Test cancel and clear methods
        viewModel.onExportDestinationCancelled()
        viewModel.clearExportFeedback()
    }

    @Test
    fun testEnsureAlphaVideoCapability() {
        val viewModel = AnimationViewModel(application)
        // Call should not crash and should trigger probe in background
        viewModel.ensureAlphaVideoCapability()
    }
}
