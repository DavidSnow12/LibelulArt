package com.animation.libelulart.model

object SceneSelectionResolver {

    fun resolveActiveSceneId(
        scenes: List<Scene>,
        requestedSceneId: Long?
    ): Long? {
        if (scenes.isEmpty()) return null
        return scenes.firstOrNull { it.id == requestedSceneId }?.id ?: scenes.first().id
    }

    fun resolveActiveScene(
        scenes: List<Scene>,
        requestedSceneId: Long?
    ): Scene? {
        val resolvedId = resolveActiveSceneId(scenes, requestedSceneId) ?: return null
        return scenes.firstOrNull { it.id == resolvedId }
    }

    fun resolveActiveScene(project: AnimationProject): Scene? {
        return resolveActiveScene(project.scenes, project.activeSceneId)
    }
}
