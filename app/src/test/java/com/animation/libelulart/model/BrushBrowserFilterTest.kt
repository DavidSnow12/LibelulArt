package com.animation.libelulart.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushBrowserFilterTest {

    private val factoryA = BrushPreset(
        id = "1",
        name = "HB Sketch",
        tool = DrawingTool.PEN,
        shape = BrushShape.PENCIL,
        factoryKey = "hb_sketch",
        createdAt = 100
    )
    private val factoryB = BrushPreset(
        id = "2",
        name = "Clean Liner",
        tool = DrawingTool.PEN,
        shape = BrushShape.ROUND,
        factoryKey = "clean_liner",
        createdAt = 200
    )
    private val user = BrushPreset(
        id = "user-1",
        name = "My Ink",
        tool = DrawingTool.BRUSH,
        shape = BrushShape.ROUND,
        createdAt = 300
    )

    @Test
    fun favoriteKey_usesFactoryKeyWhenPresent() {
        assertEquals("hb_sketch", factoryA.favoriteKey())
        assertEquals("user-1", user.favoriteKey())
    }

    @Test
    fun matchesPreset_queryTokensAndTags() {
        assertTrue(BrushBrowserFilter.matchesPreset(factoryA, "sketch", null))
        assertTrue(BrushBrowserFilter.matchesPreset(factoryA, "HB", null))
        assertFalse(BrushBrowserFilter.matchesPreset(factoryA, "marker", null))
        assertTrue(BrushBrowserFilter.matchesPreset(factoryA, "", "Sketching"))
        assertFalse(BrushBrowserFilter.matchesPreset(factoryA, "", "Markers"))
    }

    @Test
    fun filterAndSort_favoritesOnlyAndSortModes() {
        val all = listOf(factoryA, factoryB, user)
        val favs = setOf(factoryB.favoriteKey())

        val onlyFav = BrushBrowserFilter.filterAndSortPresets(
            presets = all,
            query = "",
            activeTag = null,
            favoritesOnly = true,
            favoriteKeys = favs,
            mode = BrushBrowserSortMode.DEFAULT
        )
        assertEquals(listOf(factoryB), onlyFav)

        val byName = BrushBrowserFilter.filterAndSortPresets(
            presets = all,
            query = "",
            activeTag = null,
            favoritesOnly = false,
            favoriteKeys = favs,
            mode = BrushBrowserSortMode.NAME_AZ
        )
        assertEquals(listOf("Clean Liner", "HB Sketch", "My Ink"), byName.map { it.name })

        val favFirst = BrushBrowserFilter.filterAndSortPresets(
            presets = all,
            query = "",
            activeTag = null,
            favoritesOnly = false,
            favoriteKeys = favs,
            mode = BrushBrowserSortMode.FAVORITES_FIRST
        )
        assertEquals("Clean Liner", favFirst.first().name)
    }
}
