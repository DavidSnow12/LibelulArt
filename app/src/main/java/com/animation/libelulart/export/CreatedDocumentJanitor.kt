package com.animation.libelulart.export

import android.content.Context
import android.net.Uri

/**
 * Tracks SAF documents created during an export so a cancel/error can
 * delete the partial tree instead of leaving a half-written folder.
 */
internal class CreatedDocumentJanitor(
    private val context: Context,
    private val gateway: DocumentExportGateway
) {
    private val created = ArrayList<Uri>()
    private var committed = false

    fun track(uri: Uri): Uri {
        created += uri
        return uri
    }

    fun commit() {
        committed = true
    }

    fun rollbackIfNeeded() {
        if (committed) return
        created.asReversed().forEach { uri ->
            runCatching { gateway.deleteDocument(context, uri) }
        }
        created.clear()
    }
}
