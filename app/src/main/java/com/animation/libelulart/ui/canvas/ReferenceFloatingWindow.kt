package com.animation.libelulart.ui.canvas

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkPanel
import com.animation.libelulart.ui.theme.TextPrimary
import kotlin.math.roundToInt

/**
 * Floating reference viewer: draggable/resizable chrome with pan+zoom of the
 * photo inside (editor-only; never exported).
 *
 * Gesture state is kept **locally** during drags so Compose does not restart
 * [pointerInput] mid-gesture (that caused stuck window move + jumpy zoom).
 */
@Composable
fun ReferenceFloatingWindow(
    bitmap: Bitmap,
    opacity: Float,
    leftFrac: Float,
    topFrac: Float,
    widthFrac: Float,
    heightFrac: Float,
    zoom: Float,
    panX: Float,
    panY: Float,
    onLayoutChange: (left: Float, top: Float, width: Float, height: Float) -> Unit,
    onContentChange: (zoom: Float, panX: Float, panY: Float) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (bitmap.isRecycled) return
    val imageBitmap = remember(bitmap, bitmap.width, bitmap.height) { bitmap.asImageBitmap() }
    val density = LocalDensity.current

    // Local mirrors — updated every drag frame; parent is synced from here.
    var localLeft by remember { mutableFloatStateOf(leftFrac) }
    var localTop by remember { mutableFloatStateOf(topFrac) }
    var localWidth by remember { mutableFloatStateOf(widthFrac) }
    var localHeight by remember { mutableFloatStateOf(heightFrac) }
    var localZoom by remember { mutableFloatStateOf(zoom) }
    var localPanX by remember { mutableFloatStateOf(panX) }
    var localPanY by remember { mutableFloatStateOf(panY) }
    var draggingWindow by remember { mutableStateOf(false) }
    var draggingContent by remember { mutableStateOf(false) }

    // Pull external state only when idle (e.g. after import / mode switch).
    LaunchedEffect(leftFrac, topFrac, widthFrac, heightFrac) {
        if (!draggingWindow) {
            localLeft = leftFrac
            localTop = topFrac
            localWidth = widthFrac
            localHeight = heightFrac
        }
    }
    LaunchedEffect(zoom, panX, panY) {
        if (!draggingContent) {
            localZoom = zoom
            localPanX = panX
            localPanY = panY
        }
    }

    BoxWithConstraints(
        // Host fills canvas but does not steal touches outside the window:
        // only the chrome boxes have pointerInput.
        modifier = modifier.fillMaxSize()
    ) {
        val hostW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val hostH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val winWpx = (hostW * localWidth).coerceIn(hostW * 0.18f, hostW * 0.95f)
        val winHpx = (hostH * localHeight).coerceIn(hostH * 0.16f, hostH * 0.92f)
        val maxLeftFrac = ((hostW - winWpx) / hostW).coerceAtLeast(0f)
        val maxTopFrac = ((hostH - winHpx) / hostH).coerceAtLeast(0f)
        val winLeft = (hostW * localLeft).coerceIn(0f, hostW - winWpx)
        val winTop = (hostH * localTop).coerceIn(0f, hostH - winHpx)
        val winWdp = with(density) { winWpx.toDp() }
        val winHdp = with(density) { winHpx.toDp() }

        Box(
            modifier = Modifier
                .offset { IntOffset(winLeft.roundToInt(), winTop.roundToInt()) }
                .size(winWdp, winHdp)
                .zIndex(50f)
                .clip(RoundedCornerShape(12.dp))
                .background(DarkPanel.copy(alpha = 0.97f))
                .border(1.5.dp, AccentPink.copy(alpha = 0.9f), RoundedCornerShape(12.dp))
                .testTag(UiTestTags.REFERENCE_FLOAT_WINDOW)
        ) {
            // Title bar — drag to move window (stable pointerInput key = host size only).
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(36.dp)
                    .zIndex(2f)
                    .background(AccentPink.copy(alpha = 0.32f))
                    .pointerInput(hostW, hostH) {
                        detectDragGestures(
                            onDragStart = { draggingWindow = true },
                            onDragEnd = {
                                draggingWindow = false
                                onLayoutChange(localLeft, localTop, localWidth, localHeight)
                            },
                            onDragCancel = {
                                draggingWindow = false
                                onLayoutChange(localLeft, localTop, localWidth, localHeight)
                            },
                            onDrag = { change, drag ->
                                change.consume()
                                // Accumulate in local state (not winLeft which is mid-frame stale).
                                localLeft = (localLeft + drag.x / hostW).coerceIn(0f, maxLeftFrac)
                                localTop = (localTop + drag.y / hostH).coerceIn(0f, maxTopFrac)
                                onLayoutChange(localLeft, localTop, localWidth, localHeight)
                            }
                        )
                    }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Referencia · arrastra esta barra",
                    color = TextPrimary,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "✕",
                    color = TextPrimary,
                    fontSize = 16.sp,
                    modifier = Modifier
                        .clickable(onClick = onClose)
                        .padding(6.dp)
                        .testTag(UiTestTags.REFERENCE_FLOAT_CLOSE)
                )
            }

            // Image viewport — 1-finger pan + pinch zoom about the pinch point.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 36.dp, bottom = 20.dp, start = 6.dp, end = 6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black)
                    .zIndex(1f)
                    .pointerInput(Unit) {
                        // Key must stay Unit so the detector is not cancelled mid-pinch.
                        detectTransformGestures(panZoomLock = false) { centroid, pan, zoomChange, _ ->
                            draggingContent = true
                            val oldZoom = localZoom.coerceAtLeast(0.001f)
                            val newZoom = (oldZoom * zoomChange).coerceIn(0.5f, 8f)
                            val r = newZoom / oldZoom
                            // Keep the image point under the pinch centroid stable:
                            // pan' = (centroid - center) * (1 - r) + pan * r
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            localPanX = (centroid.x - cx) * (1f - r) + localPanX * r
                            localPanY = (centroid.y - cy) * (1f - r) + localPanY * r
                            localPanX += pan.x
                            localPanY += pan.y
                            localZoom = newZoom
                            val maxPan = (minOf(size.width, size.height).toFloat() * newZoom * 0.75f)
                                .coerceAtLeast(120f)
                            localPanX = localPanX.coerceIn(-maxPan, maxPan)
                            localPanY = localPanY.coerceIn(-maxPan, maxPan)
                            onContentChange(localZoom, localPanX, localPanY)
                        }
                    }
                    .testTag(UiTestTags.REFERENCE_FLOAT_VIEWPORT)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val vw = size.width
                    val vh = size.height
                    val bw = imageBitmap.width.toFloat().coerceAtLeast(1f)
                    val bh = imageBitmap.height.toFloat().coerceAtLeast(1f)
                    val fit = minOf(vw / bw, vh / bh)
                    val s = fit * localZoom
                    val dw = bw * s
                    val dh = bh * s
                    val left = (vw - dw) * 0.5f + localPanX
                    val top = (vh - dh) * 0.5f + localPanY
                    clipRect(0f, 0f, vw, vh) {
                        drawImage(
                            image = imageBitmap,
                            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                            dstSize = IntSize(
                                dw.roundToInt().coerceAtLeast(1),
                                dh.roundToInt().coerceAtLeast(1)
                            ),
                            alpha = opacity.coerceIn(0.05f, 1f)
                        )
                    }
                }
            }

            // Resize handle (bottom-end) — larger hit target
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(32.dp)
                    .zIndex(3f)
                    .background(AccentPink, RoundedCornerShape(topStart = 12.dp))
                    .pointerInput(hostW, hostH) {
                        detectDragGestures(
                            onDragStart = { draggingWindow = true },
                            onDragEnd = {
                                draggingWindow = false
                                onLayoutChange(localLeft, localTop, localWidth, localHeight)
                            },
                            onDragCancel = {
                                draggingWindow = false
                                onLayoutChange(localLeft, localTop, localWidth, localHeight)
                            },
                            onDrag = { change, drag ->
                                change.consume()
                                localWidth = (localWidth + drag.x / hostW).coerceIn(0.18f, 0.92f)
                                localHeight = (localHeight + drag.y / hostH).coerceIn(0.16f, 0.90f)
                                val wPx = hostW * localWidth
                                val hPx = hostH * localHeight
                                localLeft = localLeft.coerceIn(0f, ((hostW - wPx) / hostW).coerceAtLeast(0f))
                                localTop = localTop.coerceIn(0f, ((hostH - hPx) / hostH).coerceAtLeast(0f))
                                onLayoutChange(localLeft, localTop, localWidth, localHeight)
                            }
                        )
                    }
                    .testTag(UiTestTags.REFERENCE_FLOAT_RESIZE)
            )
        }
    }
}
