package com.animation.libelulart.export

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sprint3 E-1: long-running export as a WorkManager foreground worker.
 *
 * Inputs:
 * - [KEY_SESSION_ID]: id of a parked [ExportSessionStore.ExportSession]
 *
 * Progress:
 * - [KEY_PROGRESS] 0..100
 * - [KEY_STATUS] short status text
 *
 * Output:
 * - success → [KEY_DISPLAY_NAME], [KEY_WARNINGS]
 * - failure → [KEY_ERROR]
 */
class ExportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override suspend fun doWork(): Result {
        val sessionId = inputData.getString(KEY_SESSION_ID)
            ?: return Result.failure(workDataOf(KEY_ERROR to "Sesión de export inválida"))
        val session = ExportSessionStore.get(sessionId)
            ?: return Result.failure(workDataOf(KEY_ERROR to "Sesión de export expirada"))

        ensureChannel()
        setForeground(buildForegroundInfo(progress = 0, status = "Preparando…"))

        return try {
            val exporter = AnimationExporter(applicationContext)
            val result = withContext(Dispatchers.Default) {
                exporter.export(
                    project = session.project,
                    request = session.request,
                    onProgress = { fraction, status ->
                        if (session.cancelRequested.get() || isStopped) {
                            throw ExportCancelledException()
                        }
                        val pct = (fraction.coerceIn(0f, 1f) * 100f).toInt()
                        // Fire-and-forget progress for observers + notification.
                        setProgressAsync(
                            workDataOf(
                                KEY_PROGRESS to pct,
                                KEY_STATUS to status,
                                KEY_SESSION_ID to sessionId
                            )
                        )
                        runCatching {
                            notificationManager.notify(
                                NOTIFICATION_ID,
                                buildNotification(pct, status)
                            )
                        }
                    },
                    isCancelled = {
                        session.cancelRequested.get() || isStopped
                    }
                )
            }

            ExportSessionStore.discard(sessionId)

            if (result.success) {
                setForeground(buildForegroundInfo(100, "Listo"))
                Result.success(
                    workDataOf(
                        KEY_DISPLAY_NAME to (result.displayName ?: session.displayName),
                        KEY_WARNINGS to result.warnings.joinToString("\n"),
                        KEY_PROGRESS to 100,
                        // Sprint3 E-23: share / open in Drive / cloud apps.
                        KEY_OUTPUT_URI to (result.outputUri.orEmpty()),
                        KEY_MIME to (session.request.format.mimeType.orEmpty())
                    )
                )
            } else {
                Result.failure(
                    workDataOf(
                        KEY_ERROR to (result.errorMessage ?: "Error exportando"),
                        KEY_WARNINGS to result.warnings.joinToString("\n")
                    )
                )
            }
        } catch (_: ExportCancelledException) {
            ExportSessionStore.discard(sessionId)
            Result.failure(workDataOf(KEY_ERROR to "Exportación cancelada"))
        } catch (t: Throwable) {
            ExportSessionStore.discard(sessionId)
            Result.failure(workDataOf(KEY_ERROR to (t.message ?: "Error exportando")))
        } finally {
            // Clear ongoing notification on completion/failure/cancel.
            runCatching { notificationManager.cancel(NOTIFICATION_ID) }
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Exportación",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Progreso de exportación de video/GIF"
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(progress: Int, status: String) =
        NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle("Exportando…")
            .setContentText(status)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress.coerceIn(0, 100), progress <= 0)
            .build()

    private fun buildForegroundInfo(progress: Int, status: String): ForegroundInfo {
        val notification = buildNotification(progress, status)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "libelulart_export"
        const val KEY_SESSION_ID = "sessionId"
        const val KEY_PROGRESS = "progress"
        const val KEY_STATUS = "status"
        const val KEY_DISPLAY_NAME = "displayName"
        const val KEY_WARNINGS = "warnings"
        const val KEY_ERROR = "error"
        /** Sprint3 E-23 */
        const val KEY_OUTPUT_URI = "outputUri"
        const val KEY_MIME = "mime"
        private const val CHANNEL_ID = "libelulart_export"
        private const val NOTIFICATION_ID = 42017
    }
}
