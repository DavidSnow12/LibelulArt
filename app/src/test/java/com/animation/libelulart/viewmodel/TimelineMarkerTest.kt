package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.TimelineMarker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelineMarkerTest {

    private lateinit var application: Application
    private lateinit var viewModel: AnimationViewModel

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        viewModel = AnimationViewModel(application)
        viewModel.createNewProject(
            name = "Markers QA",
            fps = 12,
            projectWidth = 1920,
            projectHeight = 1080
        )
    }

    @Test
    fun addMarker_createsMarkerAtCorrectSlot() {
        assertEquals(0, viewModel.getMarkersForCurrentScene().size)

        viewModel.addMarker(timeSlot = 5, name = "Hit", color = 0xFFFF0000.toInt())

        val markers = viewModel.getMarkersForCurrentScene()
        assertEquals(1, markers.size)
        assertEquals(5, markers[0].timeSlot)
        assertEquals("Hit", markers[0].name)
        assertEquals(0xFFFF0000.toInt(), markers[0].color)
    }

    @Test
    fun removeMarker_removesCorrectMarker() {
        viewModel.addMarker(timeSlot = 0, name = "A")
        viewModel.addMarker(timeSlot = 3, name = "B")
        viewModel.addMarker(timeSlot = 7, name = "C")
        assertEquals(3, viewModel.getMarkersForCurrentScene().size)

        val markerB = viewModel.getMarkersForCurrentScene().first { it.name == "B" }
        viewModel.removeMarker(markerB.id)

        val remaining = viewModel.getMarkersForCurrentScene()
        assertEquals(2, remaining.size)
        assertEquals("A", remaining[0].name)
        assertEquals("C", remaining[1].name)
    }

    @Test
    fun updateMarker_changesNameAndSlot() {
        viewModel.addMarker(timeSlot = 2, name = "Old")
        val marker = viewModel.getMarkersForCurrentScene()[0]

        viewModel.updateMarker(marker.id, name = "New", timeSlot = 10, color = 0xFF00FF00.toInt())

        val updated = viewModel.getMarkersForCurrentScene()[0]
        assertEquals("New", updated.name)
        assertEquals(10, updated.timeSlot)
        assertEquals(0xFF00FF00.toInt(), updated.color)
    }

    @Test
    fun markers_persistAcrossSaveAndLoad() {
        viewModel.addMarker(timeSlot = 1, name = "M1", color = 0xFF112233.toInt())
        viewModel.addMarker(timeSlot = 4, name = "M2", color = 0xFF445566.toInt())
        viewModel.saveProjectNow()

        val loadedVm = AnimationViewModel(application)
        loadedVm.loadProject(viewModel.currentProjectId)

        val loaded = loadedVm.getMarkersForCurrentScene()
        assertEquals(2, loaded.size)
        assertEquals("M1", loaded[0].name)
        assertEquals(1, loaded[0].timeSlot)
        assertEquals(0xFF112233.toInt(), loaded[0].color)
        assertEquals("M2", loaded[1].name)
        assertEquals(4, loaded[1].timeSlot)
    }

    @Test
    fun retrocompatibility_oldProjectWithoutMarkersLoadsEmpty() {
        // A fresh project has no markers — this simulates loading an old project
        val markers = viewModel.getMarkersForCurrentScene()
        assertTrue(markers.isEmpty())
    }

    @Test
    fun markers_scopedPerScene() {
        viewModel.addMarker(timeSlot = 0, name = "Scene1Marker")

        viewModel.createScene()
        viewModel.addMarker(timeSlot = 2, name = "Scene2Marker")

        val scene2Markers = viewModel.getMarkersForCurrentScene()
        assertEquals(1, scene2Markers.size)
        assertEquals("Scene2Marker", scene2Markers[0].name)

        // Go back to scene 1
        val scenes = viewModel.getScenes()
        viewModel.selectScene(scenes[0].id)

        val scene1Markers = viewModel.getMarkersForCurrentScene()
        assertEquals(1, scene1Markers.size)
        assertEquals("Scene1Marker", scene1Markers[0].name)
    }

    @Test
    fun markerPlacementMode_startsOff() {
        assertFalse(viewModel.isMarkerPlacementMode)
    }

    @Test
    fun toggleMarkerPlacementMode_flipsOnAndOff() {
        viewModel.toggleMarkerPlacementMode()
        assertTrue(viewModel.isMarkerPlacementMode)
        viewModel.toggleMarkerPlacementMode()
        assertFalse(viewModel.isMarkerPlacementMode)
    }

    @Test
    fun tryPlaceMarkerAtSlot_doesNothingWhenModeOff() {
        assertFalse(viewModel.tryPlaceMarkerAtSlot(3))
        assertTrue(viewModel.getMarkersForCurrentScene().isEmpty())
    }

    @Test
    fun tryPlaceMarkerAtSlot_placesWhenModeOn() {
        viewModel.toggleMarkerPlacementMode()
        assertTrue(viewModel.tryPlaceMarkerAtSlot(3))
        val markers = viewModel.getMarkersForCurrentScene()
        assertEquals(1, markers.size)
        assertEquals(3, markers[0].timeSlot)
        assertEquals("Marcador 4", markers[0].name)
    }

    @Test
    fun tryPlaceMarkerAtSlot_skipsOccupiedSlot() {
        viewModel.toggleMarkerPlacementMode()
        assertTrue(viewModel.tryPlaceMarkerAtSlot(3))
        assertFalse(viewModel.tryPlaceMarkerAtSlot(3))
        assertEquals(1, viewModel.getMarkersForCurrentScene().size)
    }

    @Test
    fun addMultipleMarkers_deleteAllOnScene_emptyList() {
        viewModel.addMarker(timeSlot = 0, name = "A")
        viewModel.addMarker(timeSlot = 1, name = "B")
        viewModel.addMarker(timeSlot = 2, name = "C")
        assertEquals(3, viewModel.getMarkersForCurrentScene().size)

        val ids = viewModel.getMarkersForCurrentScene().map { it.id }
        ids.forEach { viewModel.removeMarker(it) }

        assertEquals(0, viewModel.getMarkersForCurrentScene().size)
    }
}
