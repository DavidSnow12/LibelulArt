package com.animation.libelulart.ui.dnd

import android.content.ClipDescription
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.view.DragEvent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.TextPrimary

/**
 * U-15: classification of external drag-and-drop payloads.
 */
enum class DroppedFileKind {
    PROJECT_PACKAGE,
    IMAGE,
    AUDIO,
    FONT,
    UNKNOWN
}

data class DroppedFile(
    val uri: Uri,
    val mimeType: String?,
    val displayName: String?,
    val kind: DroppedFileKind
)

object FileDropClassifier {
    fun classify(mimeType: String?, displayName: String?): DroppedFileKind {
        val mime = mimeType?.lowercase().orEmpty()
        val name = displayName?.lowercase().orEmpty()
        return when {
            name.endsWith(".libelulart") ||
                name.endsWith(".zip") ||
                mime.contains("zip") ||
                mime == "application/x-zip-compressed" ||
                mime == "application/octet-stream" && name.endsWith(".libelulart") ->
                DroppedFileKind.PROJECT_PACKAGE

            mime.startsWith("image/") ||
                name.endsWith(".png") ||
                name.endsWith(".jpg") ||
                name.endsWith(".jpeg") ||
                name.endsWith(".webp") ||
                name.endsWith(".gif") ||
                name.endsWith(".bmp") ||
                name.endsWith(".heic") ->
                DroppedFileKind.IMAGE

            mime.startsWith("audio/") ||
                name.endsWith(".mp3") ||
                name.endsWith(".wav") ||
                name.endsWith(".ogg") ||
                name.endsWith(".m4a") ||
                name.endsWith(".aac") ||
                name.endsWith(".flac") ->
                DroppedFileKind.AUDIO

            name.endsWith(".ttf") ||
                name.endsWith(".otf") ||
                mime.contains("font") ||
                mime == "application/x-font-ttf" ||
                mime == "font/ttf" ||
                mime == "font/otf" ->
                DroppedFileKind.FONT

            else -> DroppedFileKind.UNKNOWN
        }
    }

    fun acceptsAny(kinds: Set<DroppedFileKind>, mimeType: String?, displayName: String?): Boolean {
        val kind = classify(mimeType, displayName)
        return kind in kinds
    }
}

fun DragEvent.extractDroppedFiles(context: Context): List<DroppedFile> {
    val data = clipData ?: return emptyList()
    val desc = clipDescription
    val out = ArrayList<DroppedFile>(data.itemCount)
    for (i in 0 until data.itemCount) {
        val item = data.getItemAt(i) ?: continue
        val uri = item.uri ?: continue
        val mime = desc?.getMimeType(i.coerceAtMost((desc.mimeTypeCount - 1).coerceAtLeast(0)))
            ?: context.contentResolver.getType(uri)
        val name = resolveDisplayName(context, uri) ?: item.text?.toString()
        out += DroppedFile(
            uri = uri,
            mimeType = mime,
            displayName = name,
            kind = FileDropClassifier.classify(mime, name)
        )
    }
    return out
}

private fun resolveDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }.getOrNull()
}

/**
 * U-15: receive external file drops (Files app / other apps) onto a Compose region.
 *
 * [acceptedKinds] filters both the start decision and the drop handler.
 * [onDrop] returns true when at least one file was handled.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.fileDropTarget(
    acceptedKinds: Set<DroppedFileKind>,
    onHoverChange: (Boolean) -> Unit = {},
    onDrop: (List<DroppedFile>) -> Boolean
): Modifier = composed {
    val context = LocalContext.current
    val hoverCb = rememberUpdatedState(onHoverChange)
    val dropCb = rememberUpdatedState(onDrop)
    val kinds = rememberUpdatedState(acceptedKinds)

    val target = remember {
        object : DragAndDropTarget {
            override fun onStarted(event: DragAndDropEvent) = Unit

            override fun onEntered(event: DragAndDropEvent) {
                hoverCb.value(true)
            }

            override fun onMoved(event: DragAndDropEvent) = Unit

            override fun onExited(event: DragAndDropEvent) {
                hoverCb.value(false)
            }

            override fun onEnded(event: DragAndDropEvent) {
                hoverCb.value(false)
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                hoverCb.value(false)
                val androidEvent = event.toAndroidDragEvent()
                val files = androidEvent.extractDroppedFiles(context)
                    .filter { it.kind in kinds.value }
                if (files.isEmpty()) return false
                return dropCb.value(files)
            }
        }
    }

    this.dragAndDropTarget(
        shouldStartDragAndDrop = { event ->
            val androidEvent = event.toAndroidDragEvent()
            val desc = androidEvent.clipDescription ?: return@dragAndDropTarget false
            clipDescriptionLooksAcceptable(desc, kinds.value)
        },
        target = target
    )
}

private fun clipDescriptionLooksAcceptable(
    desc: ClipDescription,
    accepted: Set<DroppedFileKind>
): Boolean {
    // Accept broad MIME labels; final kind is decided on drop with the display name.
    for (i in 0 until desc.mimeTypeCount) {
        val mime = desc.getMimeType(i) ?: continue
        val kind = FileDropClassifier.classify(mime, displayName = null)
        if (kind in accepted) return true
        if (mime == ClipDescription.MIMETYPE_TEXT_URILIST) return true
        if (mime == "*/*") return true
        if (mime.startsWith("application/") && DroppedFileKind.PROJECT_PACKAGE in accepted) return true
    }
    return false
}

@Composable
fun FileDropHoverBanner(
    visible: Boolean,
    label: String,
    modifier: Modifier = Modifier
) {
    if (!visible) return
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind { drawRect(Color.Black.copy(alpha = 0.45f)) }
            .border(2.dp, AccentPink, RoundedCornerShape(0.dp))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
