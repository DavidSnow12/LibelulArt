package com.animation.libelulart.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sprint4 U-5 / Fase 3: pure model tests for layer group metadata.
 */
class LayerGroupTest {

    @Test
    fun deepCopy_preservesGroupFields() {
        val folderId = 99L
        val original = Layer(
            name = "Child",
            parentGroupId = folderId,
            isGroupFolder = false,
            isGroupExpanded = true
        )
        val copy = original.deepCopy()
        assertEquals(folderId, copy.parentGroupId)
        assertFalse(copy.isGroupFolder)
        assertTrue(copy.isGroupExpanded)
    }

    @Test
    fun folder_defaults() {
        val folder = Layer(name = "Grupo", isGroupFolder = true, isLocked = true)
        assertTrue(folder.isGroupFolder)
        assertNull(folder.parentGroupId)
        assertTrue(folder.isGroupExpanded)
    }

    @Test
    fun groupHierarchy_nestingQuery() {
        val groupId = 10L
        val layers = listOf(
            Layer(id = groupId, name = "Grupo", isGroupFolder = true),
            Layer(id = 1L, name = "A", parentGroupId = groupId),
            Layer(id = 2L, name = "B", parentGroupId = groupId),
            Layer(id = 3L, name = "Root")
        )
        val children = layers.filter { it.parentGroupId == groupId }
        assertEquals(2, children.size)
        val roots = layers.filter { it.parentGroupId == null }
        assertEquals(2, roots.size) // folder + root layer
    }
}
