package com.animation.libelulart.export

import com.animation.libelulart.model.AnimationProject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Sprint3 E-1: in-process hand-off of heavy export payloads to [ExportWorker].
 *
 * WorkManager cannot serialize tiled rasters; the coordinator parks a session
 * here, enqueues a unique worker with the session id, and the worker consumes
 * it once. Cancel sets [ExportSession.cancelRequested] so the exporter can
 * abort mid-stream.
 */
object ExportSessionStore {

    data class ExportSession(
        val id: String,
        val project: AnimationProject,
        val request: ExportRequest,
        val displayName: String,
        val cancelRequested: AtomicBoolean = AtomicBoolean(false)
    )

    private val sessions = ConcurrentHashMap<String, ExportSession>()

    fun put(project: AnimationProject, request: ExportRequest, displayName: String): ExportSession {
        val session = ExportSession(
            id = UUID.randomUUID().toString(),
            project = project,
            request = request,
            displayName = displayName
        )
        sessions[session.id] = session
        return session
    }

    fun get(id: String): ExportSession? = sessions[id]

    fun take(id: String): ExportSession? = sessions.remove(id)

    fun requestCancel(id: String): Boolean {
        val session = sessions[id] ?: return false
        session.cancelRequested.set(true)
        return true
    }

    fun discard(id: String) {
        sessions.remove(id)
    }
}

/** Thrown when the user cancels an in-flight export. */
class ExportCancelledException : Exception("Exportación cancelada")
