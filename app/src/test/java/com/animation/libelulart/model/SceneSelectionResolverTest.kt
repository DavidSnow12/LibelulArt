package com.animation.libelulart.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SceneSelectionResolverTest {

    @Test
    fun resolveActiveSceneId_keepsValidSelection() {
        val first = Scene(name = "Intro")
        val second = Scene(name = "Main")

        val resolved = SceneSelectionResolver.resolveActiveSceneId(
            scenes = listOf(first, second),
            requestedSceneId = second.id
        )

        assertEquals(second.id, resolved)
    }

    @Test
    fun resolveActiveSceneId_fallsBackToFirstSceneWhenSelectionIsMissing() {
        val first = Scene(name = "Intro")
        val second = Scene(name = "Main")

        val resolved = SceneSelectionResolver.resolveActiveSceneId(
            scenes = listOf(first, second),
            requestedSceneId = Long.MAX_VALUE
        )

        assertEquals(first.id, resolved)
    }

    @Test
    fun resolveActiveScene_returnsNullForEmptyProjects() {
        val resolved = SceneSelectionResolver.resolveActiveScene(
            scenes = emptyList(),
            requestedSceneId = null
        )

        assertNull(resolved)
    }

    @Test
    fun resolveActiveScene_usesProjectActiveSceneId() {
        val first = Scene(name = "Intro")
        val second = Scene(name = "Main")
        val project = AnimationProject(
            scenes = mutableListOf(first, second),
            activeSceneId = second.id
        )

        val resolved = SceneSelectionResolver.resolveActiveScene(project)

        assertEquals(second.id, resolved?.id)
    }
}
